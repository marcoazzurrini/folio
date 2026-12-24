# Android reader

## Sub-features

Import, two-page spread, horizontal paging, Study, drawing, clip placement, offline reopening and rotation.

## How to get to it (user POV)

Choose Add PDF in Library. Turn the spread, tap the PDF, then Study. Draw a line, choose Clip and drag a selected region across the divider.

## Driving it with adb

Follow the signed Android journey in VERIFICATION.md. With the disposable serial selected, run uv run --with pillow verification/tablet.py. Inspect the screenshots, actions and passed.txt in the printed directory. The clip stays blue after turning to a red page. The line and red page survive restart, and the blue figure remains in the notebook after rotation.

## Gotchas

Requires the English 2960 × 1848 API 35 emulator with a clean Folio install, landscape and default preferences. Keep its temporary profile separate from personal devices. The app persists the imported PDF. The fixture in Downloads is removed automatically.
