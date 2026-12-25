# Android reader

## Sub-features

Import, two-page spread, horizontal paging, page scrubbing and return, Study, drawing, clip placement, offline reopening and rotation.

## How to get to it (user POV)

Choose Add book in Library. Tap the headings on the first two pages to follow their internal links. Turn the spread, tap the PDF, drag the bottom slider to page 1 and return to page 3 with the curved arrow. Enter Study, scrub to page 1 and follow its heading link to page 3. Check in portrait that the slider stays above the notebook and returns to the original page. Draw a line, choose Clip and drag a selected region across the divider.

## Driving it with adb

Follow the signed Android journey in VERIFICATION.md. With the disposable serial selected, run uv run --with pillow verification/tablet.py. Inspect the screenshots, actions and passed.txt in the printed directory. The clip stays blue after turning to a red page. The line and red page survive restart, and the blue figure remains in the notebook after rotation.

## Gotchas

Requires the English 2960 × 1848 API 35 emulator with a clean Folio install, landscape and default preferences. Keep its temporary profile separate from personal devices. The app persists the imported PDF. The fixture in Downloads is removed automatically.

## EPUB journey

Run `uv run --with pillow verification/epub_tablet.py` from the root with the disposable serial selected and the library open. Compare the default EPUB text with Serif and explicitly selected Libron. Only the Libron sample should match the default. Check the original diagram, reflow, restored passage, saved highlight, notebook clip, night theme, search result and chapter jump in the tablet evidence folder. The PDF journey expects an empty library. Run it first on a fresh install.

## EPUB line starts

Run `uv run --with pillow verification/epub_edges.py` on a fresh install at default density. The driver temporarily sets the disposable emulator to 375 dpi to force a fractional column width in Study. It compares the first letters on pages 1, 103 and 104 of the same chapter after scrubbing and swiping, then resets the density. A shift greater than one physical pixel fails the check. Inspect first.png, deep.png and after.png for missing letters.

## Automatic night mode

Run `uv run --with pillow verification/night_schedule.py` on a fresh disposable emulator with the stock 12-hour clock. It changes the emulator clock and restores host time and the automatic time setting on exit. Inspect the edited 10 PM schedule, first EPUB evening switch, temporary Sepia override across restart, morning Paper, and both PDF colors. Check that the Study canvas follows each transition and the same stroke changes contrast in both directions. The JVM suite covers daytime intervals, skipped and repeated local hours and override expiry.

## Reading comfort and focus

On fresh disposable installs run `uv run --with pillow verification/focus.py` and `uv run --with pillow verification/focus_practice.py`. Check reflow and restart, moving between paragraphs, Show all, pause and reveal, grip movement and rotation. Inspect the Study passage and unchanged notebook, then the short section with timed fading and feedback. Confirm Understood raises 160 to 168 wpm and Slower reduces it to 143. On a PDF, check the Reading focus rail icon and drag the window across both pages. No prose modes should appear for PDFs.
