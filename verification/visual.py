"""Stable control regions on the 320 dpi API 35 tablet. Exclude bars and random PDF names."""
from pathlib import Path
from PIL import Image, ImageChops

BASE = Path(__file__).parent / "reference"
REGIONS = {
    "00-library": (28, 72, 540, 658),
    "00-settings": (1910, 440, 2920, 1380),
    "02-rail": (2792, 470, 2950, 1360),
    "02-tools": (1910, 365, 2920, 1460),
    "03-study": (330, 1600, 1240, 1770),
    "06-portrait": (0, 1780, 1848, 1950),
    "07-library-portrait": (50, 70, 1790, 395),
    "08-library-landscape": (1770, 840, 2870, 1040),
    "09-list": (1770, 840, 2870, 1040),
}


def controls(directory, name):
    with Image.open(directory / (name + ".png")) as screen:
        return screen.crop(REGIONS[name]).convert("RGB")


def verify_visual(directory):
    failures = []
    for name in REGIONS:
        actual = controls(directory, name)
        with Image.open(BASE / (name + ".png")) as expected:
            diff = ImageChops.difference(actual, expected.convert("RGB"))
        # Ignore minor antialiasing noise. A missing 20 dp icon must still fail.
        changed = sum(diff.convert("L").histogram()[32:])
        if changed > 130:
            diff.save(directory / (name + "-diff.png"))
            failures.append(f"{name} ({changed} pixels)")
    if failures:
        raise AssertionError("Review visual differences in " + ", ".join(failures))


if __name__ == "__main__":
    import sys
    verify_visual(Path(sys.argv[1]))
