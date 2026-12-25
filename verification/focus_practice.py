"""Short chapter checks for paced feedback and Study. Start at the library."""

import time, uuid
from epub_fixture import make_epub
from tablet_driver import adb, bounds, button, capture, launch, out, shell, tap
from PIL import ImageChops, ImageStat


def controls(name, x=1400):
    tap(x, 800)
    time.sleep(0.5)
    button(name)
    time.sleep(0.55)


name = "Practice-" + uuid.uuid4().hex[:6] + ".epub"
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
    time.sleep(1.5)
    controls("Study")
    controls("Reading focus", 2200)
    button("Paragraph fade")
    first = capture("first")
    button("Next")
    moved = capture("trail")
    diff = ImageChops.difference(first, moved)
    assert ImageStat.Stat(diff.crop((0, 160, 1500, 1580))).mean[0] < 1
    assert ImageStat.Stat(diff.crop((1610, 245, 2910, 540))).mean[0] > 2
    button("Off")
    controls("Read", 2200)
    time.sleep(0.8)
    tap(188, 434)
    time.sleep(1)
    bounds("Section 2, page 1 of 1")
    controls("Reading focus")
    button("Soft fade")
    button("Start")
    time.sleep(2)
    capture("soft")
    button("Off")
    controls("Reading focus")
    button("Adaptive practice")
    button("Start")
    time.sleep(10)
    capture("feedback")
    button("Understood")
    bounds("168 wpm")
    button("Slower")
    bounds("143 wpm")
    print("PASS")
finally:
    shell("rm", "-f", remote)
