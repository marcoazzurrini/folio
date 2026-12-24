"""Run only on a disposable, English, 2960x1848 API 35 emulator with a fresh APK."""
from pathlib import Path
import os, re, subprocess, tempfile, time
from xml.etree import ElementTree
from PIL import Image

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
