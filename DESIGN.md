# Folio

Folio is a working name for a left-handed PDF reader. Open **04 Screens · Landscape** or **05 Screens · Portrait** in Penna. Both pages use six rows of four tablet frames. Use Shift+1 for the overview or select a frame and press Shift+2. The guides above the examples sit outside the app.

## Trying the design

Press P to enter Play. Press R to reset. Penna models these flows with taps. Swipes, long presses, pinch gestures and S Pen input are illustrated.

|Start in|Try|
|---|---|
|Library|Tap the gear, then Gestures or Storage & backup. The settings illustrate saved choices.|
|Study or Read|Tap the PDF to show the right rail. Tap the sliders for reading tools, then choose history, appearance or focus. In focus, tap the PDF to expose Exit focus.|
|Landscape Study or Portrait Read|Tap the list icon on the rail, then Partitioning by Key Range (202). Tap Back to page 203. The three frames to the right show this path.|
|Horizontal paging|Tap to trace the swipe. Horizontal is the default in both orientations. Left advances, right goes back. Vertical scrolling is optional.|
|Detect margins|Tap to compare the original sheet with its fitted crop. The 25% enlargement is specific to the example.|
|Smart zoom or Code detail|Tap to toggle the enlarged region. The intended tablet gesture is a double tap.|
|Page appearance or Focus mode|Tap to preview adaptive dark or the exit affordance respectively.|
|Select a figure|Tap through selection, drag, placement and handwriting. On the tablet the intended action is to drag left in landscape or down in portrait. Add to canvas is the one-tap alternative.|

The **Patterns** page specifies page fit, history, gesture conflicts, notebook continuity and recovery. The **Components** page contains the shared reader controls, PDF samples and preference sheets. In landscape Study, fit the PDF to the available height and give the remaining width to the notebook. The sample 3:4 page occupies 693 × 924 units. Respect the divider limits for wider documents.

[Samsung’s Tab S8 Ultra specifications](https://www.samsung.com/uk/support/mobile-devices/galaxy-tab-s8-vs-s8-vs-s8-ultra-comparison/) give a 14.6-inch display at 2960 × 1848 pixels. The two design sizes assume two physical pixels per design unit. Android density, display zoom, cutouts and system bars change the usable area. Size the panes from the measured window and apply system insets before fitting the document.

## Motion and feedback

On **03 Patterns → Motion & feedback**, press P and select different tools and colors. The tool highlight travels to the new selection while the color ring stays independent. The same palette appears in Study.

Keep the PDF stationary when controls change. Use the shared Penna timing variables and CSS transitions so repeated input can reverse an unfinished transition. Press feedback takes 120 ms at 97% scale. The rail enters in 160 ms and exits in 120 ms. Panels travel 20 dp from the right in 240 ms and leave in 160 ms. Centered detail scales from 97%. Respect reduced motion by skipping travel and scaling.

In **Select a figure**, the two 280 ms movements illustrate pickup and placement. On a device, keep the clip under the pen during the drag. Check the release against the pen position, especially when crossing the divider in portrait.

## Reference studies

Each study is a standalone HTML canvas. Open its index locally. The studies sample the apps shown in the supplied links. Large surface colors were sampled from screenshots. Type, spacing, accent colors and area shares are estimates. Illustrations, cover designs and sample passages are original stand-ins.

|Reference|Study|Decision|
|---|---|---|
|[Flyleaf](https://flyleafapp.com/)|[Opener](taste/flyleaf/index.html)|Preserve generous reading margins. Group tools at the edge so the center belongs to the page.|
|[Apple Books](https://www.apple.com/apple-books/)|[Reading goal](taste/apple-books/index.html)|Make resuming the current book the clearest action. Show the page count alongside progress.|
|[Panels](https://www.panels.app/)|[Shelf](taste/panels/index.html)|Give each document a recognizable cover and a stable position in the grid.|
|[Reeder](https://reederapp.com/)|[Navigation](taste/reeder/index.html)|Separate the warm navigation surface from the white document.|
|[Unread](https://apps.apple.com/us/app/unread-an-rss-reader/id1363637349)|[Article](taste/unread/index.html)|Distinguish headings, sources and body copy through weight and spacing.|

## Implementation checks

The Penna frames show intended states. Georgia, Inter, IBM Plex Mono and Caveat illustrate document text, controls, code and handwriting respectively. Render actual PDFs with embedded typography and original geometry. A two-page spread should yield to one page when zooming. Keep the active passage visible through rotation.

On the tablet, test a dense code listing and a wide diagram at fit-page and fit-width. Check S Pen latency with a palm on the left pane while turning pages on the right. Verify that strokes survive rotation, app suspension and offline reopening. Cache nearby pages and render zoomed regions on demand. No runtime measurements have been taken.

## Identity

The Turn mark pairs an open book with a lifted page. Use the shared Folio signature in the library and keep branding outside reading and writing surfaces. See Brand identity on the Foundations page for sizing. The [primary mark](brand/folio.svg), [reverse mark](brand/folio-reverse.svg) and [launcher concept](brand/folio-icon.svg) have matching 1024 px PNG exports. The [concept gallery](brand/index.html) includes the six original studies.
