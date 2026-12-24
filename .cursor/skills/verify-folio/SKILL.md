---
name: verify-folio
description: Verify Folio's Kotlin PDF viewport, linked clips, and Penna tablet designs after changes. Capture replayable evidence and identify missing Android coverage.
---

# Verify Folio

## Launch

Work from the directory containing gradlew and verify. For Android, run ./gradlew :app:assembleDebug and use a disposable emulator as described in VERIFICATION.md. For JVM checks use the library directly. Use Python 3 on macOS or Linux and JDK 21. The helper finds Homebrew JDK 21 on Apple Silicon when JAVA_HOME is unset. The Gradle wrapper downloads dependencies on a cold machine. Run ./verify core to compile and exercise the real public API. A successful exit with a new summary and nonempty JUnit XML means ready.

## Doctor

Run ./verify doctor. Check the printed project root, JDK and Penna CLI. Penna is optional for JVM work. Avoid concurrent Gradle tests or Penna edits in this checkout. The helper locks concurrent helper runs. Use independent checkouts for parallel verification.

## Drive

Read [the map](features/README.md) first. Exercise every affected entry. Run ./verify all for a combined check. Run ./verify stress --seed 42 for geometry changes. Reproduce failures using the seed and count in the failed suite XML. Reduce the input to a named example before changing production behavior. For new behavior, run the failing case first and confirm that it fails for the intended reason.

## Evidence

Use the exact .verification directory printed by the run. Review command logs, test actions and results in XML, plus the four PNGs for design work. Record seed, case count, preconditions, observed outcomes, skipped layers and paths in the handoff. Compare original and restored figure coordinates and inspect motion samples. Only claim the surfaces actually exercised. A synthetic raster cannot prove a PDF renderer, and a forced Penna state cannot prove user input. For Android work use the release gates in VERIFICATION.md and verify actual saved data by reopening through the UI.

## Cleanup

The short-lived driver exits, releases its lock and keeps evidence outside Gradle build directories. Run ./gradlew :reading:clean if scratch outputs need removal. Leave the user's Penna viewer and devices alone. Never delete evidence during teardown.

## Helpers

./verify doctor checks prerequisites. ./verify core runs the normal suites. ./verify stress --seed 42 runs longer generated checks. ./verify design captures layout and motion using Penna. ./verify all combines core and design. The Penna snippet is input to the CLI, not a standalone program.
