#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""Offline unit tests for the safe UI harness (scripts/ui/app_ui.py + app_ui_mcp.py).

No adb and no device: app_ui.run_adb is replaced by a FakeAdb that records the
commands and answers from fixtures/.  Run with:

    C:\\Python314\\python.exe -m unittest discover -s E:\\v2rayNG\\scripts\\ui -p "test_app_ui.py"
    C:\\Python314\\python.exe E:\\v2rayNG\\scripts\\ui\\test_app_ui.py -v
"""
from __future__ import annotations

import io
import json
import os
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
FIX = os.path.join(HERE, "fixtures")
sys.path.insert(0, HERE)

import app_ui  # noqa: E402

PYTHON = sys.executable


def read_fixture(name: str) -> str:
    with io.open(os.path.join(FIX, name), encoding="utf-8") as fh:
        return fh.read()


class FakeAdb:
    """Records every adb call and answers from fixtures: needle -> payload."""

    def __init__(self, fixtures=None):
        self.fixtures = dict(fixtures or {})
        self.calls = []

    def set(self, needle: str, value) -> None:
        self.fixtures[needle] = value

    def _resolve(self, value, args):
        if callable(value):
            value = value(args)
        if isinstance(value, list):
            value = value.pop(0) if len(value) > 1 else value[0]
            if callable(value):
                value = value(args)
        if isinstance(value, app_ui.AdbResult):
            return value
        if isinstance(value, tuple):
            rc, out, err = (list(value) + ["", ""])[:3]
            return app_ui.AdbResult(rc, out or "", err or "")
        return app_ui.AdbResult(0, str(value or ""), "")

    def __call__(self, args, timeout=None):
        args = [str(a) for a in args]
        self.calls.append(list(args))
        joined = " ".join(args)
        for needle, value in self.fixtures.items():
            if needle in joined:
                return self._resolve(value, args)
        return app_ui.AdbResult(0, "", "")

    # helpers -------------------------------------------------------------
    def inputs(self):
        return [c for c in self.calls if len(c) > 1 and c[1] == "input"]

    def input_taps(self):
        return [c for c in self.inputs() if len(c) > 2 and c[2] == "tap"]

    def commands(self):
        return [" ".join(c) for c in self.calls]


def happy_fixtures(**overrides):
    fx = {
        "devices": read_fixture("devices_online.txt"),
        "dumpsys power": read_fixture("power_awake.txt"),
        "dumpsys window": read_fixture("window_v2rayng.txt"),
        "dumpsys activity": read_fixture("activity_v2rayng.txt"),
        "wm size": read_fixture("wm_size_physical.txt"),
        "pidof": read_fixture("pidof.txt"),
        "uiautomator dump": (0, "/sdcard/window_dump.xml: 28974 bytes", ""),
        "exec-out cat": read_fixture("ui_v2rayng.xml"),
        "input tap": (0, "", ""),
        "input swipe": (0, "", ""),
        "input text": (0, "", ""),
        "input keyevent": (0, "", ""),
        "am start": (0, "Starting: Intent { cmp=com.v2ray.ang.fdroid/.ui.main.MainActivity }", ""),
        "rm -f": (0, "", ""),
        "screencap": (0, "", ""),
        "pull ": (0, "1 file pulled", ""),
    }
    fx.update(overrides)
    return fx


class HarnessCase(unittest.TestCase):
    fixtures = None

    def setUp(self):
        self._orig_run_adb = app_ui.run_adb
        self._orig_journal = app_ui.JOURNAL
        self._orig_serial = app_ui.SERIAL
        tmp = tempfile.mkdtemp(prefix="v2ui-")
        self.journal_path = os.path.join(tmp, "ui-harness.log")
        app_ui.JOURNAL = self.journal_path
        self.fake = FakeAdb(happy_fixtures() if self.fixtures is None else self.fixtures)
        app_ui.run_adb = self.fake

    def tearDown(self):
        app_ui.run_adb = self._orig_run_adb
        app_ui.JOURNAL = self._orig_journal
        app_ui.SERIAL = self._orig_serial

    def journal_lines(self):
        if not os.path.exists(self.journal_path):
            return []
        with io.open(self.journal_path, encoding="utf-8") as fh:
            return [ln for ln in fh.read().splitlines() if ln.strip()]

    def assert_no_input(self):
        self.assertEqual(self.fake.inputs(), [], "no input command must be sent: %s" % self.fake.inputs())


# --------------------------------------------------------------------------- #
# Parsers: dumpsys activity activities
# --------------------------------------------------------------------------- #
class ActivityParserTest(HarnessCase):
    def test_activity_android11_v2rayng(self):
        fg = app_ui.parse_activity_foreground(read_fixture("activity_v2rayng.txt"))
        self.assertEqual(fg, ("com.v2ray.ang.fdroid", "com.v2ray.ang.ui.main.MainActivity"))

    def test_activity_settings(self):
        fg = app_ui.parse_activity_foreground(read_fixture("activity_settings.txt"))
        self.assertEqual(fg, ("com.android.settings", ".Settings"))

    def test_activity_only_mresumed(self):
        fg = app_ui.parse_activity_foreground(read_fixture("activity_only_mresumed.txt"))
        self.assertEqual(fg, ("com.v2ray.ang.fdroid", "com.v2ray.ang.ui.main.MainActivity"))

    def test_activity_resumed_section(self):
        fg = app_ui.parse_activity_foreground(read_fixture("activity_resumed_section.txt"))
        self.assertEqual(fg, ("com.yablio.sendfilestotv", ".MainActivity"))

    def test_activity_home_launcher(self):
        fg = app_ui.parse_activity_foreground(read_fixture("activity_home.txt"))
        self.assertEqual(fg, ("com.android.launcher3", ".uio.HomeActivity"))

    def test_activity_empty_is_none(self):
        self.assertIsNone(app_ui.parse_activity_foreground(read_fixture("activity_empty.txt")))
        self.assertIsNone(app_ui.parse_activity_foreground(""))

    def test_parse_devices(self):
        online = app_ui.parse_devices(read_fixture("devices_online.txt"))
        offline = app_ui.parse_devices(read_fixture("devices_offline.txt"))
        self.assertEqual(online.get("ca8fcf7"), "device")
        self.assertEqual(offline.get("ca8fcf7"), "offline")
        self.assertEqual(offline.get("emulator-5554"), "device")


# --------------------------------------------------------------------------- #
# Parsers: window / keyguard / power / wm size
# --------------------------------------------------------------------------- #
class WindowParserTest(HarnessCase):
    def test_window_v2rayng(self):
        w = app_ui.parse_window(read_fixture("window_v2rayng.txt"))
        self.assertEqual(w["focus_pkg"], app_ui.TARGET)
        self.assertEqual(w["focus_window"], "com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity")
        self.assertEqual(w["focused_app_pkg"], app_ui.TARGET)
        self.assertFalse(app_ui.parse_keyguard(read_fixture("window_v2rayng.txt")))

    def test_window_notification_shade(self):
        text = read_fixture("window_notification_shade.txt")
        w = app_ui.parse_window(text)
        self.assertIsNone(w["focus_pkg"])
        self.assertEqual(w["focus_window"], "NotificationShade")
        self.assertTrue(app_ui.parse_keyguard(text))

    def test_window_inputmethod_is_not_our_focus(self):
        text = read_fixture("window_inputmethod.txt")
        w = app_ui.parse_window(text)
        self.assertIsNone(w["focus_pkg"])
        self.assertEqual(w["focus_window"], "InputMethod")
        self.assertNotEqual(w["focus_pkg"], app_ui.TARGET)

    def test_keyguard_dreaming_flag(self):
        self.assertTrue(app_ui.parse_keyguard(read_fixture("window_keyguard_dreaming.txt")))

    def test_keyguard_field_variants(self):
        self.assertTrue(app_ui.parse_keyguard("  mDreamingLockscreen=true\n"))
        self.assertFalse(app_ui.parse_keyguard("  mShowingLockscreen=false\n"))
        self.assertTrue(app_ui.parse_keyguard("  isStatusBarKeyguard=true\n"))
        self.assertFalse(app_ui.parse_keyguard("  mShowingLockscreen=false\n  mDreamingLockscreen=false\n"))

    def test_wakefulness(self):
        self.assertEqual(app_ui.parse_wakefulness(read_fixture("power_awake.txt")), "Awake")
        self.assertEqual(app_ui.parse_wakefulness(read_fixture("power_asleep.txt")), "Asleep")
        self.assertEqual(app_ui.parse_wakefulness(read_fixture("power_dozing.txt")), "Dozing")
        self.assertIsNone(app_ui.parse_wakefulness("dumpsys: permission denied"))

    def test_wm_size(self):
        self.assertEqual(app_ui.parse_wm_size(read_fixture("wm_size_physical.txt"))["physical"],
                         (1080, 2400))
        over = app_ui.parse_wm_size(read_fixture("wm_size_override.txt"))
        self.assertEqual(over["physical"], (1080, 2400))
        self.assertEqual(over["override"], (720, 1600))
        empty = app_ui.parse_wm_size(read_fixture("wm_size_empty.txt"))
        self.assertIsNone(empty["physical"])
        self.assertIsNone(empty["override"])


# --------------------------------------------------------------------------- #
# Parsers: uiautomator dump + node search
# --------------------------------------------------------------------------- #
class UiXmlTest(HarnessCase):
    def test_real_dump_nodes_and_centres(self):
        nodes, err = app_ui.parse_ui_xml(read_fixture("ui_v2rayng.xml"))
        self.assertIsNone(err)
        self.assertEqual(len(nodes), 88)
        node, cands = app_ui.find_node(nodes, {"desc": "Запустить службу"})
        self.assertIsNotNone(node, "desc=Запустить службу must be found in the real dump")
        self.assertEqual(cands, [])
        self.assertEqual(node["bounds"], [947, 2241, 997, 2291])
        self.assertEqual(node["c"], [972, 2266])
        self.assertEqual({n["pkg"] for n in nodes}, {"com.v2ray.ang.fdroid"})

    def test_keyboard_dump(self):
        nodes, err = app_ui.parse_ui_xml(read_fixture("ui_keyboard.xml"))
        self.assertIsNone(err)
        self.assertEqual(len(nodes), 25)
        self.assertEqual({n["pkg"] for n in nodes}, {"com.v2ray.ang.fdroid"})

    def test_broken_and_empty_xml(self):
        nodes, err = app_ui.parse_ui_xml("<hierarchy><node bounds=")
        self.assertEqual(nodes, [])
        self.assertIsNotNone(err)
        nodes, err = app_ui.parse_ui_xml("")
        self.assertEqual(nodes, [])
        self.assertEqual(err, "xml_empty")
        nodes, err = app_ui.parse_ui_xml("garbage without tags")
        self.assertEqual(nodes, [])
        self.assertIsNotNone(err)

    def test_bad_bounds_node_skipped(self):
        nodes, err = app_ui.parse_ui_xml(read_fixture("ui_bad_bounds.xml"))
        self.assertIsNone(err)
        self.assertEqual(len(nodes), 1)
        self.assertEqual(nodes[0]["text"], "Профиль")
        self.assertEqual(nodes[0]["c"], [540, 650])

    def test_find_by_text_contains_rid_index(self):
        nodes, _ = app_ui.parse_ui_xml(read_fixture("ui_duplicate.xml"))
        node, cands = app_ui.find_node(nodes, {"text": "Настройки"})
        self.assertIsNotNone(node)
        self.assertEqual(cands, [])
        self.assertTrue(node["clickable"], "clickable node wins over the duplicate")
        node, cands = app_ui.find_node(nodes, {"contains": "стройк"})
        self.assertIsNotNone(node)
        node, cands = app_ui.find_node(nodes, {"resource_id": "com.v2ray.ang.fdroid:id/title_settings_dup"})
        self.assertIsNotNone(node)
        self.assertEqual(node["text"], "Настройки")
        node, cands = app_ui.find_node(nodes, {"resource_id": "title_settings_dup"})
        self.assertIsNotNone(node)
        node, cands = app_ui.find_node(nodes, {"index": 0})
        self.assertIsNotNone(node)
        self.assertEqual(node["cls"], "android.widget.FrameLayout")

    def test_find_ambiguous_without_clickable(self):
        nodes = [
            {"i": 0, "text": "OK", "desc": "", "rid": "", "cls": "", "pkg": app_ui.TARGET,
             "bounds": [0, 0, 10, 10], "c": [5, 5], "clickable": False, "enabled": True, "scrollable": False},
            {"i": 1, "text": "OK", "desc": "", "rid": "", "cls": "", "pkg": app_ui.TARGET,
             "bounds": [0, 20, 10, 30], "c": [5, 25], "clickable": False, "enabled": True, "scrollable": False},
        ]
        node, cands = app_ui.find_node(nodes, {"text": "OK"})
        self.assertIsNone(node)
        self.assertEqual(len(cands), 2)

    def test_find_no_match_and_index_out_of_range(self):
        nodes, _ = app_ui.parse_ui_xml(read_fixture("ui_duplicate.xml"))
        node, cands = app_ui.find_node(nodes, {"text": "Нет такой кнопки"})
        self.assertIsNone(node)
        self.assertEqual(cands, [])
        node, cands = app_ui.find_node(nodes, {"index": 99})
        self.assertIsNone(node)
        self.assertEqual(cands, [])
        node, cands = app_ui.find_node(nodes, {})
        self.assertIsNone(node)


# --------------------------------------------------------------------------- #
# adb command shaping
# --------------------------------------------------------------------------- #
class AdbCommandTest(HarnessCase):
    def test_serial_always_pinned(self):
        cmd = app_ui.adb_cmd(["shell", "wm", "size"])
        self.assertEqual(cmd[0], app_ui.ADB)
        self.assertEqual(cmd[1:3], ["-s", "ca8fcf7"])
        self.assertEqual(cmd[3:], ["shell", "wm", "size"])

    def test_timeouts_are_passed(self):
        app_ui.status()
        timeouts = [c for c in self.fake.calls]
        self.assertTrue(self.fake.calls)
        dump_timeout = None
        orig = self.fake.__call__

        def spy(args, timeout=None):
            nonlocal dump_timeout
            if args and args[0] == "shell" and "uiautomator" in args:
                dump_timeout = timeout
            elif args and args[0] == "exec-out":
                dump_timeout = timeout
            return orig(args, timeout)

        app_ui.run_adb = spy
        xml, err = app_ui.dump_ui()
        self.assertIsNone(err)
        self.assertEqual(dump_timeout, app_ui.DUMP_TIMEOUT)
        self.assertLessEqual(app_ui.DUMP_TIMEOUT, 20)

    def test_no_shell_true_and_utf8(self):
        with io.open(os.path.join(HERE, "app_ui.py"), encoding="utf-8") as fh:
            src = fh.read()
        self.assertIn('errors="replace"', src)
        self.assertIn("stdout=subprocess.PIPE", src)
        self.assertNotIn("shell=True", src)


# --------------------------------------------------------------------------- #
# Guard: the core requirement — no input unless foreground == our package
# --------------------------------------------------------------------------- #
class GuardTest(HarnessCase):
    def _assert_refused(self, result, needle=None):
        self.assertFalse(result["ok"], "tap must be refused: %s" % result)
        self.assertTrue(result.get("error"), "refusal must carry an error")
        if needle:
            self.assertIn(needle, result["error"])
        self.assert_no_input()
        self.assertTrue(app_ui.tap({"text": "Настройки"}).get("error"))

    def test_refuses_foreign_foreground_settings(self):
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        self.fake.set("dumpsys window", read_fixture("window_settings.txt"))
        result = app_ui.tap({"text": "Настройки"})
        self.assertFalse(result["ok"])
        self.assertIn("foreground=com.android.settings != com.v2ray.ang.fdroid", result["error"])
        self.assert_no_input()

    def test_refuses_home_launcher(self):
        self.fake.set("dumpsys activity", read_fixture("activity_home.txt"))
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertIn("foreground=com.android.launcher3", result["error"])
        self.assert_no_input()

    def test_refuses_keyguard(self):
        self.fake.set("dumpsys window", read_fixture("window_notification_shade.txt"))
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "keyguard_shown")
        self.assert_no_input()

    def test_refuses_screen_off(self):
        self.fake.set("dumpsys power", read_fixture("power_asleep.txt"))
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "screen_off")
        self.assert_no_input()

    def test_refuses_device_offline(self):
        self.fake.set("devices", read_fixture("devices_offline.txt"))
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "device_offline")
        self.assert_no_input()
        self.assertEqual(self.fake.calls, [["devices"]])

    def test_refuses_empty_dumpsys(self):
        self.fake.set("dumpsys activity", "")
        self.fake.set("dumpsys window", "")
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "foreground_unknown")
        self.assert_no_input()

    def test_refuses_inputmethod_focus(self):
        self.fake.set("dumpsys window", read_fixture("window_inputmethod.txt"))
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertIn("focus_mismatch", result["error"])
        self.assert_no_input()

    def test_refuses_release_package(self):
        self.fake.set("dumpsys activity",
                      "topResumedActivity=ActivityRecord{1a u0 com.v2ray.ang/com.v2ray.ang.ui.main.MainActivity t1}")
        self.fake.set("dumpsys window",
                      "mCurrentFocus=Window{9a u0 com.v2ray.ang/com.v2ray.ang.ui.main.MainActivity}\n"
                      "mFocusedApp=AppWindowToken{5b token=Token{d0 u0 com.v2ray.ang/com.v2ray.ang.ui.main.MainActivity}}\n"
                      "mDreamingLockscreen=false\nmShowingLockscreen=false\n")
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertIn("foreground=com.v2ray.ang != com.v2ray.ang.fdroid", result["error"])
        self.assert_no_input()

    def test_refuses_dump_failure(self):
        self.fake.set("uiautomator dump", (1, "", "ERROR: could not get idle state"))
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "dump_failed")
        self.assert_no_input()

    def test_guard_ok_on_our_app(self):
        st = app_ui.status()
        ok, reason = app_ui.guard(st)
        self.assertTrue(ok, reason)
        self.assertTrue(st["is_target"])
        self.assertTrue(st["safe_to_tap"])
        self.assertEqual(st["foreground"], app_ui.TARGET)
        self.assertEqual(st["screen"]["physical"], (1080, 2400))
        self.assertEqual(st["our_pid"], "6307")


# --------------------------------------------------------------------------- #
# tap
# --------------------------------------------------------------------------- #
class TapTest(HarnessCase):
    def test_tap_happy_path(self):
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["tap"], [972, 2266])
        taps = self.fake.input_taps()
        self.assertEqual(len(taps), 1)
        self.assertEqual(taps[0], ["shell", "input", "tap", "972", "2266"])
        self.assertEqual(result["foreground_before"], app_ui.TARGET)
        self.assertEqual(result["foreground_after"], app_ui.TARGET)

    def test_tap_no_match(self):
        result = app_ui.tap({"text": "Нет такой кнопки"})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "no_match")
        self.assertEqual(result["candidates"], [])
        self.assert_no_input()

    def test_tap_ambiguous(self):
        self.fake.set("exec-out cat", read_fixture("ui_duplicate.xml"))
        nodes, _ = app_ui.parse_ui_xml(read_fixture("ui_duplicate.xml"))
        # two non-clickable duplicates -> ambiguous
        nodes[1]["clickable"] = False
        result = app_ui.tap({"contains": "астройки"})
        self.assertTrue(result["ok"], "one clickable duplicate must win: %s" % result)
        self.fake.calls = []
        self.fake.set("exec-out cat", read_fixture("ui_duplicate.xml").replace('clickable="true"',
                                                                              'clickable="false"'))
        result = app_ui.tap({"text": "Настройки"})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "ambiguous")
        self.assertEqual(len(result["candidates"]), 2)
        self.assert_no_input()

    def test_tap_needs_selector(self):
        result = app_ui.tap({})
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "bad_args")
        self.assertEqual(self.fake.calls, [])

    def test_second_guard_before_input(self):
        """Foreground changes between the first status and the input command."""
        seq = [read_fixture("activity_v2rayng.txt"), read_fixture("activity_settings.txt")]

        def activity_fixture(args):
            return app_ui.AdbResult(0, seq.pop(0) if len(seq) > 1 else seq[0], "")

        self.fake.set("dumpsys activity", activity_fixture)
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(result["ok"])
        self.assertIn("foreground=com.android.settings", result["error"] or "")
        self.assert_no_input()


# --------------------------------------------------------------------------- #
# keys / text / swipe / screenshot / focus
# --------------------------------------------------------------------------- #
class KeyTest(HarnessCase):
    def test_denied_keys_never_sent(self):
        for name, expected in (("home", "KEYCODE_HOME"), ("recents", "KEYCODE_RECENTS"),
                               ("power", "KEYCODE_POWER"), ("sleep", "KEYCODE_SLEEP")):
            result = app_ui.key(name)
            self.assertFalse(result["ok"], name)
            self.assertTrue(result["error"].startswith("key_not_allowed"), result["error"])
            self.assertIn(expected, result["error"])
        self.assert_no_input()
        self.assertEqual(self.fake.calls, [], "denied keys must not even touch adb")

    def test_unknown_key_refused(self):
        result = app_ui.key("camera")
        self.assertFalse(result["ok"])
        self.assertTrue(result["error"].startswith("key_not_allowed"))

    def test_back_ok_stays_in_app(self):
        result = app_ui.key("back")
        self.assertTrue(result["ok"], result)
        self.assertEqual(self.fake.inputs(), [["shell", "input", "keyevent", "4"]])
        self.assertEqual(result["foreground_after"], app_ui.TARGET)
        self.assertNotIn("warn", result)

    def test_back_warns_when_foreground_changes(self):
        seq = [read_fixture("activity_v2rayng.txt"), read_fixture("activity_resumed_section.txt")]

        def activity_fixture(args):
            return app_ui.AdbResult(0, seq.pop(0) if len(seq) > 1 else seq[0], "")

        self.fake.set("dumpsys activity", activity_fixture)
        result = app_ui.key("back")
        self.assertTrue(result["ok"])
        self.assertEqual(result["foreground_after"], "com.yablio.sendfilestotv")
        self.assertIn("warn", result)
        self.assertIn("com.yablio.sendfilestotv", result["warn"])
        # the next tap is impossible without focus_app
        again = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(again["ok"])
        self.assertTrue(again["error"].startswith("foreground="))


# --------------------------------------------------------------------------- #
# D-pad keys of a remote (T11)
# --------------------------------------------------------------------------- #
class DpadKeyTest(HarnessCase):
    DPAD = (("dpad_up", 19), ("dpad_down", 20), ("dpad_left", 21),
            ("dpad_right", 22), ("dpad_center", 23))

    def test_dpad_center_ok_and_journal(self):
        result = app_ui.key("dpad_center")
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["keycode"], 23)
        self.assertEqual(self.fake.inputs(), [["shell", "input", "keyevent", "23"]])
        self.assertEqual(result["foreground_before"], app_ui.TARGET)
        self.assertEqual(result["foreground_after"], app_ui.TARGET)
        lines = self.journal_lines()
        self.assertEqual(len(lines), 1)
        entry = json.loads(lines[0])
        self.assertEqual(entry["tool"], "key")
        self.assertEqual(entry["args"]["name"], "dpad_center")
        self.assertTrue(entry["ok"])
        self.assertEqual(entry["result"], "ok")
        self.assertEqual(entry["foreground_before"], app_ui.TARGET)
        self.assertEqual(entry["foreground_after"], app_ui.TARGET)

    def test_all_five_dpad_keycodes(self):
        for name, code in self.DPAD:
            self.fake.calls = []
            result = app_ui.key(name)
            self.assertTrue(result["ok"], name)
            self.assertEqual(result["key"], name)
            self.assertEqual(result["keycode"], code, name)
            self.assertEqual(self.fake.inputs(), [["shell", "input", "keyevent", str(code)]])
            self.assertNotIn("warn", result)

    def test_dpad_center_refused_on_foreign_foreground(self):
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        self.fake.set("dumpsys window", read_fixture("window_settings.txt"))
        result = app_ui.key("dpad_center")
        self.assertFalse(result["ok"])
        self.assertIn("com.android.settings", result["error"])
        self.assert_no_input()
        entry = json.loads(self.journal_lines()[-1])
        self.assertEqual(entry["result"], "refused")

    def test_dpad_keys_are_not_denied_by_name(self):
        for name, _ in self.DPAD:
            self.assertNotIn(name, app_ui.DENY_KEYS)
            self.assertIn(name, app_ui.ALLOW_KEYS)
        self.assertEqual(len(app_ui.ALLOW_KEYS), 10)
        # the dangerous keys stay denied
        for name in ("home", "recents", "app_switch", "power", "sleep", "wakeup",
                     "menu", "volume_up", "media_play", "camera", "search", "call", "endcall"):
            self.assertIn(name, app_ui.DENY_KEYS)

    def test_home_still_denied_after_dpad_expansion(self):
        for name, expected in (("home", "KEYCODE_HOME"), ("power", "KEYCODE_POWER"),
                               ("recents", "KEYCODE_RECENTS")):
            result = app_ui.key(name)
            self.assertFalse(result["ok"], name)
            self.assertIn(expected, result["error"])
        self.assertEqual(self.fake.calls, [])

    def test_dpad_is_not_a_coordinate_tap(self):
        result = app_ui.key("dpad_up")
        self.assertTrue(result["ok"], result)
        self.assertEqual(self.fake.input_taps(), [])
        self.assertNotIn("tap", result)

    def test_dpad_warns_when_foreground_changes(self):
        seq = [read_fixture("activity_v2rayng.txt"), read_fixture("activity_resumed_section.txt")]

        def activity_fixture(args):
            return app_ui.AdbResult(0, seq.pop(0) if len(seq) > 1 else seq[0], "")

        self.fake.set("dumpsys activity", activity_fixture)
        result = app_ui.key("dpad_center")
        self.assertTrue(result["ok"])
        self.assertEqual(result["foreground_after"], "com.yablio.sendfilestotv")
        self.assertIn("warn", result)

    def test_dpad_center_exit_code_ok(self):
        result = app_ui.key("dpad_center")
        self.assertEqual(app_ui.exit_code(result), 0)

    def test_dpad_center_keycode_prefix_accepted(self):
        result = app_ui.key("KEYCODE_DPAD_CENTER")
        self.assertTrue(result["ok"], result)
        self.assertEqual(self.fake.inputs(), [["shell", "input", "keyevent", "23"]])

    def test_cli_dpad_up_code_0_one_json_line(self):
        buf = io.StringIO()
        old = sys.stdout
        sys.stdout = buf
        try:
            code = app_ui.main(["key", "dpad_up"])
        finally:
            sys.stdout = old
        self.assertEqual(code, 0)
        lines = [ln for ln in buf.getvalue().splitlines() if ln.strip()]
        self.assertEqual(len(lines), 1)
        payload = json.loads(lines[0])
        self.assertTrue(payload["ok"])
        self.assertEqual(payload["keycode"], 19)


class TextTest(HarnessCase):
    def test_ascii_text(self):
        result = app_ui.input_text("v2ray.com")
        self.assertTrue(result["ok"], result)
        self.assertEqual(self.fake.inputs(), [["shell", "input", "text", "'v2ray.com'"]])
        self.assertEqual(result["text_len"], 9)

    def test_space_becomes_percent_s(self):
        result = app_ui.input_text("a b")
        self.assertTrue(result["ok"], result)
        self.assertEqual(self.fake.inputs(), [["shell", "input", "text", "'a%sb'"]])

    def test_non_ascii_refused(self):
        result = app_ui.input_text("Настройки")
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "non_ascii_not_supported")
        self.assertIn("hint", result)
        self.assert_no_input()

    def test_percent_and_quote_refused(self):
        for text in ("100%", "it's"):
            result = app_ui.input_text(text)
            self.assertFalse(result["ok"], text)
            self.assertEqual(result["error"], "bad_text", result)
        self.assert_no_input()

    def test_semicolon_is_quoted_not_metachar(self):
        result = app_ui.input_text("a;b c")
        self.assertTrue(result["ok"], result)
        self.assertEqual(self.fake.inputs(), [["shell", "input", "text", "'a;b%sc'"]])

    def test_text_into_field_taps_first(self):
        result = app_ui.input_text("v2ray.com", into={"desc": "Запустить службу"})
        self.assertTrue(result["ok"], result)
        self.assertEqual(len(self.fake.input_taps()), 1)
        self.assertEqual(self.fake.inputs()[-1], ["shell", "input", "text", "'v2ray.com'"])

    def test_text_refused_when_foreign(self):
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        result = app_ui.input_text("abc")
        self.assertFalse(result["ok"])
        self.assertIn("foreground=com.android.settings", result["error"])
        self.assert_no_input()


class SwipeTest(HarnessCase):
    def test_swipe_screen_up(self):
        result = app_ui.swipe("up", fraction=0.6)
        self.assertTrue(result["ok"], result)
        swipes = [c for c in self.fake.inputs() if c[2] == "swipe"]
        self.assertEqual(len(swipes), 1)
        self.assertEqual(len(swipes[0]), 8)
        self.assertEqual(swipes[0][-1], "300")
        self.assertEqual(swipes[0][3], "540")

    def test_swipe_inside_node(self):
        result = app_ui.swipe("up", selector={"desc": "Запустить службу"})
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["swipe"][0], 972)

    def test_swipe_refused_when_foreign(self):
        self.fake.set("dumpsys activity", read_fixture("activity_home.txt"))
        result = app_ui.swipe("down")
        self.assertFalse(result["ok"])
        self.assert_no_input()


class FocusAndShotTest(HarnessCase):
    def test_focus_app_starts_only_our_main_activity(self):
        seq = [read_fixture("activity_settings.txt"), read_fixture("activity_settings.txt"),
               read_fixture("activity_v2rayng.txt")]
        window_seq = [read_fixture("window_v2rayng.txt")]

        def activity_fixture(args):
            return app_ui.AdbResult(0, seq.pop(0) if len(seq) > 1 else seq[0], "")

        self.fake.set("dumpsys activity", activity_fixture)
        self.fake.set("dumpsys window", window_seq[0])
        result = app_ui.focus_app()
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["foreground"], app_ui.TARGET)
        self.assertEqual(result["foreground_activity"], "com.v2ray.ang.ui.main.MainActivity")
        am_calls = [c for c in self.fake.calls if c[:2] == ["shell", "am"]]
        self.assertEqual(am_calls, [["shell", "am", "start", "-n",
                                     "com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity"]])

    def test_focus_app_refused_on_keyguard(self):
        self.fake.set("dumpsys window", read_fixture("window_notification_shade.txt"))
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        result = app_ui.focus_app(wake=True)
        self.assertFalse(result["ok"])
        self.assertEqual(result["error"], "keyguard_shown")
        self.assert_no_input()
        self.assertFalse([c for c in self.fake.calls if "am start" in " ".join(c)])

    def test_focus_app_wake_uses_keycode_wakeup(self):
        seq = [read_fixture("power_asleep.txt"), read_fixture("power_awake.txt")]

        def power_fixture(args):
            return app_ui.AdbResult(0, seq.pop(0) if len(seq) > 1 else seq[0], "")

        self.fake.set("dumpsys power", power_fixture)
        self.fake.set("dumpsys activity", read_fixture("activity_v2rayng.txt"))
        result = app_ui.focus_app(wake=True, relaunch=False)
        self.assertTrue(result["ok"], result)
        self.assertEqual(self.fake.inputs(), [["shell", "input", "keyevent", "224"]])
        self.assertNotIn("keyevent 26", " ".join(self.fake.commands()))

    def test_focus_app_already_in_front_sends_no_am_start(self):
        result = app_ui.focus_app()
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["waited_ms"], 0)
        self.assertFalse([c for c in self.fake.calls if "am start" in " ".join(c)])
        self.assert_no_input()

    def test_focus_app_relaunches_foreign_app(self):
        seq = [read_fixture("activity_settings.txt"), read_fixture("activity_v2rayng.txt")]

        def activity_fixture(args):
            return app_ui.AdbResult(0, seq.pop(0) if len(seq) > 1 else seq[0], "")

        self.fake.set("dumpsys activity", activity_fixture)
        self.fake.set("dumpsys window", read_fixture("window_settings.txt"))
        result = app_ui.focus_app(wake=False)
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["foreground"], app_ui.TARGET)
        am_calls = [c for c in self.fake.calls if c[:2] == ["shell", "am"]]
        self.assertEqual(len(am_calls), 1)
        self.assert_no_input()

    def test_screenshot(self):
        tmp = tempfile.mkdtemp(prefix="v2shot-")
        path = os.path.join(tmp, "shot.png")
        result = app_ui.screenshot(path)
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["path"], path)
        cmds = self.fake.commands()
        self.assertTrue(any("screencap -p /sdcard/v2ui.png" in c for c in cmds))
        self.assertTrue(any(c.startswith("pull /sdcard/v2ui.png") for c in cmds))
        self.assertTrue(any(c.startswith("shell rm -f /sdcard/v2ui.png") for c in cmds))


# --------------------------------------------------------------------------- #
# ui_dump
# --------------------------------------------------------------------------- #
class UiDumpTest(HarnessCase):
    def test_dump_read_only(self):
        result = app_ui.ui_dump(limit=5)
        self.assertTrue(result["ok"], result)
        self.assertEqual(result["total"], len(result["nodes"]) + 0 if not result["truncated"] else result["total"])
        self.assertTrue(result["truncated"])
        self.assertEqual(len(result["nodes"]), 5)
        self.assertEqual(result["foreground"], app_ui.TARGET)
        self.assert_no_input()

    def test_dump_has_launch_node(self):
        result = app_ui.ui_dump(limit=200)
        self.assertTrue(result["ok"])
        descs = [n["desc"] for n in result["nodes"]]
        self.assertIn("Запустить службу", descs)
        node = [n for n in result["nodes"] if n["desc"] == "Запустить службу"][0]
        self.assertEqual(node["c"], [972, 2266])

    def test_dump_works_with_foreign_foreground(self):
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        self.fake.set("dumpsys window", read_fixture("window_settings.txt"))
        result = app_ui.ui_dump(limit=10)
        self.assertTrue(result["ok"], result)
        self.assertFalse(result["is_target"])
        self.assertIn("warning", result)
        self.assert_no_input()


# --------------------------------------------------------------------------- #
# Journal
# --------------------------------------------------------------------------- #
class JournalTest(HarnessCase):
    def test_ok_call_writes_one_jsonl_line(self):
        app_ui.tap({"desc": "Запустить службу"})
        lines = self.journal_lines()
        self.assertEqual(len(lines), 1)
        entry = json.loads(lines[0])
        for key in ("ts", "tool", "args", "foreground_before", "foreground_after", "ok", "result"):
            self.assertIn(key, entry)
        self.assertEqual(entry["tool"], "tap")
        self.assertEqual(entry["result"], "ok")
        self.assertTrue(entry["ts"].endswith("Z"))
        self.assertEqual(entry["foreground_before"], app_ui.TARGET)
        self.assertEqual(entry["foreground_after"], app_ui.TARGET)
        self.assertEqual(entry["args"]["desc"], "Запустить службу")

    def test_refused_call_is_logged_as_refused(self):
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        self.fake.set("dumpsys window", read_fixture("window_settings.txt"))
        app_ui.tap({"text": "Настройки"})
        entry = json.loads(self.journal_lines()[0])
        self.assertEqual(entry["result"], "refused")
        self.assertFalse(entry["ok"])
        self.assertEqual(entry["foreground_before"], "com.android.settings")
        self.assertIn("foreground=com.android.settings", entry["error"])

    def test_url_is_redacted_and_long_text_truncated(self):
        app_ui.input_text("https://example.com/sub?token=abc")
        entry = json.loads(self.journal_lines()[0])
        self.assertIn("<redacted:len=", entry["args"]["text"])
        self.assertNotIn("token=abc", json.dumps(entry, ensure_ascii=False))
        long_text = "a" * 200
        app_ui.input_text(long_text)
        entry = json.loads(self.journal_lines()[1])
        self.assertLessEqual(len(entry["args"]["text"]), 120)
        self.assertTrue(entry["args"]["text"].endswith("…"))

    def test_status_dump_and_shot_are_logged(self):
        app_ui.app_status()
        app_ui.ui_dump(limit=3)
        tools = [json.loads(ln)["tool"] for ln in self.journal_lines()]
        self.assertEqual(tools, ["app_status", "ui_dump"])
        for ln in self.journal_lines():
            json.loads(ln)  # every line is valid JSON

    def test_journal_failure_does_not_cancel_the_tap(self):
        app_ui.JOURNAL = os.path.join(HERE, "no-such-dir-xyz", "a", "b.log")
        app_ui.JOURNAL = "Z:\\definitely\\missing\\drive\\ui-harness.log"
        result = app_ui.tap({"desc": "Запустить службу"})
        self.assertTrue(result["ok"], result)
        self.assertIn("journal_error", result)


# --------------------------------------------------------------------------- #
# Exit codes / CLI
# --------------------------------------------------------------------------- #
class ExitCodeTest(HarnessCase):
    def test_status_ok_code(self):
        self.assertEqual(app_ui.exit_code(app_ui.app_status()), 0)

    def test_refusal_codes(self):
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        self.fake.set("dumpsys window", read_fixture("window_settings.txt"))
        self.assertEqual(app_ui.exit_code(app_ui.tap({"text": "x"})), 2)
        self.assertEqual(app_ui.exit_code(app_ui.key("home")), 2)
        self.assertEqual(app_ui.exit_code(app_ui.input_text("Настройки")), 2)

    def test_no_match_code_is_4(self):
        result = app_ui.tap({"text": "нет такой"})
        self.assertEqual(app_ui.exit_code(result), 4)

    def test_offline_status_code_is_2(self):
        self.fake.set("devices", read_fixture("devices_offline.txt"))
        self.assertEqual(app_ui.exit_code(app_ui.app_status()), 2)


class CliSubprocessTest(unittest.TestCase):
    """CLI paths that never reach adb (argument errors, denied keys)."""

    def setUp(self):
        self._tmp = tempfile.mkdtemp(prefix="v2cli-")
        self._env = dict(os.environ)
        self._env["PYTHONIOENCODING"] = "utf-8"
        self._env["PYTHONUTF8"] = "1"
        self._env["V2RAYNG_UI_JOURNAL"] = os.path.join(self._tmp, "ui-harness.log")

    def _run(self, *args):
        return subprocess.run(
            [PYTHON, "-u", os.path.join(HERE, "app_ui.py")] + list(args),
            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
            encoding="utf-8", errors="replace", timeout=60, env=self._env,
        )

    def test_raw_coordinates_rejected_with_code_3(self):
        proc = self._run("tap", "972", "2266")
        self.assertEqual(proc.returncode, 3, proc.stderr)
        payload = json.loads(proc.stdout.strip().splitlines()[-1])
        self.assertFalse(payload["ok"])
        self.assertEqual(payload["error"], "bad_args")

    def test_missing_selector_code_3(self):
        proc = self._run("tap")
        self.assertEqual(proc.returncode, 3)

    def test_key_home_code_2(self):
        proc = self._run("key", "home")
        self.assertEqual(proc.returncode, 2, proc.stderr)
        payload = json.loads(proc.stdout.strip())
        self.assertFalse(payload["ok"])
        self.assertTrue(payload["error"].startswith("key_not_allowed"))
        self.assertIn("KEYCODE_HOME", payload["error"])

    def test_text_cyrillic_code_2(self):
        proc = self._run("text", "Настройки")
        self.assertEqual(proc.returncode, 2, proc.stderr)
        payload = json.loads(proc.stdout.strip())
        self.assertEqual(payload["error"], "non_ascii_not_supported")


class CliInProcessTest(HarnessCase):
    def test_cli_status_one_json_line(self):
        buf = io.StringIO()
        old = sys.stdout
        sys.stdout = buf
        try:
            code = app_ui.main(["status"])
        finally:
            sys.stdout = old
        self.assertEqual(code, 0)
        lines = [ln for ln in buf.getvalue().splitlines() if ln.strip()]
        self.assertEqual(len(lines), 1)
        payload = json.loads(lines[0])
        self.assertTrue(payload["ok"])

    def test_cli_tap_text_foreign_foreground_code_2(self):
        self.fake.set("dumpsys activity", read_fixture("activity_settings.txt"))
        self.fake.set("dumpsys window", read_fixture("window_settings.txt"))
        buf = io.StringIO()
        old = sys.stdout
        sys.stdout = buf
        try:
            code = app_ui.main(["tap", "--text", "Настройки"])
        finally:
            sys.stdout = old
        self.assertEqual(code, 2)
        payload = json.loads(buf.getvalue().strip().splitlines()[-1])
        self.assertFalse(payload["ok"])
        self.assertIn("com.android.settings", payload["error"])
        self.assert_no_input()

    def test_cli_tap_desc_happy_path(self):
        buf = io.StringIO()
        old = sys.stdout
        sys.stdout = buf
        try:
            code = app_ui.main(["tap", "--desc", "Запустить службу"])
        finally:
            sys.stdout = old
        self.assertEqual(code, 0)
        payload = json.loads(buf.getvalue().strip())
        self.assertEqual(payload["tap"], [972, 2266])


# --------------------------------------------------------------------------- #
# MCP server (stdio JSON-RPC, no device)
# --------------------------------------------------------------------------- #
MCP = os.path.join(HERE, "app_ui_mcp.py")


def mcp_exchange(lines, env_extra=None):
    env = dict(os.environ)
    env["PYTHONIOENCODING"] = "utf-8"
    env["PYTHONUTF8"] = "1"
    if env_extra:
        env.update(env_extra)
    proc = subprocess.run(
        [PYTHON, "-u", MCP],
        input="\n".join(lines) + "\n",
        stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        encoding="utf-8", errors="replace", timeout=90, env=env,
    )
    return proc


class McpProtocolTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.mkdtemp(prefix="v2mcp-")
        self.journal = os.path.join(tmp, "ui-harness.log")
        self.env = {"V2RAYNG_UI_JOURNAL": self.journal}

    def test_initialize_tools_list_and_unknown_tool(self):
        lines = [
            json.dumps({"jsonrpc": "2.0", "id": 1, "method": "initialize",
                        "params": {"protocolVersion": "2025-03-26", "capabilities": {},
                                   "clientInfo": {"name": "test", "version": "1"}}}),
            json.dumps({"jsonrpc": "2.0", "method": "notifications/initialized"}),
            json.dumps({"jsonrpc": "2.0", "id": 2, "method": "tools/list"}),
            json.dumps({"jsonrpc": "2.0", "id": 3, "method": "tools/call",
                        "params": {"name": "no_such_tool", "arguments": {}}}),
            json.dumps({"jsonrpc": "2.0", "id": 4, "method": "ping"}),
        ]
        proc = mcp_exchange(lines, self.env)
        self.assertEqual(proc.returncode, 0, proc.stderr)
        out_lines = [ln for ln in proc.stdout.splitlines() if ln.strip()]
        self.assertEqual(len(out_lines), 4, "exactly 4 JSON-RPC answers: %s" % out_lines)
        objs = [json.loads(ln) for ln in out_lines]
        for obj in objs:
            self.assertEqual(obj["jsonrpc"], "2.0")
        self.assertEqual([o.get("id") for o in objs], [1, 2, 3, 4])
        by_id = {o["id"]: o for o in objs}
        self.assertIn(by_id[1]["result"]["protocolVersion"], ("2025-06-18", "2025-03-26", "2024-11-05"))
        self.assertEqual(by_id[1]["result"]["serverInfo"]["name"], "v2rayng_ui")
        self.assertEqual(by_id[3]["error"]["code"], -32602)
        self.assertEqual(by_id[4]["result"], {})

    def test_tools_list_has_eight_tools_with_schemas(self):
        proc = mcp_exchange([json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/list"})], self.env)
        objs = [json.loads(ln) for ln in proc.stdout.splitlines() if ln.strip()]
        self.assertEqual(len(objs), 1)
        tools = objs[0]["result"]["tools"]
        names = [t["name"] for t in tools]
        self.assertEqual(names, ["app_status", "focus_app", "ui_dump", "tap", "swipe",
                                 "input_text", "key", "screenshot"])
        for t in tools:
            self.assertEqual(t["inputSchema"]["type"], "object")
            self.assertIn("com.v2ray.ang.fdroid", t["description"])
            self.assertTrue(t["description"])

    def test_broken_line_is_skipped_and_stdout_stays_pure_json(self):
        lines = [
            "{not json at all",
            json.dumps({"jsonrpc": "2.0", "id": 1, "method": "ping"}),
            json.dumps({"jsonrpc": "2.0", "id": 2, "method": "does/not/exist"}),
        ]
        proc = mcp_exchange(lines, self.env)
        self.assertEqual(proc.returncode, 0)
        out_lines = [ln for ln in proc.stdout.splitlines() if ln.strip()]
        self.assertEqual(len(out_lines), 2)
        for ln in out_lines:
            obj = json.loads(ln)
            self.assertEqual(obj["jsonrpc"], "2.0")
        objs = [json.loads(ln) for ln in out_lines]
        self.assertEqual(objs[1]["error"]["code"], -32601)
        self.assertNotEqual(proc.stderr.strip(), "", "log lines must go to stderr")

    def test_tools_call_guard_without_adb(self):
        """adb is unavailable -> status fails -> tap is refused, nothing is executed."""
        lines = [
            json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/call",
                        "params": {"name": "app_status", "arguments": {}}}),
            json.dumps({"jsonrpc": "2.0", "id": 2, "method": "tools/call",
                        "params": {"name": "tap", "arguments": {"text": "Настройки"}}}),
            json.dumps({"jsonrpc": "2.0", "id": 3, "method": "tools/call",
                        "params": {"name": "key", "arguments": {"name": "home"}}}),
        ]
        env = dict(self.env)
        env["V2RAYNG_UI_ADB"] = r"C:\no-such-dir-xyz\adb.exe"
        proc = mcp_exchange(lines, env)
        self.assertEqual(proc.returncode, 0, proc.stderr)
        objs = [json.loads(ln) for ln in proc.stdout.splitlines() if ln.strip()]
        self.assertEqual(len(objs), 3)
        status = json.loads(objs[0]["result"]["content"][0]["text"])
        self.assertFalse(status["online"])
        self.assertFalse(status["safe_to_tap"])
        tap = json.loads(objs[1]["result"]["content"][0]["text"])
        self.assertFalse(tap["ok"])
        self.assertTrue(tap["error"].startswith(("adb_unavailable", "device_offline")), tap["error"])
        self.assertFalse(objs[1]["result"]["isError"])
        key = json.loads(objs[2]["result"]["content"][0]["text"])
        self.assertFalse(key["ok"])
        self.assertTrue(key["error"].startswith("key_not_allowed: KEYCODE_HOME"))

    def test_journal_contains_refused_entries(self):
        lines = [
            json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/call",
                        "params": {"name": "tap", "arguments": {"text": "Настройки"}}}),
        ]
        env = dict(self.env)
        env["V2RAYNG_UI_ADB"] = r"C:\no-such-dir-xyz\adb.exe"
        mcp_exchange(lines, env)
        with io.open(self.journal, encoding="utf-8") as fh:
            entries = [json.loads(ln) for ln in fh.read().splitlines() if ln.strip()]
        self.assertEqual(len(entries), 1)
        self.assertEqual(entries[0]["tool"], "tap")
        self.assertEqual(entries[0]["result"], "refused")
        self.assertFalse(entries[0]["ok"])


# --------------------------------------------------------------------------- #
# Target package selection (T11-б): fdroid (default) / tv, release never
# --------------------------------------------------------------------------- #
class TargetSelectionTest(HarnessCase):
    """The harness guards one of two builds; the release package is always refused."""

    def setUp(self):
        super().setUp()
        self._orig_target = app_ui.TARGET
        self._orig_boot_error = app_ui.TARGET_BOOT_ERROR
        self._orig_env = os.environ.get(app_ui.TARGET_ENV)
        os.environ.pop(app_ui.TARGET_ENV, None)
        app_ui.set_target(app_ui.DEFAULT_TARGET)

    def tearDown(self):
        app_ui.TARGET = self._orig_target
        app_ui.TARGET_BOOT_ERROR = self._orig_boot_error
        if self._orig_env is None:
            os.environ.pop(app_ui.TARGET_ENV, None)
        else:
            os.environ[app_ui.TARGET_ENV] = self._orig_env
        super().tearDown()

    def _use_tv_foreground(self):
        for name, needle in (("activity_v2rayng.txt", "dumpsys activity"),
                             ("window_v2rayng.txt", "dumpsys window")):
            self.fake.set(needle, read_fixture(name).replace("com.v2ray.ang.fdroid",
                                                             "com.v2ray.ang.tv"))

    def _use_release_foreground(self):
        self.fake.set(
            "dumpsys activity",
            "topResumedActivity=ActivityRecord{1a u0 com.v2ray.ang/com.v2ray.ang.ui.main.MainActivity t1}")
        self.fake.set(
            "dumpsys window",
            "mCurrentFocus=Window{9a u0 com.v2ray.ang/com.v2ray.ang.ui.main.MainActivity}\n"
            "mFocusedApp=AppWindowToken{5b token=Token{d0 u0 com.v2ray.ang/com.v2ray.ang.ui.main.MainActivity}}\n"
            "mDreamingLockscreen=false\nmShowingLockscreen=false\n")

    def test_default_target_is_fdroid(self):
        self.assertEqual(app_ui.DEFAULT_TARGET, "com.v2ray.ang.fdroid")
        self.assertEqual(app_ui.TARGET, "com.v2ray.ang.fdroid")
        self.assertEqual(app_ui.resolve_target(None), ("com.v2ray.ang.fdroid", None))
        st = app_ui.status()
        self.assertEqual(st["target"], "com.v2ray.ang.fdroid")
        self.assertTrue(st["safe_to_tap"], st)

    def test_env_variable_selects_the_tv_build(self):
        os.environ[app_ui.TARGET_ENV] = "com.v2ray.ang.tv"
        self.assertEqual(app_ui.resolve_target(None), ("com.v2ray.ang.tv", None))
        self.assertIsNone(app_ui.set_target(None))
        self.assertEqual(app_ui.TARGET, "com.v2ray.ang.tv")

    def test_tv_target_accepts_the_tv_package_and_refuses_fdroid(self):
        self.assertIsNone(app_ui.set_target("com.v2ray.ang.tv"))
        self._use_tv_foreground()
        st = app_ui.status()
        self.assertEqual(st["target"], "com.v2ray.ang.tv")
        self.assertTrue(st["is_target"], st)
        self.assertTrue(st["safe_to_tap"], st)
        self.assertEqual(st["foreground"], "com.v2ray.ang.tv")
        # the fdroid build is a foreign package now
        self.fake.set("dumpsys activity", read_fixture("activity_v2rayng.txt"))
        self.fake.set("dumpsys window", read_fixture("window_v2rayng.txt"))
        refused = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(refused["ok"])
        self.assertIn("foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv", refused["error"])
        self.assert_no_input()

    def test_release_package_is_refused_under_any_target(self):
        self.assertEqual(
            app_ui.resolve_target("com.v2ray.ang")[1].split(":")[0], "dangerous_package")
        self.assertIsNotNone(app_ui.set_target("com.v2ray.ang"))
        self.assertEqual(app_ui.TARGET, "com.v2ray.ang.fdroid",
                         "a refused target must not be applied")
        self.assertIsNone(app_ui.set_target("com.v2ray.ang.tv"))
        self._use_release_foreground()
        refused = app_ui.tap({"desc": "Запустить службу"})
        self.assertFalse(refused["ok"])
        self.assertIn("foreground=com.v2ray.ang != com.v2ray.ang.tv", refused["error"])
        self.assert_no_input()
        ok, reason = app_ui.guard(app_ui.status())
        self.assertFalse(ok)
        self.assertTrue(reason.startswith("foreground="), reason)

    def test_unknown_target_is_rejected(self):
        err = app_ui.set_target("com.example.other")
        self.assertIsNotNone(err)
        self.assertIn("bad_args", err)
        self.assertEqual(app_ui.TARGET, "com.v2ray.ang.fdroid")

    def test_am_start_component_uses_the_tv_package(self):
        self.assertIsNone(app_ui.set_target("com.v2ray.ang.tv"))
        seq = [
            read_fixture("activity_settings.txt"),
            read_fixture("activity_v2rayng.txt").replace("com.v2ray.ang.fdroid", "com.v2ray.ang.tv"),
        ]

        def activity_fixture(args):
            return app_ui.AdbResult(0, seq.pop(0) if len(seq) > 1 else seq[0], "")

        self.fake.set("dumpsys activity", activity_fixture)
        self.fake.set("dumpsys window",
                      read_fixture("window_v2rayng.txt").replace("com.v2ray.ang.fdroid",
                                                                 "com.v2ray.ang.tv"))
        result = app_ui.focus_app(wake=False, relaunch=True)
        self.assertTrue(result["ok"], result)
        starts = [c for c in self.fake.calls if c[:3] == ["shell", "am", "start"]]
        self.assertTrue(starts, self.fake.commands())
        self.assertEqual(starts[0][4], "com.v2ray.ang.tv/com.v2ray.ang.ui.main.MainActivity")

    def test_journal_line_carries_the_target_package(self):
        self.assertIsNone(app_ui.set_target("com.v2ray.ang.tv"))
        self._use_tv_foreground()
        result = app_ui.key("dpad_center")
        self.assertTrue(result["ok"], result)
        entries = [json.loads(ln) for ln in self.journal_lines()]
        self.assertEqual(len(entries), 1)
        self.assertEqual(entries[0]["target"], "com.v2ray.ang.tv")
        self.assertEqual(entries[0]["foreground_before"], "com.v2ray.ang.tv")
        self.assertEqual(entries[0]["foreground_after"], "com.v2ray.ang.tv")

    def test_refused_entry_is_logged_with_the_target(self):
        self.assertIsNone(app_ui.set_target("com.v2ray.ang.tv"))
        self._use_release_foreground()
        self.assertFalse(app_ui.key("dpad_center")["ok"])
        entries = [json.loads(ln) for ln in self.journal_lines()]
        self.assertEqual(entries[-1]["result"], "refused")
        self.assertEqual(entries[-1]["target"], "com.v2ray.ang.tv")

    def test_cli_target_flag_rejects_the_release_package(self):
        buf = io.StringIO()
        err = io.StringIO()
        old_out, old_err = sys.stdout, sys.stderr
        sys.stdout, sys.stderr = buf, err
        try:
            code = app_ui.main(["--target", "com.v2ray.ang", "status"])
        finally:
            sys.stdout, sys.stderr = old_out, old_err
        self.assertEqual(code, 3)
        payload = json.loads(buf.getvalue().strip())
        self.assertFalse(payload["ok"])
        self.assertTrue(payload["error"].startswith("dangerous_package"), payload)
        self.assertEqual(self.fake.calls, [], "no adb command may run with a refused target")

    def test_cli_target_flag_selects_tv_for_the_call(self):
        self._use_tv_foreground()
        buf = io.StringIO()
        err = io.StringIO()
        old_out, old_err = sys.stdout, sys.stderr
        sys.stdout, sys.stderr = buf, err
        try:
            code = app_ui.main(["--target", "com.v2ray.ang.tv", "status"])
        finally:
            sys.stdout, sys.stderr = old_out, old_err
        self.assertEqual(code, 0, err.getvalue())
        payload = json.loads(buf.getvalue().strip())
        self.assertTrue(payload["safe_to_tap"], payload)
        self.assertEqual(payload["target"], "com.v2ray.ang.tv")


if __name__ == "__main__":
    unittest.main(verbosity=2)
