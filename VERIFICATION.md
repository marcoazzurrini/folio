# Folio verification

Run from the root with JDK 21 and Python 3 on macOS or Linux. See the [project verification skill](.cursor/skills/verify-folio/SKILL.md) and its [feature map](.cursor/skills/verify-folio/features/README.md). The same skill is linked under .agents/skills.

| Command | Evidence |
|---|---|
| `./verify doctor` | Read-only prerequisite and location check |
| `./verify` | Fresh JVM suite, 2,000 inputs per generated test, default seed 20261224 |
| `./verify stress --seed 42` | 100,000 inputs per generator. Rotate the seed on later exploratory runs. |
| `./verify core --seed 20261224 --cases 305` | Replays through the first historical zoom overflow. |
| `./verify design` | Penna layout checks, board images and clip motion samples. Requires penna on PATH or the sibling checkout, Node and Chrome. |
| `./verify all` | Normal JVM checks and Penna evidence. No emulator or production device is touched. |

Each run writes a fresh ignored directory under .verification. The command exits nonzero on failures. Only successful runs write summary.txt. Keep the printed path for review. In CI use ./verify core from a clean checkout and retain the evidence directory even on failure. No remote CI is configured here.

## What passes today

Use precise examples for known boundary conditions. Exercise a public capture → rotate → return journey using hand-calculated expectations. Compare the projected region with an independent Java2D raster. Check general properties over varied aspect ratios, crops, pans and zoom levels. Fuzz zoom with random floating-point bit patterns and selections with values adjacent to boundaries. These are deterministic generated tests with seed and iteration replay. They do not perform automatic shrinking or coverage-guided fuzzing. A generated case count measures inputs, not coverage.

For changes to these rules, introduce the failing example first. Verify the failure points to the intended behavior. Rerun its seed after the fix and stress with another seed. Keep the reduced regression. To check test sensitivity in a disposable copy, shift the paper origin by one pixel and require the clip journey to fail. Do not edit the live workspace for this experiment.

## Signed Android journey

Use a disposable English API 35 emulator at 2960 × 1848 and density 320, with adb on PATH and a fresh installation. The script imports a generated PDF, changes the emulator rotation, force-stops Folio and leaves the book and its notes in the disposable profile. It refuses physical devices. Do not drive a personal session.

```sh
export ANDROID_SERIAL=emulator-5570  # replace with the disposable serial
adb install --no-incremental Folio.apk
uv run --with pillow verification/tablet.py
```

For a debug installation set FOLIO_PACKAGE=it.marcoazzurrini.folio.debug. The journey checks pixel colors on both sides of the spread, links on both sides of a spread and in Study, scrubbing and returning in both orientations, a page turn, the notebook clip and stroke, a forced restart and portrait layout. Review the images and actions.log under .verification/tablet-* alongside passed.txt. The harness uses UI Automator text for Files and actions, plus gestures at known tablet coordinates. It does not establish physical stylus quality or performance.

## Further verification targets

| Milestone | Test and observable pass condition |
|---|---|
| First APK | Run Android instrumentation on a dedicated API 35 test AVD. Use a generated multipage PDF with page numbers, asymmetric colored fiducials, rotated media and known text. Drive Files with UI Automator and Folio with Compose semantics. Import, verify rendered markers, swipe left and right, rotate, force-stop externally and reopen. Check book identity, page and anchor through the UI. Retain before and after images, app build, device settings, test XML and scoped logs. |
| PDF integration | Resolve an actual content URI, render through the production adapter and compare fixture fiducials with expected pixels. Exercise missing permissions, cancellation, renderer death, unsupported encryption and truncated fixtures. Require explicit recovery with the library intact. |
| Storage and ink | Use real temporary Room databases and private files. Test migrations from each shipped schema. Interrupt saves at asset rename and transaction boundaries. Retry the same operation, reopen and assert one surviving clip, no lost acknowledged strokes and no broken references. Restore a backup into a clean test profile. |
| Linked clips | Exercise both drag and Add to canvas. Rotate, change crop, close, reopen offline, follow the link, then Back. Assert the intended page and region, unchanged canvas position, and correct recovery after source removal. Generate command sequences against a small reference history model. |
| Robustness | Add bounded parser tests for Folio-owned stroke, metadata and backup formats when implemented. Retain minimized failing fixtures. Track timeout, memory growth, invalid accepted states and silent data loss. |
| Physical release | Use the S8 Ultra for simultaneous pen and finger input, palm cancellation, thermal and memory stress. Gather frame traces and high-speed video against the [architecture targets](ARCHITECTURE.md). Compare visual states against the Penna boards in both orientations. |

Record each layer as passed, failed or untested. A release decision needs the applicable device results. The local tabS8U profile is configured for 60 Hz. Keep personal books and existing tablet data out of destructive recovery tests.

## Android screenshot checks

The tablet journey compares nine stable regions of the actual UI with the reviewed Android captures in `verification/reference/`. Use the 320 dpi profile with default font scale, English, gesture navigation and default Folio preferences. The crops omit system status icons and generated fixture titles. They cover library navigation, preferences, reading tools, the rail, study controls and both shelf layouts. These checks detect regressions against the native UI. Review design changes separately against Penna before replacing any reference.

Run `uv run --with pillow verification/visual.py .verification/tablet-<run>` to recheck a capture directory. Differences over 31 grayscale levels on more than 130 pixels in a region fail and write a diff PNG beside the captures. The threshold catches a missing Study icon while allowing small rendering variations.

## EPUB checks

On the disposable API 35 tablet, run `uv run --with pillow verification/epub_tablet.py` after the PDF journey. It imports the generated EPUB through Files. It checks a local diagram, a cross-section link and return, horizontal turns, Study reflow, type and theme changes, text selection, saved highlight, notebook clipping, restart, search, portrait and contents navigation. The script compares the visible reading pane before and after restart and leaves the book in the library.

The JVM suite exercises both navigation formats, ordering, relative paths, active markup removal, diagram offsets, progress and unsupported fixed layout. To check the pagination asset, run `tsc -p app/src/main/typescript` and `git diff --exit-code -- app/src/main/assets/paginate.js`. Device font metrics, WebView version and language can affect page counts and text selection. Use the same emulator profile for screenshot comparisons.
