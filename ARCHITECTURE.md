# Folio implementation architecture

**0.1.0 implementation** — The installable preview uses :app (native Kotlin Views, Canvas, platform PdfRenderer, AtomicFile and private preferences) and :reading (pure Kotlin). MainActivity coordinates the library and split workspace. Reader owns paging, raster caching and zoom. Notebook owns world coordinates, undo, local persistence and export. Books handles import, metadata and the sample. This keeps the initial APK small and gives direct input control. The proposal below describes the longer-term architecture. Compose, AndroidX Ink, Room and isolated rendering have not been adopted in this release.

**Recommendation** — Build an offline-first Android application in Kotlin. Use Compose for the library and controls, AndroidX Ink for pen input, and a replaceable Android PDF adapter. Ship one APK with one local source of truth. Start with a working reading and writing session before building out the library.

This is a proposal except for the tested [viewport geometry](reading/src/main/kotlin/folio/reading/PageViewport.kt). The [Penna design guide](DESIGN.md) describes the intended experience. No tablet performance measurements have been taken.

## Why this architecture

The hardest interaction is a left-handed reader writing on the left while paging a technical PDF on the right. Either pane can move independently. After a figure crosses the divider, it must still point to exactly the right passage months later. These needs determine the boundaries.

| Lens | Decision for Folio | Cost we accept |
|---|---|---|
| [Fundamentals of Software Architecture, identifying characteristics](https://www.oreilly.com/library/view/fundamentals-of-software/9781098175504/ch05.html) | Rank recoverability, ink responsiveness, reading fidelity and offline operation ahead of portability. Make each measurable. | A narrower initial platform and a real-device test requirement. |
| [Software Architecture: The Hard Parts, data ownership](https://www.oreilly.com/library/view/software-architecture-the/9781492086888/ch09.html) | A single deployable app. Keep clip placement, source link and notebook history in one local transaction. Isolate PDF parsing for a separate reason, failure containment. | Local database migrations and a process boundary for untrusted files. |
| [A Philosophy of Software Design, Ousterhout](https://web.stanford.edu/~ouster/cgi-bin/aposd2ndEdExtract.pdf) | Hide difficult decisions behind small operations such as capture, project and placeClip. Keep page math out of Compose and file lifetimes out of the notebook. | More care in designing the few interfaces that carry lasting data. |

### Stack choice

Native Kotlin gives one place to investigate pointer cancellation, lifecycle, frame timing and memory. Compose owns adaptive layout, typography, panels and accessibility. An Android View hosted in Compose can own live pen input if that path behaves better on the S8 Ultra. The [Ink API](https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/about-ink-api) provides authoring and rendering. Start with the [stable Ink line](https://developer.android.com/jetpack/androidx/releases/ink). Measure before adding Samsung-specific code.

Flutter or React Native could share more UI with a second platform. Both would still need proof of the PDF, pen and gesture paths on this device. A browser app would make distribution easy but introduces browser-dependent input, file lifetime and storage behavior. With one Android target, those costs buy little. If a second client becomes a requirement, evaluate Kotlin Multiplatform for geometry, session rules and file formats first.

Use coroutines and StateFlow for durable screen state, Room over SQLite for records, DataStore for global preferences, app-private files for documents and clip assets, and WorkManager for deferred backups. No server, login, analytics, AI service or network permission in the initial build. Prefer constructor injection from the app entry point. Add infrastructure only where a second consumer or costly dependency justifies it.

## Code boundaries

Start with two Gradle modules. Both modules exist in the preview. Organize the app by ownership, with Kotlin internal visibility and dependency checks before splitting more build modules.

| Owner | Small public operation | Information it hides |
|---|---|---|
| `:reading` · pure Kotlin | `PageViewport.capture`, `project`, later `turn` and `restore` | Page geometry, spread order, crop, anchors and history. No Android types. |
| `:app/library` | `importPdf(uri)`, `openBook(id)` | Picker grants, seekable local copies, duplicates, metadata, collections and missing files. |
| `:app/pdf` | `open(revision)`, `requestVisible(view)`, `renderRegion(link)` | Document handles, renderer capabilities, priority queue, tiles and cache eviction. |
| `:app/notebook` | `finishStroke`, `placeClip`, `undo` | Canvas world coordinates, spatial lookup, ink encoding, clip ownership and command history. |
| `:app/workspace` | `openSession`, `followSource`, `dropSelection` | Gesture ownership, split policy, cross-pane operations and resume checkpoints. |
| `:app/storage` | Database transactions, asset staging, snapshot and restore | Schema, migrations, filesystem reconciliation and versioned backups. Business rules stay with the owner. |

The workspace coordinates PDF and notebook operations. Neither engine imports the other. The library never owns strokes. Compose receives immutable summaries and sends intents. Rendered bitmaps, pointer samples and mutable strokes stay with their surfaces. A page-cache update must never invalidate the entire notebook. A single activity hosts Library and Workspace. Read and Study share the same session, so closing the notebook never reopens the document.

## Three critical paths

### Open, turn and zoom

1. Pick a PDF using Android Files. Stream into a temporary local file with size and free-space checks. Validate it before publishing the book. Default to copying for reliable offline access. Show the storage cost and offer a retry on failure. Keep the original unchanged.
2. Start with [PdfRenderer](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer). It needs seekable input and serializes access. Use one worker queue per open document with a bounded global budget. For external PDFs follow Android's isolation guidance. Pass a read-only descriptor to an isolated renderer service and use bounded shared buffers for tiles. Keep storage and the notebook in the app process. Reopen from the last checkpoint after renderer death.
3. Serve the visible page first, then its neighbor in the swipe direction, then thumbnails and crop analysis. Cancel queued obsolete work. Tag results with the revision and request generation so a late render cannot replace a newer view. Zoom a cached preview immediately and replace it with sharp visible tiles. Release pages and descriptors deterministically.
4. A 2960 × 1848 four-byte surface costs about 20.9 MiB. At 4× linear zoom a full bitmap would cost about 334 MiB. Begin with 512 px tiles and a byte-limited cache capped at the smaller of 64 MiB or one eighth of the app heap, then tune from traces. Limit in-flight buffers separately. Drop prefetch under memory pressure.
5. Horizontal turns are the default. Left advances, right retreats. In a spread advance by the displayed pages. Pinching centers the selected page. At zoom, drag pans until fit is restored. Persist a page-relative anchor and zoom relative to fit. Recompute the pane from window bounds and insets on rotation.

**Engine decision gate.** Test actual technical books, scans, mixed page sizes, embedded fonts, rotated diagrams, encrypted files and malformed input. Verify [page APIs](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page) against the tablet OS. Do not promise outlines, reliable code extraction, figure detection or selective night rendering from a bitmap alone. Use manual region selection, region zoom, original colors and page navigation as fallbacks. If fidelity or structure is insufficient, compare a dedicated PDF SDK behind the same adapter before committing to a second parser. Check engine licensing and maintenance at that point.

### Write while reading

Route each pointer from its initial contact. Pen strokes belong to the notebook. Finger navigation belongs to the pane where it began. Allow simultaneous pen and PDF input. A deliberate selection drag alone can cross the divider. Handle cancellation and palm events before committing. Keep transient samples and predictions out of the database. Use local world coordinates and query visible notebook objects by bounds. Avoid a bitmap sized to the infinite canvas.

On pen-up, enqueue a versioned stroke in a single notebook writer. Mark it saved only after commit. Retain unsaved work on errors, show Retry and Export, and prioritize writes over backups. Undo operates on completed commands. Coalesce reading checkpoints separately. Never depend on an activity shutdown callback for saving ink.

### Clip a diagram and revisit it

A link contains a stable document revision, a zero-based page index and a normalized top-left region on the full displayed PDF page. The PDF adapter accounts for intrinsic rotation once. User crops, device rotation and zoom are presentation choices. The notebook placement is a separate world-space rectangle. Use Double for transforms and round only when rasterizing.

1. Capture the selected screen rectangle with `PageViewport.capture`. Discard empty selections and exclude the other pane. Render the original region independent of the current theme.
2. Stage a self-contained snapshot and atomically rename it inside private storage. In one Room transaction write the asset reference, source region, placement and undo entry under a unique operation ID. A retry uses the same ID. Reconcile unreferenced files after crashes. A database rollback cannot undo a file rename.
3. When following the link, push the current reading anchor, restore the referenced revision, reveal any cropped-out content and project the region. Back restores the prior anchor. If the PDF is missing, show the snapshot and offer Relink. A different file revision needs confirmation before remapping.

## Persistence and recovery

Keep book identity distinct from immutable document versions. A book owns collection memberships, bookmarks, a notebook and session state. The notebook owns strokes and clips. A clip holds its own asset plus a source reference. Removing a collection membership never deletes a file. Removing the source must preserve notebook assets unless explicitly deleted. Treat thumbnails, PDF tiles and inferred bounds as disposable.

Store global defaults separately from per-book overrides. Backups use a versioned manifest, consistent database snapshot, referenced assets and optional original PDFs. Exclude caches. Choose a destination explicitly. Verify a staged restore and preserve the previous workspace until the replacement opens successfully. Test low storage, interrupted exports and a missing provider. A folder on the same tablet does not protect against device loss.

## Delivery and evidence

These are proposed acceptance targets. Use a release-like build on the physical tablet. Record display mode, thermal conditions, PDF corpus and percentile distributions.

| Order | Working result | Gate before expanding |
|---|---|---|
| 0 · Geometry | Capture and restore a region across panes | JVM tests for rotation, crop, zoom, pan, gutters and invalid input. |
| 1 · Reader | Import one PDF, render sharp text, swipe, pinch, rotate and resume offline | On 30 warm turns per book, p95 first usable page within 100 ms. Restore the same passage within 2 display pixels where bounds permit. No unbounded growth after 200 turns. |
| 2 · Study | Write left, read right, stack in portrait, undo and reopen | No lost acknowledged strokes across forced restarts. Compare simultaneous paging with ink-only traces. Target p95 pen-to-visible-ink under 25 ms with high-speed video. |
| 3 · Clip | Select, drag, place, annotate and follow source | Reopen after crop and rotation, interrupt each save step, retry without duplication, verify missing-source recovery. |
| 4 · Finish | Library, navigation history, automatic margins, smart zoom, themes, focus, backup and accessibility | Restore an exported notebook on a clean install. Check reduced motion, TalkBack, mixed scans, offline operation and visual parity against Penna. |

The local tabS8U emulator profile uses API 35, 2960 × 1848, density 320 and 60 Hz. It can exercise the design dimensions and lifecycle. Confirm the tablet's actual Android version before fixing the minimum SDK. Measure S Pen latency, palm rejection, sustained memory pressure and haptics on hardware. Defer sync and intelligence.

## EPUB in 0.4

The reading module opens EPUB archives as read-only ZIPs. It resolves the container, manifest, spine, EPUB 3 navigation and EPUB 2 NCX. No entry is extracted to a filesystem path. The app streams local resources from the archive and renders sanitized chapter HTML with an app stylesheet. The WebView has no file or content access, native bridge or network access. Only the bundled TypeScript pagination helper runs through native evaluation. Links resolve to spine positions and optional fragments.

A location consists of the spine index and a UTF-16 offset in the sanitized text. Each image occupies one position. The parser and the WebView walker must agree on this representation for bookmarks, search results and highlights. Section sizes estimate the percentage along the scrubber. A reflow recalculates page boundaries and projects the saved offset onto a new page. Book files, progress, annotations and notebook data stay in the same private per-book directory and preference namespace used by the library.
