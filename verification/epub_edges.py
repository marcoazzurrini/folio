"""Measure repeated line starts deep in a long chapter on the tablet profile."""

import time, uuid
from zipfile import ZipFile, ZIP_DEFLATED
from PIL import ImageChops
from epub_fixture import make_epub
from tablet_driver import adb, bounds, button, capture, launch, out, shell, swipe, tap

name = "Edges-" + uuid.uuid4().hex[:8] + ".epub"
remote = "/sdcard/Download/" + name
make_epub(out / "base.epub")
with ZipFile(out / "base.epub") as src, ZipFile(out / name, "w") as dst:
    for key in src.namelist():
        data = src.read(key)
        if key.endswith("start.xhtml"):
            rows = "".join(
                f"<p>Horizon and light at the river bank. Line {i}</p>"
                for i in range(1600)
            )
            data = f'<html xmlns="http://www.w3.org/1999/xhtml"><body>{rows}</body></html>'.encode()
        dst.writestr(key, data, compress_type=ZIP_DEFLATED if key != "mimetype" else 0)


def edge(label, left):
    im = capture(label).convert("L")
    area = im.crop((left + 10, 132, left + 330, 1540))
    ink = area.point(lambda v: 255 if v < 130 else 0)
    box = ink.getbbox()
    assert box, label
    x, y = box[:2]
    print(label, x, y, flush=True)
    return x, area.crop((x, y, x + 114, y + 40))


def jump(x):
    tap(x, 800)
    time.sleep(0.5)
    l, t, r, b = bounds("Browse book")
    swipe(l + 42, b - 18, int(l + (r - l) * 0.81), b - 18)


try:
    shell("wm", "user-rotation", "lock", 0)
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
    time.sleep(1.2)
    tap(1400, 800)
    time.sleep(0.5)
    button("Study")
    time.sleep(0.8)
    # Force a fractional CSS viewport on the stock 320 dpi emulator.
    shell("wm", "density", 375)
    time.sleep(2)
    first = edge("first", 1570)
    bounds("Section 1, page 1 of 124")
    jump(2400)
    deep = edge("deep", 1570)
    bounds("Section 1, page 103 of 124")
    swipe(2670, 800, 1890, 800)
    after = edge("after", 1570)
    bounds("Section 1, page 104 of 124")
    assert 78 <= first[0] <= 82, "Unexpected initial margin"
    for pos, glyph in [deep, after]:
        assert abs(pos - first[0]) <= 1, (first[0], pos)
        diff = ImageChops.difference(first[1], glyph)
        assert sum(diff.histogram()[75:]) < 80, "Left glyph changed"
    print("PASS")
finally:
    shell("wm", "density", "reset")
    shell("rm", "-f", remote)
