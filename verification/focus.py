"""Reading comfort and focus on a clean disposable tablet."""

import time, uuid
from PIL import ImageChops, ImageStat
from epub_fixture import make_epub
from tablet_driver import (
    adb,
    bounds,
    button,
    capture,
    launch,
    out,
    package,
    shell,
    swipe,
    tap,
)


def open_panel(name):
    tap(1400, 800)
    time.sleep(0.5)
    button(name)
    time.sleep(0.5)


def change(a, b, rect):
    return ImageStat.Stat(ImageChops.difference(a.crop(rect), b.crop(rect))).mean[0]


name = "Focus-" + uuid.uuid4().hex[:6] + ".epub"
make_epub(out / name)
remote = "/sdcard/Download/" + name
try:
    launch()
    adb("push", str(out / name), remote)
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
    time.sleep(1)
    first = capture("original")
    open_panel("Reading appearance")
    button("Increase Word spacing")
    spaced = capture("spaced")
    button("Decrease Line length")
    short = capture("short")
    assert change(spaced, short, (60, 140, 1300, 520)) > 4
    button("Close")
    adjusted = capture("adjusted")
    assert change(first, adjusted, (60, 140, 1300, 520)) > 4
    shell("am", "force-stop", package)
    launch()
    time.sleep(1)
    assert change(adjusted, capture("restored"), (60, 140, 1300, 520)) < 1
    open_panel("Reading focus")
    capture("modes")
    button("Paragraph focus")
    focus = capture("paragraph")
    right = (1540, 135, 2800, 1240)
    assert change(adjusted, focus, right) > 5
    tap(1900, 636)
    assert change(focus, capture("moved"), right) > 1
    button("Show all")
    assert change(adjusted, capture("whole"), right) < 1
    button("Off")
    open_panel("Reading focus")
    button("Disappear")
    button("Start")
    time.sleep(2)
    button("Pause")
    paused = capture("paused")
    left = (140, 260, 1310, 480)
    assert change(paused, adjusted, left) > 3
    assert change(paused, capture("still"), left) < 1
    button("Reveal")
    assert change(adjusted, capture("revealed"), left) < 1
    button("Off")
    open_panel("Reading focus")
    button("Reading ruler")
    a = capture("ruler")
    swipe(2945, 663, 2945, 950)
    b = capture("drag")
    assert change(a, b, (100, 650, 2700, 680)) > 4
    open_panel("Reading focus")
    button("Focus window")
    window = capture("window")
    assert change(adjusted, window, right) > 5
    shell("wm", "user-rotation", "lock", 1)
    time.sleep(1)
    assert capture("portrait").size == (1848, 2960)
    print("PASS")
finally:
    shell("wm", "user-rotation", "lock", 0)
    shell("rm", "-f", remote)
