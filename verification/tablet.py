"""Run only on a disposable, English, 2960x1848 API 35 emulator with a fresh APK."""
from pathlib import Path
import os, re, subprocess, tempfile, time, uuid
from xml.etree import ElementTree
from PIL import Image
from fixture import fixture
from visual import verify_visual

serial = os.environ["ANDROID_SERIAL"]
if not serial.startswith("emulator-"):
    raise SystemExit("Use a disposable emulator")
package = os.environ.get("FOLIO_PACKAGE","it.marcoazzurrini.folio")
if package not in ("it.marcoazzurrini.folio","it.marcoazzurrini.folio.debug"):
    raise SystemExit("Unexpected package")
base = Path(".verification")
base.mkdir(exist_ok=True)
out = Path(tempfile.mkdtemp(prefix="tablet-", dir=base))
print("Evidence",out,flush=True)
def adb(*args):
    with (out/"actions.log").open("a") as log:
        print(*args,file=log)
    return subprocess.check_output(["adb","-s",serial,*args],timeout=30)
def shell(*args):
    return adb("shell",*map(str,args)).decode()
def tap(x,y):
    shell("input","tap",x,y)
def swipe(x,y,x1,y1):
    shell("input","swipe",x,y,x1,y1,350)
def launch():
    shell("am","start","-W","-n",package+"/folio.app.MainActivity")
def bounds(text, app=package):
    for _ in range(3):
        data=adb("exec-out","uiautomator","dump","/dev/tty")
        if b"</hierarchy>" not in data:
            continue
        tree=ElementTree.fromstring(data[:data.index(b"</hierarchy>")+12])
        for node in tree.iter("node"):
            if text in (node.get("text"),node.get("content-desc")) and (app is None or node.get("package")==app):
                x,y,r,b=map(int,re.findall(r"\d+",node.get("bounds")))
                return x,y,r,b
    raise AssertionError("Missing "+text)
def button(text, app=package):
    x,y,r,b=bounds(text,app)
    tap((x+r)//2,(y+b)//2)
def scrub(name, left, right, bottom):
    x,y,r,b=bounds("Browse pages")
    assert left <= x < r <= right and b <= bottom and r-x > 300
    swipe(r-4,(y+b)//2,x+4,(y+b)//2)
    return capture(name)
def capture(name):
    time.sleep(.8)
    path=out/(name+".png")
    path.write_bytes(adb("exec-out","screencap","-p"))
    return Image.open(path).convert("RGB")
def color(im,x,y,rgb):
    actual=im.getpixel((x,y))
    if max(abs(a-b) for a,b in zip(actual,rgb))>10:
        raise AssertionError((x,y,actual,rgb))

if "2960x1848" not in shell("wm","size") or shell("getprop","ro.build.version.sdk").strip()!="35":
    raise SystemExit("Requires the API 35 tablet profile")
name="Folio-"+uuid.uuid4().hex[:8]+".pdf"
remote="/sdcard/Download/"+name
fixture(out/name)
blue=(51,76,191)
try:
    shell("wm","user-rotation","lock",0)
    launch()
    capture("00-library")
    button("Settings")
    capture("00-settings")
    button("Close")
    time.sleep(.45)
    adb("push",str(out/name),remote)
    shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+remote)
    button("＋ Add PDF")
    button(name,None)
    first=capture("01-spread")
    color(first,800,900,(25,102,89))
    color(first,2150,900,(242,140,51))
    tap(600,244)
    color(capture("01-link"),800,900,blue)
    swipe(800,800,2400,800)
    color(capture("01-link-return"),800,900,(25,102,89))
    tap(1890,244)
    color(capture("01-right-link"),1480,900,(153,51,76))
    tap(1400,800)
    time.sleep(.6)
    button("Return to page 1")
    tap(1400,800)
    time.sleep(.6)
    swipe(2400,800,800,800)
    color(capture("02-turn"),800,900,blue)
    tap(1400,800)
    time.sleep(.6)
    capture("02-rail")
    color(scrub("02-scrub",0,2960,1848),800,900,(25,102,89))
    button("Return to page 3")
    color(capture("02-return"),800,900,blue)
    button("Tools")
    capture("02-tools")
    button("Close")
    time.sleep(.45)
    tap(1400,800)
    time.sleep(.6)
    button("Study")
    color(capture("03-study"),2200,900,blue)
    tap(2200,800)
    time.sleep(.6)
    color(scrub("03-scrub",1560,2960,1848),2200,900,(25,102,89))
    tap(1980,244)
    color(capture("03-study-link"),2200,900,blue)
    swipe(280,250,800,440)
    button("Clip")
    swipe(1900,700,2650,1120)
    swipe(2200,910,700,905)
    clip=capture("04-clip")
    color(clip,700,905,blue)
    swipe(2550,800,1820,800)
    color(capture("04b-before-stop"),2200,900,(153,51,76))
    shell("am","force-stop",package)
    launch()
    reopened=capture("05-resume")
    color(reopened,700,905,blue)
    color(reopened,2200,900,(153,51,76))
    color(reopened,540,345,(34,39,37))
    shell("wm","user-rotation","lock",1)
    time.sleep(1)
    portrait=capture("06-portrait")
    assert portrait.size==(1848,2960)
    color(portrait,920,900,(153,51,76))
    color(portrait,700,905+int(portrait.height*.60),blue)
    tap(920,800)
    time.sleep(.6)
    color(scrub("06-scrub",0,1848,1776),920,900,(25,102,89))
    button("Return to page 4")
    color(capture("06-return"),920,900,(153,51,76))
    shell("input","keyevent","BACK")
    time.sleep(.4)
    shell("input","keyevent","BACK")
    capture("07-library-portrait")
    shell("wm","user-rotation","lock",0)
    time.sleep(1)
    capture("08-library-landscape")
    button("List")
    capture("09-list")
    button("Grid")
    verify_visual(out)
    (out/"passed.txt").write_text("Import, spread, turn, scrub and return, study, stroke, linked clip, restart and portrait passed.\n")
    print("PASS")
finally:
    shell("wm","user-rotation","lock",0)
    shell("rm","-f",remote)
