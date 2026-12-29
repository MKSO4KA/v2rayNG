#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""Stdio MCP server ``v2rayng_ui`` — thin wrapper over the app_ui core.

Every tool goes through app_ui (same guards): a mutating tool refuses unless the
foreground package is exactly the target build — ``com.v2ray.ang.fdroid`` by default,
``com.v2ray.ang.tv`` for the TV build (environment ``APP_UI_TARGET=com.v2ray.ang.tv``
or the per-call ``target`` argument); the release package ``com.v2ray.ang`` is never
accepted — the screen is awake and
there is no keyguard.  stdout carries JSON-RPC only; all log lines go to
stderr (a single stray print breaks the Coddy connection).

Transport follows the kb_mcp.py pattern: one JSON object per line.
"""
from __future__ import annotations

import json
import sys
import threading
import traceback

import app_ui

for _stream in (sys.stdin, sys.stdout, sys.stderr):
    try:
        _stream.reconfigure(encoding="utf-8", errors="replace")
    except (AttributeError, ValueError):
        pass

SERVER_NAME = "v2rayng_ui"
SERVER_VERSION = "1.0.0"
SUPPORTED_PROTOCOLS = ("2025-06-18", "2025-03-26", "2024-11-05")
DEFAULT_PROTOCOL = SUPPORTED_PROTOCOLS[1]
SERVER_INFO = {"name": SERVER_NAME, "version": SERVER_VERSION}

_LOCK = threading.Lock()

GUARD_NOTE = "guard: foreground == com.v2ray.ang.fdroid, screen Awake, no keyguard"

TARGET_NOTE = (
    "target package: com.v2ray.ang.fdroid (default) or com.v2ray.ang.tv (TV build); "
    "set APP_UI_TARGET or pass target=\"com.v2ray.ang.tv\"; com.v2ray.ang (release) is never allowed"
)

_SELECTOR_PROPS = {
    "text": {"type": "string", "description": "exact node text"},
    "contains": {"type": "string", "description": "node text substring (case-insensitive)"},
    "desc": {"type": "string", "description": "exact content-desc"},
    "resource_id": {"type": "string", "description": "exact resource-id (or its /suffix)"},
    "index": {"type": "integer", "description": "node index inside the fresh dump"},
}

TOOLS = [
    {
        "name": "app_status",
        "description": (
            "Read-only device/app state: adb online, mWakefulness, keyguard, "
            "topResumedActivity/mResumedActivity foreground package, mCurrentFocus, "
            "is_target, safe_to_tap. Call this first before any action; %s."
        ) % GUARD_NOTE,
        "inputSchema": {"type": "object", "properties": {}},
    },
    {
        "name": "focus_app",
        "description": (
            "Bring com.v2ray.ang.fdroid to the front (am start -n of MainActivity only). "
            "wake=true sends KEYCODE_WAKEUP (224) when the screen is asleep; a keyguard or "
            "notification shade is refused (keyguard_shown) — no swipe, no unlock. %s."
        ) % GUARD_NOTE,
        "inputSchema": {
            "type": "object",
            "properties": {
                "wake": {"type": "boolean", "description": "wake the screen with KEYCODE_WAKEUP first (default false)"},
                "relaunch": {"type": "boolean", "description": "run am start for our MainActivity (default true)"},
            },
        },
    },
    {
        "name": "ui_dump",
        "description": (
            "Read-only: fresh uiautomator dump parsed into nodes with bounds and centre. "
            "Use it to see the screen before choosing a tap selector. Never taps; %s."
        ) % GUARD_NOTE,
        "inputSchema": {
            "type": "object",
            "properties": {
                "all": {"type": "boolean", "description": "also return nodes without text/desc/rid (default false)"},
                "limit": {"type": "integer", "description": "max nodes returned (default 40)"},
            },
        },
    },
    {
        "name": "tap",
        "description": (
            "Tap the centre of a node found in a FRESH uiautomator dump. Pass exactly one "
            "selector (text|contains|desc|resource_id|index). Raw coordinates are never "
            "accepted. 0 matches -> no_match, >1 -> ambiguous (pass a narrower selector). "
            "The guard runs before the dump and again right before input tap; %s."
        ) % GUARD_NOTE,
        "inputSchema": {
            "type": "object",
            "properties": {
                **_SELECTOR_PROPS,
                "tap_count": {"type": "integer", "description": "1 or 2 taps on the same node (default 1)"},
                "expect_after": {"type": "string", "description": "optional text marker verified after the tap"},
            },
        },
    },
    {
        "name": "swipe",
        "description": (
            "Swipe up|down|left|right inside a node (from_text/contains/resource_id) or "
            "through the centre of the screen (within=screen). Guarded like tap; %s."
        ) % GUARD_NOTE,
        "inputSchema": {
            "type": "object",
            "properties": {
                "direction": {"type": "string", "enum": ["up", "down", "left", "right"]},
                "from_text": {"type": "string", "description": "exact text of the node to swipe inside"},
                "contains": {"type": "string", "description": "substring of the node text"},
                "resource_id": {"type": "string", "description": "resource-id of the node"},
                "within": {"type": "string", "enum": ["screen", "node"], "description": "default screen"},
                "fraction": {"type": "number", "description": "part of the node/screen to travel, 0.05..0.9 (default 0.6)"},
            },
            "required": ["direction"],
        },
    },
    {
        "name": "input_text",
        "description": (
            "Type ASCII text into the focused field (optionally tapping the field first via "
            "into_text/desc/resource_id). Non-ASCII (Cyrillic) is refused with "
            "non_ascii_not_supported; '%%', quotes, tabs and newlines are refused. Guarded; %s."
        ) % GUARD_NOTE,
        "inputSchema": {
            "type": "object",
            "properties": {
                "text": {"type": "string", "description": "ASCII-only text, spaces become %s on the device"},
                "into_text": {"type": "string", "description": "exact text of the field to tap first"},
                "desc": {"type": "string", "description": "content-desc of the field to tap first"},
                "resource_id": {"type": "string", "description": "resource-id of the field to tap first"},
            },
            "required": ["text"],
        },
    },
    {
        "name": "key",
        "description": (
            "Send one allowed key event: back|enter|del|tab|end or the remote D-pad "
            "dpad_up|dpad_down|dpad_left|dpad_right|dpad_center (keycodes 19-23). D-pad events "
            "move focus inside the app; this is not a tap by coordinates - coordinates are never "
            "accepted. HOME/RECENTS/POWER and any other key are refused with key_not_allowed and "
            "no input is sent. back warns when the foreground package changes (BACK on the root "
            "screen leaves the app). %s."
        ) % GUARD_NOTE,
        "inputSchema": {
            "type": "object",
            "properties": {
                "name": {"type": "string", "enum": list(app_ui.ALLOW_KEYS.keys())},
            },
            "required": ["name"],
        },
    },
    {
        "name": "screenshot",
        "description": (
            "Read-only screenshot: screencap + adb pull into tmp-agents/shots (default "
            "tmp-agents/shots/ui-<UTC>.png), returns path and size. %s."
        ) % GUARD_NOTE,
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "destination png path (optional)"},
            },
        },
    },
]


def _selector(arguments: dict) -> dict:
    sel = {}
    for key in ("text", "contains", "desc", "resource_id", "index"):
        if arguments.get(key) not in (None, ""):
            sel[key] = arguments[key]
    return sel


def _call_app_status(arguments: dict) -> dict:
    return app_ui.app_status()


def _call_focus_app(arguments: dict) -> dict:
    return app_ui.focus_app(
        wake=bool(arguments.get("wake", False)),
        relaunch=bool(arguments.get("relaunch", True)),
    )


def _call_ui_dump(arguments: dict) -> dict:
    return app_ui.ui_dump(
        all_nodes=bool(arguments.get("all", False)),
        limit=int(arguments.get("limit", 40) or 40),
    )


def _call_tap(arguments: dict) -> dict:
    return app_ui.tap(
        _selector(arguments),
        tap_count=int(arguments.get("tap_count", 1) or 1),
        expect_after=arguments.get("expect_after") or None,
    )


def _call_swipe(arguments: dict) -> dict:
    sel = {}
    if arguments.get("from_text") not in (None, ""):
        sel["text"] = arguments["from_text"]
    if arguments.get("contains") not in (None, ""):
        sel["contains"] = arguments["contains"]
    if arguments.get("resource_id") not in (None, ""):
        sel["resource_id"] = arguments["resource_id"]
    return app_ui.swipe(
        str(arguments.get("direction", "")),
        selector=sel or None,
        fraction=float(arguments.get("fraction", 0.6) or 0.6),
        within=str(arguments.get("within", "screen") or "screen"),
    )


def _call_input_text(arguments: dict) -> dict:
    into = {}
    if arguments.get("into_text") not in (None, ""):
        into["text"] = arguments["into_text"]
    if arguments.get("desc") not in (None, ""):
        into["desc"] = arguments["desc"]
    if arguments.get("resource_id") not in (None, ""):
        into["resource_id"] = arguments["resource_id"]
    return app_ui.input_text(str(arguments.get("text", "")), into=into or None)


def _call_key(arguments: dict) -> dict:
    return app_ui.key(str(arguments.get("name", "")))


def _call_screenshot(arguments: dict) -> dict:
    return app_ui.screenshot(arguments.get("path") or None)


HANDLERS = {
    "app_status": _call_app_status,
    "focus_app": _call_focus_app,
    "ui_dump": _call_ui_dump,
    "tap": _call_tap,
    "swipe": _call_swipe,
    "input_text": _call_input_text,
    "key": _call_key,
    "screenshot": _call_screenshot,
}


def apply_target(arguments: dict) -> dict:
    """Honour an optional per-call ``arguments.target``; returns an error result or {}.

    Existing callers pass no target and keep working: the module-wide target stays the
    one chosen by ``APP_UI_TARGET`` (fdroid when the variable is unset).
    """
    if not isinstance(arguments, dict):
        return {}
    target = arguments.pop("target", None)
    if target in (None, ""):
        return {}
    err = app_ui.set_target(str(target))
    if err is None:
        return {}
    return {"ok": False, "tool": "target", "error": err, "target": str(target),
            "detail": "target package rejected; no command was sent"}


# --------------------------------------------------------------------------- #
# Transport (stdout = JSON-RPC only)
# --------------------------------------------------------------------------- #
def send(payload: dict) -> None:
    sys.stdout.write(json.dumps(payload, ensure_ascii=False) + "\n")
    sys.stdout.flush()


def reply(request_id, result: dict) -> None:
    send({"jsonrpc": "2.0", "id": request_id, "result": result})


def reply_error(request_id, code: int, message: str) -> None:
    send({"jsonrpc": "2.0", "id": request_id, "error": {"code": code, "message": message}})


def text_result(text: str, is_error: bool = False) -> dict:
    return {"content": [{"type": "text", "text": text}], "isError": is_error}


def log(message: str) -> None:
    sys.stderr.write("[v2rayng_ui] %s\n" % message)
    sys.stderr.flush()


def handle(message: dict) -> None:
    if not isinstance(message, dict):
        return
    method = message.get("method")
    request_id = message.get("id")
    params = message.get("params") or {}

    if method == "initialize":
        requested = params.get("protocolVersion")
        version = requested if requested in SUPPORTED_PROTOCOLS else DEFAULT_PROTOCOL
        reply(request_id, {
            "protocolVersion": version,
            "capabilities": {"tools": {"listChanged": False}},
            "serverInfo": SERVER_INFO,
        })
        return

    if method in ("notifications/initialized", "initialized", "notifications/cancelled",
                  "notifications/progress"):
        return

    if method == "ping":
        reply(request_id, {})
        return

    if method == "tools/list":
        reply(request_id, {"tools": TOOLS})
        return

    if method == "tools/call":
        name = params.get("name")
        arguments = params.get("arguments") or {}
        handler = HANDLERS.get(name)
        if handler is None:
            reply_error(request_id, -32602, "unknown tool: %s" % name)
            return
        try:
            with _LOCK:
                target_error = apply_target(arguments)
                if target_error:
                    result = target_error
                else:
                    result = handler(arguments)
            text = json.dumps(result, ensure_ascii=False)
            if result.get("ok") is False:
                log("tool %s -> ok:false error=%s" % (name, result.get("error")))
            reply(request_id, text_result(text))
        except Exception as exc:  # noqa: BLE001 - never kill the server
            details = traceback.format_exc()[-800:]
            log("tool %s crashed: %s" % (name, exc))
            reply(request_id, text_result(
                json.dumps({"ok": False, "tool": name, "error": "server_exception",
                            "detail": "%s" % exc}, ensure_ascii=False),
                is_error=True))
            sys.stderr.write(details + "\n")
        return

    if request_id is not None:
        reply_error(request_id, -32601, "method not found: %s" % method)


def main() -> int:
    log("started (serial=%s, adb=%s, target=%s)" % (app_ui.SERIAL, app_ui.ADB, app_ui.TARGET))
    for raw in sys.stdin:
        raw = raw.strip()
        if not raw:
            continue
        try:
            message = json.loads(raw)
        except json.JSONDecodeError:
            log("ignored non-JSON input line")
            continue
        if isinstance(message, list):
            for item in message:
                handle(item)
            continue
        handle(message)
    log("stdin closed, exiting")
    return 0


def _excepthook(exc_type, exc, tb):
    sys.stderr.write("".join(traceback.format_exception(exc_type, exc, tb)))
    sys.stderr.flush()


if __name__ == "__main__":
    sys.excepthook = _excepthook
    sys.exit(main())
