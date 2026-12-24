# Fit the page

## Sub-features

Fit, zoom, pan, ignore adjacent panes and reject unusable dimensions.

## How to get to it (user POV)

In Study, read on the right, zoom and pan to a page edge. Rotate to portrait and try selecting the gutter.

## Driving it with Gradle

Run ./verify core and ./verify stress --seed 42. Inspect PageViewportTest, ViewportPropertiesTest and ViewportFuzzTest. Landscape fills the 693 × 924 pane. Portrait leaves 126.75 units at each side. A selection wholly outside the paper yields no clip.

## Gotchas

These tests use pixel coordinates and the public geometry API. Android gesture routing, insets and intrinsic PDF rotation remain separate checks.
