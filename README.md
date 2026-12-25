# Folio

An offline EPUB and PDF reader and study notebook for Android tablets, designed around the Samsung Galaxy Tab S8 Ultra.

[Download Folio 0.6.0 for Android](https://github.com/marcoazzurrini/folio/releases/download/v0.6.0/Folio.apk) · [Release notes](https://github.com/marcoazzurrini/folio/releases/tag/v0.6.0)

## Try it

On Android 12 or later, download Folio.apk and open it in Files. If prompted, allow installation from that source. This is a signed preview distributed outside Google Play.

1. Open the sample book from the empty library, or choose **Add book**. Folio copies documents into private local storage. The original stays unchanged.
2. Swipe left for the next page. Landscape Read shows two pages by default. Tap the page for the right rail, then the **Study** split-pane icon for a notebook. In a PDF, pinch or double-tap to zoom. For a quick jump, tap the PDF outside a link and drag the thin line at the bottom of the PDF pane. The number previews the destination. Lift to open it, use the curved arrow in the right rail to return, or tap the PDF again to hide the controls.
3. Draw on the left in landscape or below the book in portrait. Two fingers move and zoom the notebook. Enable stylus-only drawing in Settings for S Pen use. **Notebook → Home** resets the notebook view.
4. In a PDF choose **Clip** (the lasso), drag a rectangle around a diagram, then drag the selection onto your notes or tap it to place it. Tap the page label under the clip with a finger to revisit the source page.
5. Use **Notebook → Export** to save a flattened PDF of your notebook. Long-press a library cover for favorites, collections and renaming.

Tap a linked table-of-contents entry to open its destination page. Folio follows internal PDF links, including named destinations. Plain text, external URLs and links to other documents do not trigger navigation. The destination opens at page level without applying a PDF-specified zoom or scroll offset.

## Reading comfort and focus

Tap a page and choose **Reading focus** (the four corners above the sliders). All modes start off. Folio remembers the selected mode for each book. Tap **Off** to return to ordinary reading.

- **Reading ruler** draws an underline. Drag the right grip or tap it to step down. **Focus window** dims the page outside a movable band. Set its height in the panel. Both work on PDFs, including scans, and EPUBs.
- In an EPUB, open **Reading appearance** to add space between words or shorten the lines. Word spacing is extra space as a percentage of the font size. Line length is a percentage of available reading width. Try 10% and 85%, then adjust independently. Normal spacing and 100% restore the original settings. Code blocks and tables keep their word spacing.
- **Paragraph focus** keeps one paragraph prominent. **Paragraph fade** dims only earlier paragraphs on the page. Tap a paragraph or use Previous and Next. Show all restores context. Tap the active paragraph or a margin for the rail.
- **Soft fade** dims words at a chosen speed. **Disappear** hides them. Tap Start for each page, Pause to stop the timer, or Reveal to restore the page and reset. The timer follows visible EPUB prose in document order, skipping code blocks, tables and figures. It uses whitespace to count words. Books without regular word boundaries or paragraph markup may need the manual guides.
- **Adaptive practice** uses a separate pace. Choose Understood after a page for a 5% increase, Too fast for a 15% decrease, or Replay to repeat. Slower reduces the pace immediately and resets the exercise. This experimental mode relies on your feedback and does not measure comprehension or track your eyes.

Text-based modes require reflowable EPUBs. Focus effects stay out of notebook clips. Page turns and layout changes reset the exercise, and leaving the app pauses timed reading.

## Automatic night mode

In the library, open **Settings → Automatic night mode**. Tap the Night and Paper times to change the default 9 PM and 7 AM switches. Folio uses the tablet’s local time for both PDFs and EPUBs, including in Study. The Study canvas follows the page theme. In Night, strokes and controls brighten for contrast. Saved ink, clipped images and PDF exports retain their original colors.

A manual color change while the schedule is on applies to that book until the next switch. Turn the schedule off to restore each book’s saved colors. Folio checks the time while open and when you return, without background alarms.

## Reading EPUB books

Choose **Add book** and select a DRM-free, reflowable EPUB 2 or 3 file. Folio reads the book metadata, cover and reading order locally. A wide reader uses two columns by default. Study and portrait reflow into a single column when the pane gets narrower.

- Tap the text for **Contents**, **Search book**, a bookmark and **Reading appearance**. Swipe horizontally to turn pages. The thin line below the text moves through the whole book. The curved arrow takes you back after a jump.
- EPUBs default to [Libron](https://github.com/nicoverbruggen/libron/releases/tag/v0.33) by Nico Verbruggen. All four styles are bundled offline under the [SIL Open Font License](app/src/main/assets/fonts/LICENSE). Explicit per-book font choices are preserved. In **Reading appearance**, choose Libron, Serif, Sans or Mono, adjust type size, line spacing and margins, and switch between Paper, Sepia, Night and White. Folio remembers these choices per book. The footer shows the page within this section and an estimated percentage through the book.
- Long-press text, extend the selection and choose **Highlight**. Find saved passages under **Reading appearance → Highlights** or **Bookmarks**. Select a highlight to open or remove it. Search shows up to 100 matches. Highlight painting requires a WebView with CSS Custom Highlight support.
- In Study, choose **Clip** and draw a box over the passage. A snapshot goes into the notebook. Tap **Passage** underneath to return to the reading position. Text bookmarks, highlights and reading positions use offsets within the section so they survive changes in pagination.

Folio applies its own typography. Publisher CSS, embedded fonts, scripts, external resources, animation and multimedia are omitted. Fixed-layout and DRM-protected books are unsupported. Complex SVGs, mathematics and unusually large tables may lose formatting. Content documents are limited to 8 MiB each and raster images to 16 MiB. Use trusted books. Keep original files and export important notes before uninstalling. Text highlights and bookmarks are local and are outside the notebook PDF export.

## Preview limits

There is no account, network permission, cloud backup or editable notebook restore. Export important work before uninstalling or deleting a book. Export preserves the appearance of notes on one PDF page. It does not preserve editability or navigation links.

The current implementation uses Kotlin Android Views, Canvas, PdfRenderer, app-private files and preferences. PDF dark mode applies a color filter to all page content. PDF clips link to pages. Zoom is positional. Full-text PDF search, semantic figure detection, pressure-sensitive ink, automatic backups and the full Penna interaction set remain future work. The platform renderer runs inside the app process, so use trusted PDFs. Large notebooks and illustrated books need device testing.

## Source layout

Kotlin handles the Android interface, book storage, parsing and navigation. The EPUB reader uses jsoup to sanitize chapters and Android WebView to lay out the text. A bundled pagination helper is generated from TypeScript. To update it, run `tsc -p app/src/main/typescript` with TypeScript 7 and include the generated `app/src/main/assets/paginate.js` in the same commit. Regular Android builds use the checked-in asset. The JavaScript in `taste/` powers the third-party design reference canvases. The Penna verification script runs on the development machine. Neither ships in the APK. The app uses PdfBox-Android for internal link annotations and a subset of Lucide icons with the license in `app/src/main/assets/`.

## Development

Use JDK 21, Android SDK 36 and the checked-in Gradle wrapper. Set ANDROID_HOME or a local sdk.dir. Debug builds have a separate application ID and storage.

```sh
./gradlew :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
./verify core
```

[Verification](VERIFICATION.md) · [Architecture](ARCHITECTURE.md) · [Penna design](DESIGN.md)

The design boards are the target experience. The [Extract Taste](https://github.com/ibelick/skills) runtime in taste is covered by its [MIT license](taste/LICENSE).
