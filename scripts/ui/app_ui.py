#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""Safe UI harness for the v2rayNG test device (T10).

Every mutating call (tap / swipe / input_text / key) checks *inside itself* that
the device is online, the screen is awake, there is no keyguard and the
foreground package is exactly ``com.v2ray.ang.fdroid`` — and it repeats that
check right before the ``input`` command.  Coordinates are never accepted from
the caller: they come from a fresh ``uiautomator dump`` of the same call.

CLI:  python app_ui.py status|focus|dump|tap|swipe|text|key|shot [options]
MCP:  app_ui_mcp.py wraps the same core functions over stdio JSON-RPC.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from typing import Any, Dict, List, NamedTuple, Optional, Sequence, Tuple

# --------------------------------------------------------------------------- #
# Constants
# --------------------------------------------------------------------------- #
SERIAL = os.environ.get("V2RAYNG_UI_SERIAL", "ca8fcf7")
ADB = os.environ.get("V2RAYNG_UI_ADB", r"E:\Android\Sdk\platform-tools\adb.exe")

DEFAULT_TARGET = "com.v2ray.ang.fdroid"   # default target build (debug/fdroid)
TV_TARGET = "com.v2ray.ang.tv"            # TV build (product flavor tv, T11-б)
ALLOWED_TARGETS = (DEFAULT_TARGET, TV_TARGET)
TARGET_ENV = "APP_UI_TARGET"              # APP_UI_TARGET=com.v2ray.ang.tv selects the TV build
MAIN = "com.v2ray.ang.ui.main.MainActivity"
FORBIDDEN_PACKAGES = ("com.v2ray.ang",)   # release package: never allowed, no override


def resolve_target(value: Optional[str] = None) -> Tuple[Optional[str], Optional[str]]:
    """Pick the target package: two builds are allowed, the release package never.

    ``value`` is an explicit choice (CLI ``--target``, MCP ``target``); without it the
    ``APP_UI_TARGET`` environment variable is read, and without that the fdroid build.
    Returns ``(target, error)``; on an error the target is ``None``.
    """
    if value is None:
        value = os.environ.get(TARGET_ENV)
    candidate = (value or "").strip()
    if not candidate:
        return DEFAULT_TARGET, None
    if candidate in FORBIDDEN_PACKAGES:
        return None, "dangerous_package: %s is the release build and is never allowed" % candidate
    if candidate not in ALLOWED_TARGETS:
        return None, "bad_args: unknown target package %s (allowed: %s)" % (
            candidate, ", ".join(ALLOWED_TARGETS))
    return candidate, None


#: Package the harness guards on and starts; switched by :func:`set_target` only.
TARGET = DEFAULT_TARGET
#: Error left by an APP_UI_TARGET value that names a forbidden or unknown package.
TARGET_BOOT_ERROR: Optional[str] = None


def set_target(value: Optional[str] = None) -> Optional[str]:
    """Set the module-wide target package. Returns ``None`` or an error reason."""
    global TARGET, TARGET_BOOT_ERROR
    target, err = resolve_target(value)
    if err is not None:
        return err
    TARGET = target or DEFAULT_TARGET
    TARGET_BOOT_ERROR = None
    return None


TARGET_BOOT_ERROR = set_target(os.environ.get(TARGET_ENV))

_REPO_ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
JOURNAL = os.environ.get(
    "V2RAYNG_UI_JOURNAL", os.path.join(_REPO_ROOT, "tmp-agents", "ui-harness.log")
)
SHOTS_DIR = os.path.join(_REPO_ROOT, "tmp-agents", "shots")

DEFAULT_TIMEOUT = 15          # one adb command
SHORT_TIMEOUT = 8             # devices / wm size / pidof
DUMP_TIMEOUT = 20             # uiautomator dump + cat
FOCUS_TIMEOUT = 10            # am start
FOCUS_WAIT_SECONDS = 5.0      # wait for our app after am start
DUMP_RETRIES = 3
DUMP_RETRY_PAUSE = 0.4

ALLOW_KEYS = {
    "back": 4, "enter": 66, "del": 67, "tab": 61, "end": 123,
    # D-pad of a TV remote (T11): navigation keys only, never HOME/RECENTS/POWER.
    # They move focus inside our app; they are not coordinate taps.
    "dpad_up": 19, "dpad_down": 20, "dpad_left": 21, "dpad_right": 22,
    "dpad_center": 23,
}
DENY_KEYS = {
    "home", "recents", "app_switch", "power", "sleep", "wakeup", "menu",
    "volume_up", "volume_down", "volume_mute", "media_play", "media_pause",
    "media_next", "media_previous", "camera", "search", "call", "endcall",
}
WAKEUP_KEYCODE = 224          # KEYCODE_WAKEUP only, never POWER

# Texts/urls that must never reach the journal in clear text.
SECRET_RE = re.compile(r"(?:vless|vmess|ss|trojan|hysteria2|https?)://\S+")
_J_SECRETS = re.compile(r"(?i)(vless|vmess|ss|trojan|hysteria2|https?)://\S+")
JOURNAL_TEXT_LIMIT = 120

GUARD_ERRORS = (
    "foreground=", "foreground_unknown", "focus_mismatch", "focused_app_mismatch",
    "keyguard_shown", "screen_off", "device_offline", "key_not_allowed",
    "non_ascii_not_supported", "bad_text", "dangerous_package",
    "adb_unavailable", "adb_timeout",
)
_BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
_ACT_RE_TEMPLATE = (
    r"(?:%s)\D{0,40}?ActivityRecord\{\S+ u\d+ ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)"
)


class AdbResult(NamedTuple):
    rc: int
    out: str
    err: str


# --------------------------------------------------------------------------- #
# adb plumbing
# --------------------------------------------------------------------------- #
def adb_cmd(args: Sequence[str]) -> List[str]:
    """Full argv for adb: always pinned to the test device with -s."""
    return [ADB, "-s", SERIAL] + [str(a) for a in args]


def run_adb(args: Sequence[str], timeout: float = DEFAULT_TIMEOUT) -> AdbResult:
    """Run adb without a shell, UTF-8 tolerant, never raising. Tests patch this."""
    cmd = adb_cmd(args)
    try:
        proc = subprocess.run(
            cmd,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=timeout,
            encoding="utf-8",
            errors="replace",
        )
    except subprocess.TimeoutExpired:
        return AdbResult(-2, "", "timeout after %ss" % timeout)
    except OSError as exc:  # adb binary missing, permission, ...
        return AdbResult(-1, "", "adb error: %s" % exc)
    return AdbResult(proc.returncode, proc.stdout or "", proc.stderr or "")


def _shell(*args: str, timeout: float = DEFAULT_TIMEOUT) -> AdbResult:
    return run_adb(["shell"] + list(args), timeout)


# --------------------------------------------------------------------------- #
# Parsers
# --------------------------------------------------------------------------- #
def parse_devices(text: str) -> Dict[str, str]:
    """``adb devices`` -> {serial: state}, e.g. {'ca8fcf7': 'device'}."""
    out: Dict[str, str] = {}
    for line in (text or "").splitlines():
        line = line.strip()
        if not line or line.startswith("List of devices") or line.startswith("*"):
            continue
        parts = line.split()
        if len(parts) >= 2:
            out[parts[0]] = parts[1]
    return out


def parse_activity_foreground(text: str) -> Optional[Tuple[str, str]]:
    """Android 11: topResumedActivity -> mResumedActivity -> ResumedActivity."""
    text = text or ""
    for marker in ("topResumedActivity", "mResumedActivity", "ResumedActivity"):
        rx = re.compile(_ACT_RE_TEMPLATE % re.escape(marker))
        m = rx.search(text)
        if m:
            return m.group(1), m.group(2)
    return None


def parse_window(text: str) -> Dict[str, Any]:
    """mCurrentFocus / mFocusedApp of ``dumpsys window``."""
    text = text or ""
    res: Dict[str, Any] = {
        "focus_window": None,
        "focus_pkg": None,
        "focus_activity": None,
        "focused_app_pkg": None,
        "focused_app_activity": None,
    }
    m = re.search(r"mCurrentFocus=Window\{\S+ u\d+ ([^\s\}]+)\}", text)
    if m:
        token = m.group(1)
        res["focus_window"] = token
        if "/" in token:
            res["focus_pkg"], res["focus_activity"] = token.split("/", 1)
        # NotificationShade / InputMethod / StatusBar have no package: focus_pkg stays None
    m = re.search(r"mFocusedApp=\S*\{[^\n]*", text)
    if m:
        line = m.group(0)
        a = re.search(r"ActivityRecord\{\S+ u\d+ ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)", line)
        if not a:
            a = re.search(r"\bu\d+ ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)", line)
        if a:
            res["focused_app_pkg"], res["focused_app_activity"] = a.group(1), a.group(2)
    return res


def parse_keyguard(text: str) -> bool:
    """True when the lockscreen or the notification shade is up."""
    text = text or ""
    for field in ("mDreamingLockscreen", "mShowingLockscreen", "mKeyguardShowing",
                  "isStatusBarKeyguard", "mKeyguardOccluded"):
        m = re.search(r"\b%s=(true|false)" % field, text)
        if not m:
            continue
        if field == "mKeyguardOccluded":
            continue
        if m.group(1) == "true":
            return True
    m = re.search(r"mCurrentFocus=Window\{\S+ u\d+ ([^\s\}]+)\}", text)
    if m:
        token = m.group(1)
        for shade in ("NotificationShade", "StatusBar", "Keyguard", "KeyguardBottomArea"):
            if shade in token:
                return True
    return False


def parse_wakefulness(text: str) -> Optional[str]:
    m = re.search(r"mWakefulness=([A-Za-z]+)", text or "")
    return m.group(1) if m else None


def parse_wm_size(text: str) -> Dict[str, Optional[Tuple[int, int]]]:
    """``wm size`` -> {'physical': (w,h), 'override': (w,h) or None}."""
    text = text or ""
    res: Dict[str, Optional[Tuple[int, int]]] = {"physical": None, "override": None}

    def _pair(value: Optional[str]) -> Optional[Tuple[int, int]]:
        if not value:
            return None
        m = re.match(r"(\d+)x(\d+)", value.strip())
        return (int(m.group(1)), int(m.group(2))) if m else None

    m = re.search(r"Physical size:\s*(\d+x\d+)", text)
    if m:
        res["physical"] = _pair(m.group(1))
    m = re.search(r"Override size:\s*(\d+x\d+)", text)
    if m:
        res["override"] = _pair(m.group(1))
    return res


def parse_ui_xml(xml_text: str) -> Tuple[List[Dict[str, Any]], Optional[str]]:
    """Parse a uiautomator dump into nodes with bounds + centre. Never raises."""
    raw = (xml_text or "").strip()
    if not raw:
        return [], "xml_empty"
    start = raw.find("<")
    if start > 0:
        raw = raw[start:]
    try:
        root = ET.fromstring(raw)
    except ET.ParseError as exc:
        return [], "xml_parse_error: %s" % exc
    nodes: List[Dict[str, Any]] = []
    for idx, el in enumerate(root.iter("node")):
        b = _BOUNDS_RE.fullmatch((el.get("bounds") or "").strip())
        if not b:
            continue  # unparsable bounds -> node skipped, not a crash
        x1, y1, x2, y2 = (int(v) for v in b.groups())
        nodes.append({
            "i": idx,
            "text": el.get("text") or "",
            "desc": el.get("content-desc") or "",
            "rid": el.get("resource-id") or "",
            "cls": el.get("class") or "",
            "pkg": el.get("package") or "",
            "bounds": [x1, y1, x2, y2],
            "c": [(x1 + x2) // 2, (y1 + y2) // 2],
            "clickable": (el.get("clickable") or "").lower() == "true",
            "enabled": (el.get("enabled") or "").lower() == "true",
            "scrollable": (el.get("scrollable") or "").lower() == "true",
        })
    return nodes, None


def node_is_useful(n: Dict[str, Any]) -> bool:
    return bool(n.get("text") or n.get("desc") or n.get("rid") or n.get("clickable"))


def node_summary(n: Dict[str, Any]) -> Dict[str, Any]:
    return {"i": n["i"], "text": n["text"], "desc": n["desc"], "rid": n["rid"],
            "bounds": n["bounds"]}


def _selector_kind(selector: Dict[str, Any]) -> Optional[str]:
    for key in ("text", "contains", "desc", "resource_id", "index"):
        if selector.get(key) not in (None, ""):
            return key
    return None


def find_node(nodes: List[Dict[str, Any]], selector: Dict[str, Any]) -> Tuple[Optional[Dict[str, Any]], List[Dict[str, Any]]]:
    """Selector -> (node, candidates). Exactly one match (clickable preferred) wins.

    Zero or several matches return (None, candidates) — the caller refuses with
    no_match / ambiguous.  ``index`` is the index inside *this* dump only.
    """
    kind = _selector_kind(selector)
    if kind is None:
        return None, []
    value = selector.get(kind)
    matches: List[Dict[str, Any]] = []
    if kind == "text":
        want = str(value)
        matches = [n for n in nodes if n["text"] == want]
    elif kind == "contains":
        want = str(value).lower()
        matches = [n for n in nodes if want in n["text"].lower()]
    elif kind == "desc":
        want = str(value)
        matches = [n for n in nodes if n["desc"] == want]
    elif kind == "resource_id":
        want = str(value)
        matches = [n for n in nodes if n["rid"] == want
                   or ("/" not in want and n["rid"].endswith("/" + want))]
    elif kind == "index":
        try:
            want_i = int(value)
        except (TypeError, ValueError):
            return None, []
        matches = [n for n in nodes if n["i"] == want_i]
    if len(matches) > 1:
        clickable = [n for n in matches if n["clickable"]]
        if len(clickable) == 1:
            return clickable[0], []
        return None, matches
    if len(matches) == 1:
        return matches[0], []
    return None, []


# --------------------------------------------------------------------------- #
# Journal
# --------------------------------------------------------------------------- #
def utc_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def redact_value(key: str, value: Any) -> Any:
    if isinstance(value, str):
        out = _J_SECRETS.sub(lambda m: "<redacted:len=%d>" % len(m.group(0)), value)
        if key == "text" and len(out) > JOURNAL_TEXT_LIMIT:
            out = out[: JOURNAL_TEXT_LIMIT - 1] + "\u2026"
        return out
    if isinstance(value, dict):
        return {k: redact_value(k, v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [redact_value(key, v) for v in value]
    return value


def _journal_result_class(ok: bool, error: Optional[str]) -> str:
    if ok:
        return "ok"
    err = str(error or "")
    for prefix in GUARD_ERRORS:
        if err.startswith(prefix):
            return "refused"
    return "error"


def journal(tool: str, args: Dict[str, Any], foreground_before: Optional[str] = None,
            foreground_after: Optional[str] = None, ok: bool = False,
            error: Optional[str] = None) -> Optional[str]:
    """Append one JSONL line to the harness log. Returns error text or None."""
    entry = {
        "ts": utc_now(),
        "tool": tool,
        "args": redact_value("", dict(args or {})),
        "serial": SERIAL,
        "target": TARGET,
        "foreground_before": foreground_before,
        "foreground_after": foreground_after,
        "ok": bool(ok),
        "result": _journal_result_class(ok, error),
        "error": error,
    }
    try:
        directory = os.path.dirname(JOURNAL)
        if directory:
            os.makedirs(directory, exist_ok=True)
        with open(JOURNAL, "a", encoding="utf-8") as fh:
            fh.write(json.dumps(entry, ensure_ascii=False) + "\n")
            fh.flush()
    except OSError as exc:
        return "journal_error: %s" % exc
    return None


def _finish(tool: str, args: Dict[str, Any], result: Dict[str, Any],
            foreground_before: Optional[str], foreground_after: Optional[str]) -> Dict[str, Any]:
    jerr = journal(tool, args, foreground_before, foreground_after,
                   ok=bool(result.get("ok")), error=result.get("error"))
    if jerr:
        result["journal_error"] = jerr
    return result


# --------------------------------------------------------------------------- #
# Status + guard
# --------------------------------------------------------------------------- #
def guard(state: Dict[str, Any]) -> Tuple[bool, str]:
    """The single invariant: may a mutating command run right now?"""
    if TARGET_BOOT_ERROR:
        return False, TARGET_BOOT_ERROR
    if TARGET in FORBIDDEN_PACKAGES or TARGET not in ALLOWED_TARGETS:
        return False, "dangerous_package: %s is not an allowed target" % TARGET
    if not state.get("online"):
        err = state.get("error") or "device_offline"
        if err.startswith("adb_"):
            return False, err
        return False, "device_offline"
    if state.get("wakefulness") != "Awake":
        return False, "screen_off"
    if state.get("keyguard"):
        return False, "keyguard_shown"
    pkg = state.get("foreground")
    if not pkg:
        return False, "foreground_unknown"
    if pkg in FORBIDDEN_PACKAGES or pkg != TARGET:
        return False, "foreground=%s != %s" % (pkg, TARGET)
    focus_pkg = state.get("focus_pkg")
    if focus_pkg != TARGET:
        return False, "focus_mismatch: mCurrentFocus=%s != %s" % (
            state.get("focus_window"), TARGET)
    focused_app = state.get("focused_app_pkg")
    if focused_app and focused_app != TARGET:
        return False, "focused_app_mismatch: mFocusedApp=%s != %s" % (focused_app, TARGET)
    return True, ""


def status() -> Dict[str, Any]:
    """Read-only state of the device: who owns the screen and may we tap."""
    res: Dict[str, Any] = {
        "ok": False, "serial": SERIAL, "online": False, "device_state": None,
        "target": TARGET,
        "wakefulness": None, "keyguard": None, "foreground": None,
        "foreground_activity": None, "focus_window": None, "focus_pkg": None,
        "focused_app_pkg": None, "our_pid": None,
        "screen": {"physical": None, "override": None},
        "is_target": False, "safe_to_tap": False,
    }
    if TARGET_BOOT_ERROR:
        res["target_error"] = TARGET_BOOT_ERROR
    dev = run_adb(["devices"], SHORT_TIMEOUT)
    if dev.rc == -1:
        res["error"] = "adb_unavailable"
        res["reason"] = res["error"]
        return res
    state = parse_devices(dev.out).get(SERIAL)
    res["device_state"] = state
    if state != "device":
        res["online"] = False
        res["error"] = "device_offline"
        res["detail"] = "adb devices state: %s" % (state or "missing")
        res["reason"] = res["error"]
        return res
    res["online"] = True

    power = _shell("dumpsys", "power")
    res["wakefulness"] = parse_wakefulness(power.out)
    win = _shell("dumpsys", "window")
    w = parse_window(win.out)
    res.update(w)
    res["keyguard"] = parse_keyguard(win.out)
    act = _shell("dumpsys", "activity", "activities")
    fg = parse_activity_foreground(act.out)
    if fg:
        res["foreground"], res["foreground_activity"] = fg
    wm = _shell("wm", "size", timeout=SHORT_TIMEOUT)
    res["screen"] = parse_wm_size(wm.out)
    pid = _shell("pidof", TARGET, timeout=SHORT_TIMEOUT)
    res["our_pid"] = (pid.out or "").strip() or None

    res["is_target"] = res["foreground"] == TARGET
    ok, reason = guard(res)
    res["safe_to_tap"] = ok
    res["ok"] = True
    if not ok:
        res["reason"] = reason
        res["error"] = reason
    return res


def app_status() -> Dict[str, Any]:
    st = status()
    st["tool"] = "app_status"
    return _finish("app_status", {}, st, st.get("foreground"), st.get("foreground"))


def _refuse(tool: str, args: Dict[str, Any], state: Dict[str, Any], reason: str,
            detail: Optional[str] = None, extra: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
    fg = (state or {}).get("foreground")
    res: Dict[str, Any] = {
        "ok": False, "tool": tool, "error": reason, "foreground": fg,
        "foreground_before": fg, "foreground_after": fg,
        "detail": detail or "guard refused: no input command was sent",
    }
    if extra:
        res.update(extra)
    return _finish(tool, args, res, fg, fg)


def _precheck(tool: str, args: Dict[str, Any]) -> Tuple[Optional[Dict[str, Any]], Optional[Dict[str, Any]]]:
    """status() + guard. Returns (state, refusal_result_or_None)."""
    st = status()
    ok, reason = guard(st)
    if not ok:
        return st, _refuse(tool, args, st, reason, detail="guard before action: %s" % reason)
    return st, None


# --------------------------------------------------------------------------- #
# UI dump
# --------------------------------------------------------------------------- #
def dump_ui() -> Tuple[Optional[str], Optional[str]]:
    """uiautomator dump + exec-out cat, 3 tries then --compressed. Never taps."""
    last_err = None
    attempts: List[Optional[str]] = [None, None, None, "--compressed"]
    for idx, flag in enumerate(attempts):
        cmd = ["uiautomator", "dump"]
        if flag:
            cmd.append(flag)
        cmd.append("/sdcard/window_dump.xml")
        res = _shell(*cmd, timeout=DUMP_TIMEOUT)
        if res.rc == -2:
            last_err = "dump_timeout"
        elif res.rc != 0:
            last_err = "dump_failed: rc=%s %s" % (res.rc, (res.err or "").strip()[:200])
        else:
            cat = run_adb(["exec-out", "cat", "/sdcard/window_dump.xml"], DUMP_TIMEOUT)
            xml = cat.out or ""
            if "<hierarchy" in xml or "<node" in xml:
                _shell("rm", "-f", "/sdcard/window_dump.xml", timeout=SHORT_TIMEOUT)
                return xml, None
            last_err = "dump_empty: %s %s" % (
                (cat.err or "").strip()[:120], (res.out or "").strip()[:120])
        if idx < len(attempts) - 1:
            time.sleep(DUMP_RETRY_PAUSE)
    return None, last_err or "dump_failed"


def _dump_nodes(tool: str, args: Dict[str, Any], state: Dict[str, Any]) -> Tuple[Optional[List[Dict[str, Any]]], Optional[Dict[str, Any]]]:
    xml, err = dump_ui()
    if err or xml is None:
        res = {"ok": False, "tool": tool, "error": "dump_failed", "detail": err,
               "foreground": state.get("foreground"),
               "foreground_before": state.get("foreground"),
               "foreground_after": state.get("foreground")}
        return None, _finish(tool, args, res, state.get("foreground"), state.get("foreground"))
    nodes, perr = parse_ui_xml(xml)
    if perr:
        res = {"ok": False, "tool": tool, "error": "dump_failed", "detail": perr,
               "foreground": state.get("foreground"),
               "foreground_before": state.get("foreground"),
               "foreground_after": state.get("foreground")}
        return None, _finish(tool, args, res, state.get("foreground"), state.get("foreground"))
    return nodes, None


def ui_dump(all_nodes: bool = False, limit: int = 40) -> Dict[str, Any]:
    args = {"all": bool(all_nodes), "limit": int(limit)}
    st = status()
    fg = st.get("foreground")
    nodes, refusal = _dump_nodes("ui_dump", args, st)
    if refusal is not None:
        refusal.update({"foreground": fg, "is_target": st.get("is_target"),
                        "screen": st.get("screen")})
        return refusal
    useful = [n for n in nodes if all_nodes or node_is_useful(n)]
    total = len(useful)
    shown = useful[: max(1, int(limit))]
    res = {
        "ok": True, "tool": "ui_dump", "foreground": fg,
        "foreground_before": fg, "foreground_after": fg,
        "is_target": st.get("is_target"), "safe_to_tap": st.get("safe_to_tap"),
        "screen": st.get("screen"), "rotation": None,
        "nodes": [{
            "i": n["i"], "text": n["text"], "desc": n["desc"], "rid": n["rid"],
            "cls": n["cls"], "bounds": n["bounds"], "c": n["c"],
            "clickable": n["clickable"], "enabled": n["enabled"],
            "scrollable": n["scrollable"],
        } for n in shown],
        "total": total, "truncated": total > len(shown),
    }
    if not st.get("is_target"):
        res["warning"] = "foreground is not %s; dump is read-only" % TARGET
    return _finish("ui_dump", args, res, fg, fg)


# --------------------------------------------------------------------------- #
# Mutating tools
# --------------------------------------------------------------------------- #
def tap(selector: Dict[str, Any], tap_count: int = 1, expect_after: Optional[str] = None) -> Dict[str, Any]:
    args = dict(selector or {})
    if expect_after:
        args["expect_after"] = expect_after
    args["tap_count"] = int(tap_count)
    if _selector_kind(selector) is None:
        res = {"ok": False, "tool": "tap", "error": "bad_args",
               "detail": "exactly one of text|contains|desc|resource_id|index is required"}
        return _finish("tap", args, res, None, None)
    try:
        tap_count = int(tap_count)
    except (TypeError, ValueError):
        tap_count = 1
    if tap_count not in (1, 2):
        res = {"ok": False, "tool": "tap", "error": "bad_args", "detail": "tap_count must be 1 or 2"}
        return _finish("tap", args, res, None, None)

    st, refusal = _precheck("tap", args)
    if refusal is not None:
        return refusal
    fg_before = st.get("foreground")

    nodes, refusal = _dump_nodes("tap", args, st)
    if refusal is not None:
        return refusal
    node, cands = find_node(nodes, selector)
    if node is None:
        if cands:
            res = {"ok": False, "tool": "tap", "error": "ambiguous",
                   "foreground": fg_before, "foreground_before": fg_before,
                   "foreground_after": fg_before,
                   "candidates": [node_summary(n) for n in cands],
                   "detail": "selector matched %d nodes; pass a narrower selector or index" % len(cands)}
        else:
            res = {"ok": False, "tool": "tap", "error": "no_match",
                   "foreground": fg_before, "foreground_before": fg_before,
                   "foreground_after": fg_before, "candidates": [],
                   "detail": "no node matched the selector in the fresh dump"}
        return _finish("tap", args, res, fg_before, fg_before)

    cx, cy = node["c"]

    # Guard repeated right before the input command: the dump may have moved.
    st2 = status()
    ok2, reason2 = guard(st2)
    if not ok2:
        return _refuse("tap", args, st2, reason2,
                       detail="guard right before input: %s" % reason2,
                       extra={"node": node_summary(node), "tap": [cx, cy]})

    inp = _shell("input", "tap", str(cx), str(cy))
    if inp.rc != 0:
        res = {"ok": False, "tool": "tap", "error": "input_failed",
               "detail": "rc=%s %s" % (inp.rc, (inp.err or "").strip()[:200]),
               "foreground": fg_before, "foreground_before": fg_before,
               "foreground_after": fg_before}
        return _finish("tap", args, res, fg_before, fg_before)
    if tap_count == 2:
        time.sleep(0.2)
        _shell("input", "tap", str(cx), str(cy))

    after = status()
    fg_after = after.get("foreground")
    res: Dict[str, Any] = {
        "ok": True, "tool": "tap", "tap": [cx, cy], "node": node_summary(node),
        "foreground": fg_after, "foreground_before": fg_before,
        "foreground_after": fg_after,
    }
    if fg_after != TARGET:
        res["warn"] = "foreground changed after tap: %s" % fg_after
    if expect_after:
        verify = _verify_text(expect_after)
        res["verify"] = verify
    return _finish("tap", args, res, fg_before, fg_after)


def _verify_text(marker: str) -> Dict[str, Any]:
    xml, err = dump_ui()
    if err or xml is None:
        return {"ok": False, "error": "dump_failed", "matched": None}
    nodes, perr = parse_ui_xml(xml)
    if perr:
        return {"ok": False, "error": "dump_failed", "matched": None}
    marker_low = str(marker).lower()
    for n in nodes:
        if marker_low in (n["text"] or "").lower() or marker_low in (n["desc"] or "").lower():
            return {"ok": True, "matched": n["text"] or n["desc"]}
    return {"ok": False, "matched": None}


def swipe(direction: str, selector: Optional[Dict[str, Any]] = None,
          fraction: float = 0.6, within: str = "screen") -> Dict[str, Any]:
    direction = (direction or "").lower()
    args: Dict[str, Any] = {"direction": direction, "fraction": fraction}
    if selector:
        args.update(selector)
    args["within"] = within
    if direction not in ("up", "down", "left", "right"):
        res = {"ok": False, "tool": "swipe", "error": "bad_args",
               "detail": "direction must be up|down|left|right"}
        return _finish("swipe", args, res, None, None)
    try:
        fraction = float(fraction)
    except (TypeError, ValueError):
        fraction = 0.6
    fraction = max(0.05, min(0.9, fraction))

    st, refusal = _precheck("swipe", args)
    if refusal is not None:
        return refusal
    fg_before = st.get("foreground")

    nodes: List[Dict[str, Any]] = []
    if selector and _selector_kind(selector) is not None:
        nodes, refusal = _dump_nodes("swipe", args, st)
        if refusal is not None:
            return refusal
        node, cands = find_node(nodes, selector)
        if node is None:
            res = {"ok": False, "tool": "swipe",
                   "error": "ambiguous" if cands else "no_match",
                   "foreground": fg_before, "foreground_before": fg_before,
                   "foreground_after": fg_before,
                   "candidates": [node_summary(n) for n in cands]}
            return _finish("swipe", args, res, fg_before, fg_before)
        x1, y1, x2, y2 = node["bounds"]
    else:
        screen = st.get("screen") or {}
        size = screen.get("override") or screen.get("physical")
        if not size:
            res = {"ok": False, "tool": "swipe", "error": "bad_args",
                   "detail": "screen size unknown (wm size) and no node selector given",
                   "foreground": fg_before, "foreground_before": fg_before,
                   "foreground_after": fg_before}
            return _finish("swipe", args, res, fg_before, fg_before)
        x1, y1, x2, y2 = 0, 0, size[0], size[1]

    cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    if direction in ("up", "down"):
        half = int((y2 - y1) * fraction / 2)
        if direction == "up":
            sx, sy, ex, ey = cx, cy + half, cx, cy - half
        else:
            sx, sy, ex, ey = cx, cy - half, cx, cy + half
    else:
        half = int((x2 - x1) * fraction / 2)
        if direction == "left":
            sx, sy, ex, ey = cx + half, cy, cx - half, cy
        else:
            sx, sy, ex, ey = cx - half, cy, cx + half, cy
    sx, sy = max(0, sx), max(0, sy)

    st2 = status()
    ok2, reason2 = guard(st2)
    if not ok2:
        return _refuse("swipe", args, st2, reason2,
                       detail="guard right before input: %s" % reason2,
                       extra={"swipe": [sx, sy, ex, ey]})
    inp = _shell("input", "swipe", str(sx), str(sy), str(ex), str(ey), "300")
    if inp.rc != 0:
        res = {"ok": False, "tool": "swipe", "error": "input_failed",
               "detail": "rc=%s %s" % (inp.rc, (inp.err or "").strip()[:200]),
               "foreground": fg_before, "foreground_before": fg_before,
               "foreground_after": fg_before}
        return _finish("swipe", args, res, fg_before, fg_before)
    after = status()
    fg_after = after.get("foreground")
    res = {"ok": True, "tool": "swipe", "swipe": [sx, sy, ex, ey],
           "foreground": fg_after, "foreground_before": fg_before,
           "foreground_after": fg_after}
    if fg_after != TARGET:
        res["warn"] = "foreground changed after swipe: %s" % fg_after
    return _finish("swipe", args, res, fg_before, fg_after)


def input_text(text: str, into: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
    args: Dict[str, Any] = {"text": text}
    if into:
        args.update({("into_" + k): v for k, v in into.items()})
        args["into"] = into
    if not isinstance(text, str) or text == "":
        res = {"ok": False, "tool": "input_text", "error": "bad_args",
               "detail": "text must be a non-empty string"}
        return _finish("input_text", args, res, None, None)
    bad = [ch for ch in text if ord(ch) > 126]
    if bad:
        res = {"ok": False, "tool": "input_text", "error": "non_ascii_not_supported",
               "detail": "input text supports ASCII only; offending: %r" % "".join(sorted(set(bad))[:10]),
               "hint": "type latin/URL text; Cyrillic fields cannot be filled via adb input text"}
        return _finish("input_text", args, res, None, None)
    for ch in ("%", "\n", "\r", "\t", "'"):
        if ch in text:
            res = {"ok": False, "tool": "input_text", "error": "bad_text",
                   "detail": "character %r is not allowed in input_text" % ch}
            return _finish("input_text", args, res, None, None)

    st, refusal = _precheck("input_text", args)
    if refusal is not None:
        return refusal
    fg_before = st.get("foreground")

    if into:
        node_res = tap(into)
        if not node_res.get("ok"):
            node_res["tool"] = "input_text"
            node_res["error"] = node_res.get("error") or "tap_failed"
            node_res["detail"] = "field tap failed: %s" % node_res.get("detail")
            return _finish("input_text", args, node_res, fg_before, fg_before)
        st = status()
        fg_before = st.get("foreground")
        ok_s, reason_s = guard(st)
        if not ok_s:
            return _refuse("input_text", args, st, reason_s,
                           detail="guard after field tap: %s" % reason_s)

    escaped = text.replace(" ", "%s")
    inp = _shell("input", "text", "'%s'" % escaped)
    if inp.rc != 0:
        res = {"ok": False, "tool": "input_text", "error": "input_failed",
               "detail": "rc=%s %s" % (inp.rc, (inp.err or "").strip()[:200]),
               "foreground": fg_before, "foreground_before": fg_before,
               "foreground_after": fg_before}
        return _finish("input_text", args, res, fg_before, fg_before)
    after = status()
    fg_after = after.get("foreground")
    res = {"ok": True, "tool": "input_text", "text_len": len(text),
           "foreground": fg_after, "foreground_before": fg_before,
           "foreground_after": fg_after}
    if fg_after != TARGET:
        res["warn"] = "foreground changed after input_text: %s" % fg_after
    return _finish("input_text", args, res, fg_before, fg_after)


def key(name: str) -> Dict[str, Any]:
    raw = str(name or "")
    low = raw.strip().lower().replace("keycode_", "").replace(" ", "_")
    args = {"name": low}
    if low in DENY_KEYS:
        res = {"ok": False, "tool": "key",
               "error": "key_not_allowed: KEYCODE_%s" % low.upper(),
               "detail": "HOME/RECENTS/POWER and friends are never sent"}
        return _finish("key", args, res, None, None)
    if low not in ALLOW_KEYS:
        res = {"ok": False, "tool": "key",
               "error": "key_not_allowed: %s" % low,
               "detail": "allowed keys: %s" % ", ".join(sorted(ALLOW_KEYS))}
        return _finish("key", args, res, None, None)

    st, refusal = _precheck("key", args)
    if refusal is not None:
        return refusal
    fg_before = st.get("foreground")
    code = ALLOW_KEYS[low]
    inp = _shell("input", "keyevent", str(code))
    if inp.rc != 0:
        res = {"ok": False, "tool": "key", "error": "input_failed",
               "detail": "rc=%s %s" % (inp.rc, (inp.err or "").strip()[:200]),
               "foreground": fg_before, "foreground_before": fg_before,
               "foreground_after": fg_before}
        return _finish("key", args, res, fg_before, fg_before)
    after = status()
    fg_after = after.get("foreground")
    res = {"ok": True, "tool": "key", "key": low, "keycode": code,
           "foreground": fg_after, "foreground_before": fg_before,
           "foreground_after": fg_after}
    if fg_after != TARGET:
        res["warn"] = ("foreground changed after key %s: %s (BACK on the root screen "
                       "leaves the app)" % (low, fg_after))
    return _finish("key", args, res, fg_before, fg_after)


def focus_app(wake: bool = False, relaunch: bool = True) -> Dict[str, Any]:
    args = {"wake": bool(wake), "relaunch": bool(relaunch)}
    st = status()
    fg_before = st.get("foreground")
    if not st.get("online"):
        return _refuse("focus_app", args, st, st.get("error") or "device_offline",
                       detail="device is not online: %s" % st.get("detail"))
    if st.get("keyguard"):
        return _refuse("focus_app", args, st, "keyguard_shown",
                       detail="lockscreen/shade is up; wake=false, no swipe, no unlock")
    if wake and st.get("wakefulness") != "Awake":
        _shell("input", "keyevent", str(WAKEUP_KEYCODE))
        time.sleep(0.5)
        st = status()
        if st.get("keyguard"):
            return _refuse("focus_app", args, st, "keyguard_shown",
                           detail="keyguard is shown after KEYCODE_WAKEUP")
        if st.get("wakefulness") != "Awake":
            return _refuse("focus_app", args, st, "screen_off",
                           detail="screen did not wake up (KEYCODE_WAKEUP)")
    if st.get("foreground") == TARGET and st.get("focus_pkg") == TARGET:
        res = {"ok": True, "tool": "focus_app", "foreground": st.get("foreground"),
               "foreground_activity": st.get("foreground_activity"),
               "foreground_before": fg_before, "foreground_after": st.get("foreground"),
               "is_target": True, "waited_ms": 0,
               "wakefulness": st.get("wakefulness"), "keyguard": st.get("keyguard")}
        return _finish("focus_app", args, res, fg_before, res["foreground_after"])
    if not relaunch:
        return _refuse("focus_app", args, st,
                       "foreground=%s != %s" % (st.get("foreground"), TARGET),
                       detail="relaunch=false and our app is not in front")
    started = time.time()
    start = _shell("am", "start", "-n", "%s/%s" % (TARGET, MAIN), timeout=FOCUS_TIMEOUT)
    if start.rc != 0:
        res = {"ok": False, "tool": "focus_app", "error": "am_start_failed",
               "detail": "rc=%s %s" % (start.rc, (start.err or "").strip()[:200]),
               "foreground": fg_before, "foreground_before": fg_before,
               "foreground_after": fg_before}
        return _finish("focus_app", args, res, fg_before, fg_before)
    deadline = started + FOCUS_WAIT_SECONDS
    st2 = status()
    while time.time() < deadline:
        if st2.get("foreground") == TARGET and st2.get("focus_pkg") == TARGET:
            break
        time.sleep(0.25)
        st2 = status()
    waited_ms = int((time.time() - started) * 1000)
    if st2.get("foreground") != TARGET:
        res = {"ok": False, "tool": "focus_app",
               "error": "app_not_foreground_after_start",
               "foreground": st2.get("foreground"),
               "foreground_before": fg_before,
               "foreground_after": st2.get("foreground"),
               "waited_ms": waited_ms,
               "detail": "foreground is %s after am start" % st2.get("foreground")}
        return _finish("focus_app", args, res, fg_before, st2.get("foreground"))
    res = {"ok": True, "tool": "focus_app", "foreground": st2.get("foreground"),
           "foreground_activity": st2.get("foreground_activity"),
           "foreground_before": fg_before, "foreground_after": st2.get("foreground"),
           "is_target": True, "waited_ms": waited_ms,
           "wakefulness": st2.get("wakefulness"), "keyguard": st2.get("keyguard")}
    return _finish("focus_app", args, res, fg_before, res["foreground_after"])


def screenshot(path: Optional[str] = None) -> Dict[str, Any]:
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    target = path or os.path.join(SHOTS_DIR, "ui-%s.png" % stamp)
    args = {"path": target}
    st = status()
    fg = st.get("foreground")
    if not st.get("online"):
        return _refuse("screenshot", args, st, st.get("error") or "device_offline",
                       detail="device is not online: %s" % st.get("detail"))
    remote = "/sdcard/v2ui.png"
    cap = _shell("screencap", "-p", remote, timeout=DUMP_TIMEOUT)
    if cap.rc != 0:
        res = {"ok": False, "tool": "screenshot", "error": "screencap_failed",
               "detail": "rc=%s %s" % (cap.rc, (cap.err or "").strip()[:200]),
               "foreground": fg, "foreground_before": fg, "foreground_after": fg}
        return _finish("screenshot", args, res, fg, fg)
    directory = os.path.dirname(os.path.abspath(target))
    if directory:
        os.makedirs(directory, exist_ok=True)
    pull = run_adb(["pull", remote, target], DUMP_TIMEOUT)
    _shell("rm", "-f", remote, timeout=SHORT_TIMEOUT)
    if pull.rc != 0:
        res = {"ok": False, "tool": "screenshot", "error": "pull_failed",
               "detail": "rc=%s %s" % (pull.rc, (pull.err or "").strip()[:200]),
               "foreground": fg, "foreground_before": fg, "foreground_after": fg}
        return _finish("screenshot", args, res, fg, fg)
    size = os.path.getsize(target) if os.path.exists(target) else 0
    res = {"ok": True, "tool": "screenshot", "path": target, "bytes": size,
           "foreground": fg, "foreground_before": fg, "foreground_after": fg}
    return _finish("screenshot", args, res, fg, fg)


# --------------------------------------------------------------------------- #
# CLI
# --------------------------------------------------------------------------- #
class _Parser(argparse.ArgumentParser):
    def error(self, message: str) -> None:  # exit code 3 for argument errors
        self.print_usage(sys.stderr)
        sys.stderr.write("%s: error: %s\n" % (self.prog, message))
        raise SystemExit(3)


def exit_code(result: Dict[str, Any]) -> int:
    if result.get("ok"):
        return 0
    err = str(result.get("error") or "")
    if err.startswith(("no_match", "ambiguous")):
        return 4
    if err.startswith(("adb_unavailable", "adb_timeout")):
        return 5
    if err.startswith(("dump_failed", "input_failed", "am_start_failed",
                       "screencap_failed", "pull_failed", "bad_args")):
        return 3
    return 2


def _selector_from_args(ns: argparse.Namespace) -> Dict[str, Any]:
    sel: Dict[str, Any] = {}
    if getattr(ns, "text", None) is not None:
        sel["text"] = ns.text
    if getattr(ns, "contains", None) is not None:
        sel["contains"] = ns.contains
    if getattr(ns, "desc", None) is not None:
        sel["desc"] = ns.desc
    if getattr(ns, "id", None) is not None:
        sel["resource_id"] = ns.id
    if getattr(ns, "index", None) is not None:
        sel["index"] = ns.index
    return sel


def build_parser() -> argparse.ArgumentParser:
    p = _Parser(prog="app_ui.py", description="Safe UI harness for %s" % TARGET)
    p.add_argument("--serial", default=None, help="adb serial (default %s)" % SERIAL)
    p.add_argument("--target", default=None,
                   help="target package: %s (default) or %s; the same as %s" % (
                       DEFAULT_TARGET, TV_TARGET, TARGET_ENV))
    p.add_argument("--simple", action="store_true", help="human readable output")
    sub = p.add_subparsers(dest="cmd")

    sub.add_parser("status", help="read-only device/app state")
    f = sub.add_parser("focus", help="bring %s to the front" % TARGET)
    f.add_argument("--wake", action="store_true")
    f.add_argument("--no-relaunch", action="store_true")
    d = sub.add_parser("dump", help="uiautomator dump as nodes")
    d.add_argument("--all", action="store_true")
    d.add_argument("--limit", type=int, default=40)
    t = sub.add_parser("tap", help="tap a node (coordinates are never accepted)")
    t.add_argument("--text")
    t.add_argument("--contains")
    t.add_argument("--desc")
    t.add_argument("--id")
    t.add_argument("--index", type=int)
    t.add_argument("--count", type=int, default=1)
    t.add_argument("--expect-after", dest="expect_after", default=None)
    t.add_argument("extra", nargs="*", help=argparse.SUPPRESS)
    s = sub.add_parser("swipe", help="swipe inside a node or the screen")
    s.add_argument("direction")
    s.add_argument("--in-text", dest="in_text", default=None)
    s.add_argument("--contains", default=None)
    s.add_argument("--id", default=None)
    s.add_argument("--fraction", type=float, default=0.6)
    x = sub.add_parser("text", help="ASCII text into the focused field")
    x.add_argument("value")
    x.add_argument("--into-text", dest="into_text", default=None)
    x.add_argument("--desc", default=None)
    x.add_argument("--id", default=None)
    k = sub.add_parser(
        "key", help="allowed keys: back|enter|del|tab|end|dpad_up|dpad_down|dpad_left|dpad_right|dpad_center")
    k.add_argument("name")
    sh = sub.add_parser("shot", help="screenshot into tmp-agents/shots")
    sh.add_argument("path", nargs="?", default=None)
    return p


def main(argv: Optional[Sequence[str]] = None) -> int:
    global SERIAL
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding="utf-8", errors="replace")
        except (AttributeError, ValueError):
            pass
    parser = build_parser()
    ns = parser.parse_args(list(argv) if argv is not None else None)
    if ns.serial:
        SERIAL = ns.serial
    cmd = ns.cmd or "status"
    if ns.target is not None:
        target_err = set_target(ns.target)
        if target_err is not None:
            sys.stderr.write("app_ui.py: %s\n" % target_err)
            sys.stdout.write(json.dumps(
                {"ok": False, "tool": cmd, "error": target_err,
                 "detail": "target package rejected; no command was sent",
                 "target": ns.target}, ensure_ascii=False) + "\n")
            return 3
    if cmd == "status":
        result = app_status()
    elif cmd == "focus":
        result = focus_app(wake=ns.wake, relaunch=not ns.no_relaunch)
    elif cmd == "dump":
        result = ui_dump(all_nodes=ns.all, limit=ns.limit)
    elif cmd == "tap":
        if ns.extra:
            sys.stderr.write("app_ui.py: raw coordinates are not accepted; use --text/--contains/"
                             "--desc/--id/--index\n")
            sys.stdout.write(json.dumps({"ok": False, "tool": "tap", "error": "bad_args",
                                         "detail": "raw coordinates are not accepted"}, ensure_ascii=False) + "\n")
            return 3
        sel = _selector_from_args(ns)
        if not sel:
            sys.stderr.write("app_ui.py: tap needs one of --text/--contains/--desc/--id/--index\n")
            sys.stdout.write(json.dumps({"ok": False, "tool": "tap", "error": "bad_args",
                                         "detail": "no selector given"}, ensure_ascii=False) + "\n")
            return 3
        result = tap(sel, tap_count=ns.count, expect_after=ns.expect_after)
    elif cmd == "swipe":
        sel = {}
        if ns.in_text:
            sel["text"] = ns.in_text
        elif ns.contains:
            sel["contains"] = ns.contains
        elif ns.id:
            sel["resource_id"] = ns.id
        result = swipe(ns.direction, selector=sel or None, fraction=ns.fraction)
    elif cmd == "text":
        into = {}
        if ns.into_text:
            into["text"] = ns.into_text
        elif ns.desc:
            into["desc"] = ns.desc
        elif ns.id:
            into["resource_id"] = ns.id
        result = input_text(ns.value, into=into or None)
    elif cmd == "key":
        result = key(ns.name)
    elif cmd == "shot":
        result = screenshot(ns.path)
    else:
        parser.error("unknown command: %s" % cmd)
        return 3

    if ns.simple:
        for k in sorted(result):
            sys.stdout.write("%s: %s\n" % (k, result[k]))
    else:
        sys.stdout.write(json.dumps(result, ensure_ascii=False) + "\n")
    code = exit_code(result)
    if code != 0 and result.get("error"):
        sys.stderr.write("app_ui.py: %s (%s)\n" % (result.get("error"), cmd))
    return code


if __name__ == "__main__":
    sys.exit(main())
