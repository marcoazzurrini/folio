"""Disposable English tablet only. Advance the emulator clock across real minute ticks."""

import time, uuid
from datetime import datetime
from zoneinfo import ZoneInfo
from epub_fixture import make_epub
from fixture import fixture
from tablet_driver import (
    adb,
    bounds,
    button,
    capture,
    color,
    launch,
    out,
    package,
    shell,
    tap,
    swipe,
)

zone = ZoneInfo(shell("getprop", "persist.sys.timezone").strip())
auto = shell("settings", "get", "global", "auto_time").strip()


def clock(hour, minute=0, second=0, day=25):
    target = datetime(2026, 12, day, hour, minute, second, tzinfo=zone)
    shell("cmd", "alarm", "set-time", int(target.timestamp() * 1000))


def add(extension, create):
    name = "Clock-" + uuid.uuid4().hex[:8] + "." + extension
    remote = "/sdcard/Download/" + name
    create(out / name)
    adb("push", str(out / name), remote)
    try:
        shell(
            "am",
            "broadcast",
            "-a",
            "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d",
            "file://" + remote,
        )
        button("＋ Add book")
        button(name, None)
        time.sleep(1.3)
    finally:
        shell("rm", "-f", remote)


def check(label, expected):
    image = capture(label)
    color(image, 1585, 600, expected)
    color(image, 45, 600, expected)
    color(image, 550, 410, (225, 230, 222) if expected == night else (34, 39, 37))


try:
    shell("wm", "user-rotation", "lock", 0)
    shell("settings", "put", "global", "auto_time", 0)
    clock(19)
    launch()
    button("Settings")
    button("Automatic night mode")
    capture("default")
    button("Set Night time")
    time.sleep(0.6)
    tap(1490, 780)  # 10 PM on the landscape clock face
    time.sleep(0.6)
    button("OK")
    capture("custom")
    button("Close")
    add("epub", make_epub)
    tap(1400, 800)
    button("Study")
    time.sleep(1)
    swipe(300, 410, 800, 410)
    paper = (255, 254, 250)
    night = (25, 32, 31)
    clock(21, 59, 54)
    check("before", paper)
    time.sleep(6)
    check("night", night)
    tap(2200, 800)
    button("Reading appearance")
    button("Sepia")
    button("Close")
    time.sleep(0.5)
    check("temporary", (245, 234, 211))
    shell("am", "force-stop", package)
    launch()
    time.sleep(1)
    check("override-restart", (245, 234, 211))
    clock(6, 59, 54, 26)
    time.sleep(7)
    check("morning", paper)
    shell("input", "keyevent", "BACK")
    time.sleep(0.6)
    add("pdf", fixture)
    tap(1400, 800)
    button("Study")
    color(capture("pdf-day"), 100, 900, (253, 252, 248))
    clock(22, 0, 0, 26)
    dark = capture("pdf-night")
    color(dark, 100, 900, (25, 32, 31))
    color(dark, 2200, 900, (216, 155, 164))
    swipe(300, 410, 800, 410)
    color(capture("pdf-ink"), 550, 410, (225, 230, 222))
    clock(7, 0, 0, 27)
    light = capture("pdf-morning")
    color(light, 2200, 900, (25, 102, 89))
    color(light, 550, 410, (34, 39, 37))
    print("PASS")
finally:
    shell("cmd", "alarm", "set-time", int(time.time() * 1000))
    shell("settings", "put", "global", "auto_time", auto)
