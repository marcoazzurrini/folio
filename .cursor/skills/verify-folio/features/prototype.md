# Tablet layouts and diagram handoff

## Sub-features

Frame bounds, two orientations and the intermediate positions of a dropped clip.

## How to get to it (user POV)

In either Penna Screens page, find Clip to notes, select Select a figure, press P and tap through the sequence. R resets it.

## Driving it with Penna

Run ./verify design. Inspect both board PNGs and both filmstrips. Confirm the figure crosses leftward in landscape and downward in portrait, arrives intact, and leaves the PDF stationary. Confirm the action bar appears after placement. For trigger changes also drive the Play sequence above.

## Gotchas

A missing viewer dependency or renamed frame is a harness failure. Inspect design.log and update the selector after confirming the change. Filmstrips drive design states directly and do not test physical dragging.
