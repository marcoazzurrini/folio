# Keep a diagram linked

## Sub-features

Capture a source, project into another layout, return and compare pixels.

## How to get to it (user POV)

Select a figure in landscape Study, rotate to portrait, follow the source and return to landscape.

## Driving it with Gradle

Run ./verify core. Read the system-out in the ClipJourneyTest and RasterIntegrationTest XML files. Check the original and restored rectangle match and that the portrait raster includes exactly 69,120 blue pixels with no extra background.

## Gotchas

The fixture uses Java2D. Drag and Add to canvas must eventually produce the same link after process death. See [the tablet journey](tablet.md) for native drag coverage.
