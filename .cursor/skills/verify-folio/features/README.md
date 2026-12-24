# Folio verification map

Start with ./verify doctor at the root. Tests create their own in-memory fixtures, with a 600 × 800 page and the Penna tablet pane dimensions. Design checks require the local Penna CLI and Chrome.

- [Page fit and clipping](fit.md) covers landscape, portrait, crop, zoom, invalid input and gutter boundaries.
- [Linked diagram](clip.md) covers capture, rotation, portrait restoration and raster alignment.
- [Prototype](prototype.md) covers the two Penna boards and diagram handoff.

Update the affected journey when adding a new entry point or changing an observable result. Run the [tablet journey](tablet.md) for Android changes. Physical stylus tests require hardware.
