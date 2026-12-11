#!/usr/bin/env python3
"""Drive My Launcher on an emulator and capture every screen.

Uses adb input plus UiAutomator dumps to tap by visible text, so it
survives layout changes. Every step is best-effort: failures are logged
and a screenshot is still taken, so a broken screen is visible in the
artifacts instead of aborting the run.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.mylauncher.app"
OUT = "screenshots"
W, H = 480, 854
os.makedirs(OUT, exist_ok=True)
log = open(os.path.join(OUT, "drive-log.txt"), "w")


def note(msg):
    print(msg, flush=True)
    log.write(msg + "\n")
    log.flush()


def adb(*args, timeout=60):
    return subprocess.run(["adb", *args], capture_output=True,
                          text=True, timeout=timeout)


def shell(*args, timeout=60):
    return adb("shell", *args, timeout=timeout)


def shot(name):
    time.sleep(1.2)
    path = os.path.join(OUT, name + ".png")
    with open(path, "wb") as fh:
        subprocess.run(["adb", "exec-out", "screencap", "-p"],
                       stdout=fh, timeout=60)
    note("shot " + name + " " + str(os.path.getsize(path)))


def dump_nodes():
    shell("uiautomator", "dump", "/sdcard/window_dump.xml")
    raw = shell("cat", "/sdcard/window_dump.xml").stdout
    nodes = []
    try:
        root = ET.fromstring(raw)
    except Exception as exc:
        note("dump parse failed: " + str(exc))
        return nodes
    for node in root.iter("node"):
        bounds = node.get("bounds", "")
        match = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
        if not match:
            continue
        x1, y1, x2, y2 = (int(v) for v in match.groups())
        nodes.append({
            "text": node.get("text", ""),
            "desc": node.get("content-desc", ""),
            "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
            "w": x2 - x1, "h": y2 - y1,
        })
    return nodes


def find(text, exact=False):
    nodes = dump_nodes()
    for node in nodes:
        value = node["text"] or node["desc"]
        if exact and value == text:
            return node
        if not exact and text.lower() in value.lower():
            return node
    return None


def tap_xy(x, y):
    shell("input", "tap", str(int(x)), str(int(y)))
    time.sleep(0.9)


def tap_frac(fx, fy):
    tap_xy(W * fx, H * fy)


def swipe(x1, y1, x2, y2, ms=350):
    shell("input", "swipe", str(int(x1)), str(int(y1)),
          str(int(x2)), str(int(y2)), str(ms))
    time.sleep(1.0)


def swipe_frac(x1, y1, x2, y2, ms=350):
    swipe(W * x1, H * y1, W * x2, H * y2, ms)


def long_press(x, y, ms=900):
    swipe(x, y, x, y, ms)


def key(code):
    shell("input", "keyevent", code)
    time.sleep(0.9)


def tap_text(text, exact=False, scrolls=4):
    for attempt in range(scrolls + 1):
        node = find(text, exact)
        if node:
            note("tap text " + text + " at " + str(node["cx"]) +
                 "," + str(node["cy"]))
            tap_xy(node["cx"], node["cy"])
            return True
        if attempt < scrolls:
            swipe_frac(0.5, 0.78, 0.5, 0.35, 300)
    note("NOT FOUND text: " + text)
    return False


def start(component, *extras):
    shell("am", "start", "-n", PKG + "/" + component, *extras)
    time.sleep(1.6)


def home():
    start(".MainActivity")


def back():
    key("KEYCODE_BACK")


def main():
    apk = sys.argv[1] if len(sys.argv) > 1 else (
        "app/build/outputs/apk/debug/app-debug.apk")
    shell("wm", "size", str(W) + "x" + str(H))
    shell("wm", "density", "240")
    shell("settings", "put", "global", "window_animation_scale", "1")
    shell("settings", "put", "global", "transition_animation_scale", "1")
    result = adb("install", "-r", apk, timeout=180)
    note("install: " + (result.stdout + result.stderr).strip())
    shell("pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    shell("cmd", "role", "add-role-holder", "android.app.role.HOME", PKG); shell("cmd", "package", "set-home-activity", PKG + "/.MainActivity"); shell("logcat", "-c")

    # First run and default home.
    home()
    time.sleep(3); shot("01-first-run")
    time.sleep(2); tap_text("KEEP CLASSIC", scrolls=0) or tap_frac(0.34, 0.79); shot("01b-make-default"); tap_text("LATER", scrolls=0) or tap_frac(0.34, 0.79)
    shot("02-home-default")
    swipe_frac(0.85, 0.5, 0.15, 0.5, 300)
    shot("03-home-page-swipe-left")
    swipe_frac(0.15, 0.5, 0.85, 0.5, 300)
    shot("04-home-page-swipe-back")

    # Long-press home menu (empty area near top).
    long_press(W * 0.5, H * 0.32)
    shot("05-home-long-press-menu")
    back()

    # Every preset, ending on Qin.
    presets = ["Classic", "Pixel", "Samsung", "Minimal", "Big Icons",
               "Kids", "Compact", "Elegant", "Qin"]
    for preset in presets:
        start(".SettingsActivity", "--es", "section", "presets")
        if preset == "Qin":
            shot("06-settings-presets")
        tap_text(preset)
        home()
        shot("07-preset-" + preset.lower().replace(" ", "-"))

    # Qin pages and gestures.
    shot("08-qin-page1")
    swipe_frac(0.85, 0.5, 0.15, 0.5, 300)
    shot("09-qin-page2-apps")
    swipe_frac(0.85, 0.5, 0.15, 0.5, 300)
    shot("10-qin-page3-apps")
    swipe_frac(0.15, 0.5, 0.85, 0.5, 300)
    swipe_frac(0.15, 0.5, 0.85, 0.5, 300)
    shot("11-qin-back-to-page1")
    # Double-tap hidden space.
    shell("input", "tap", "240", "384")
    shell("input", "tap", "240", "384")
    shot("12-hidden-space-doubletap")
    back()
    home()
    # Swipe down notifications, then back.
    swipe_frac(0.5, 0.02, 0.5, 0.45, 300)
    shot("13-notifications-swipe-down")
    back()
    home()

    # Drawer via swipe up, tabs, search, edge-swipe close.
    swipe_frac(0.5, 0.92, 0.5, 0.35, 300)
    shot("14-drawer-swipe-up")
    tap_text("Frequent", exact=True, scrolls=0)
    shot("15-drawer-frequent")
    tap_text("New", exact=True, scrolls=0)
    shot("16-drawer-new")
    tap_text("All", exact=True, scrolls=0)
    shot("17-drawer-all")
    tap_frac(0.5, 0.09)
    shell("input", "text", "Set")
    time.sleep(1.2)
    shot("18-drawer-search")
    back()
    back()
    home()
    start(".DrawerActivity")
    shot("19-drawer-direct")
    swipe_frac(0.02, 0.5, 0.55, 0.5, 300)
    shot("20-drawer-edge-swipe-close")
    home()

    # Panels.
    start(".HiddenActivity", "--es", "mode", "hidden")
    shot("21-hidden-space")
    swipe_frac(0.5, 0.97, 0.5, 0.45, 300)
    shot("22-hidden-bottom-swipe-close")
    start(".HiddenActivity", "--es", "mode", "extra")
    shot("23-extra-panel")
    back()
    start(".QuickPanelActivity")
    shot("24-quick-panel")
    back()
    start(".DrawLetterActivity")
    shot("25-draw-letter")
    back()
    home()

    # Long-press an app icon on Qin page 2 for its menu.
    swipe_frac(0.85, 0.5, 0.15, 0.5, 300)
    shot("26-qin-page2-again")
    long_press(W * 0.22, H * 0.25)
    shot("27-app-long-press-menu")
    back()
    home()

    # D-pad focus movement.
    key("KEYCODE_DPAD_RIGHT")
    key("KEYCODE_DPAD_DOWN")
    shot("28-dpad-focus")

    # Settings: main list scrolled, then every section.
    start(".SettingsActivity")
    shot("29-settings-main-top")
    swipe_frac(0.5, 0.8, 0.5, 0.3, 300)
    shot("30-settings-main-mid")
    swipe_frac(0.5, 0.8, 0.5, 0.3, 300)
    shot("31-settings-main-bottom")
    sections = ["presets", "home", "dock", "drawer", "gestures",
                "wallpaper", "gestures", "hidden", "profiles",
                "backup", "about"]
    for index, section in enumerate(sections):
        start(".SettingsActivity", "--es", "section", section)
        shot("32-settings-" + section)
        swipe_frac(0.5, 0.8, 0.5, 0.3, 300)
        shot("33-settings-" + section + "-scrolled")

    # Back home, final Qin proof and crash check.
    home()
    shot("34-final-qin-home")
    pid = shell("pidof", PKG).stdout.strip()
    note("launcher pid: " + (pid or "NOT RUNNING"))
    logcat = shell("logcat", "-d", "-t", "400").stdout
    with open(os.path.join(OUT, "logcat.txt"), "w") as fh:
        fh.write(logcat)
    for line in logcat.splitlines():
        if "FATAL EXCEPTION" in line or "AndroidRuntime" in line:
            note("CRASH LINE: " + line)
    note("done")


if __name__ == "__main__":
    main()
