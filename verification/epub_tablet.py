"""Reflow and reading-location journey. Start with a fresh install or the Library visible."""
import time, uuid
from PIL import ImageChops, ImageStat
from epub_fixture import make_epub
from tablet_driver import adb, bounds, button, capture, color, launch, out, package, shell, swipe, tap

def controls(name,x=1500,y=800):
    tap(x,y)
    time.sleep(.45)
    button(name)
    time.sleep(.5)

name="River-"+uuid.uuid4().hex[:6]+".epub"
make_epub(out/name)
remote="/sdcard/Download/"+name
try:
    shell("wm","user-rotation","lock",0)
    launch()
    adb("push",str(out/name),remote)
    shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+remote)
    button("＋ Add book")
    button(name,None)
    time.sleep(1.5)
    first=capture("01-epub")
    controls("Reading appearance")
    bounds("Libron")
    text_area = (80,140,1360,420)
    default = capture("01-default").crop(text_area)
    button("Serif")
    serif = capture("01-serif").crop(text_area)
    assert ImageStat.Stat(ImageChops.difference(default,serif)).mean[0] > 4, "Libron fell back to Serif"
    button("Libron")
    restored = capture("01-libron").crop(text_area)
    assert ImageStat.Stat(ImageChops.difference(default,restored)).mean[0] < 1, "Unexpected default font"
    button("Close")
    time.sleep(.5)
    color(first,320,594,(21,109,96))
    tap(188,434)
    capture("02-link")
    bounds("Section 2, page 1 of 1")
    controls("Return to passage")
    color(capture("03-return"),320,594,(21,109,96))
    swipe(2230,903,605,903)
    second=capture("04-turn")
    bounds("Section 1, page 2 of 6")
    controls("Save bookmark")
    controls("Study")
    capture("05-reflow")
    controls("Reading appearance",2240)
    button("Night")
    button("Increase Font size")
    capture("06-appearance")
    button("Close")
    night=capture("07-night")
    color(night,1590,580,(25,32,31))
    color(night,100,1000,(253,252,248))
    shell("input","swipe",2060,640,2060,640,740)
    time.sleep(.5)
    tap(1760,552)  # Android floating selection toolbar, distinct from the pen highlighter
    night=capture("07b-highlight")

    assert sum(count for count,rgb in night.getcolors(1000000) if rgb==(255,232,159))>100
    swipe(260,380,810,520)
    button("Clip")
    swipe(1700,290,2710,760)
    clip=capture("08-passage")
    color(clip,774,920,(25,32,31))
    shell("am","force-stop",package)
    launch()
    time.sleep(1.5)
    resumed=capture("09-reopen")
    rect=(1640,180,2840,1580)
    diff=ImageChops.difference(night.crop(rect),resumed.crop(rect))
    assert max(ImageStat.Stat(diff).mean)<1, "Changed passage on restart"
    controls("Search book",2200)
    shell("input","text","Station%s44")
    shell("input","keyevent","ENTER")
    time.sleep(1.3)
    tap(660,970)
    result=capture("09-search")
    assert sum(count for count,rgb in result.getcolors(1000000) if rgb==(250,218,120))>100
    shell("wm","user-rotation","lock",1)
    time.sleep(1.3)
    portrait=capture("10-portrait")
    assert portrait.size==(1848,2960)
    color(portrait,32,622,(25,32,31))
    controls("Contents",900,450)
    button("At the delta")
    capture("11-contents")
    bounds("Section 2, page 1 of 1")
    shell("input","keyevent","BACK")
    capture("12-library")
    (out/"passed.txt").write_text("EPUB import, reflow, link, bookmark, typography, clip, restart, rotation and contents passed.\n")
    print("PASS")
finally:
    shell("wm","user-rotation","lock",0)
    shell("rm","-f",remote)
