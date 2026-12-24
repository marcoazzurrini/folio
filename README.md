# Folio

An offline PDF reader and study notebook for Android tablets, designed around the Samsung Galaxy Tab S8 Ultra.

[Download Folio 0.3.0 for Android](https://github.com/marcoazzurrini/folio/releases/download/v0.3.0/Folio.apk) · [Release notes](https://github.com/marcoazzurrini/folio/releases/tag/v0.3.0)

## Try it

On Android 12 or later, download Folio.apk and open it in Files. If prompted, allow installation from that source. This is a signed preview distributed outside Google Play.

1. Open the sample book from the empty library, or choose **Add PDF**. Folio copies documents into private local storage. The original stays unchanged.
2. Swipe left for the next page. Landscape Read shows two pages by default. Tap the page for the right rail, then the **Study** split-pane icon for a notebook. Pinch or double-tap to zoom. For a quick jump, tap the PDF outside a link and drag the thin line at the bottom of the PDF pane. The number previews the destination. Lift to open it, use the curved arrow in the right rail to return, or tap the PDF again to hide the controls.
3. Draw on the left in landscape or below the book in portrait. Two fingers move and zoom the notebook. Enable stylus-only drawing in Settings for S Pen use. **Notebook → Home** resets the notebook view.
4. Choose **Clip** (the lasso), drag a rectangle around a diagram, then drag the selection onto your notes or tap it to place it. Tap the page label under the clip with a finger to revisit the source page.
5. Use **Notebook → Export** to save a flattened PDF of your notebook. Long-press a library cover for favorites, collections and renaming.

Tap a linked table-of-contents entry to open its destination page. Folio follows internal PDF links, including named destinations. Plain text, external URLs and links to other documents do not trigger navigation. The destination opens at page level without applying a PDF-specified zoom or scroll offset.

## Preview limits

There is no account, network permission, cloud backup or editable notebook restore. Export important work before uninstalling or deleting a book. Export preserves the appearance of notes on one PDF page. It does not preserve editability or navigation links.

The current implementation uses Kotlin Android Views, Canvas, PdfRenderer, app-private files and preferences. Dark mode applies a color filter to all page content. Clips link to pages. Zoom is positional. Full-text PDF search, semantic figure detection, pressure-sensitive ink, automatic backups and the full Penna interaction set remain future work. The platform renderer runs inside the app process, so use trusted PDFs. Large notebooks and illustrated books need device testing.

## Source layout

The Android app and reading engine are native Kotlin. The JavaScript in `taste/` powers the third-party design reference canvases. The Penna verification script runs on the development machine. Neither ships in the APK. The app uses PdfBox-Android for internal link annotations and a subset of Lucide icons with the license in `app/src/main/assets/`.

## Development

Use JDK 21, Android SDK 36 and the checked-in Gradle wrapper. Set ANDROID_HOME or a local sdk.dir. Debug builds have a separate application ID and storage.

```sh
./gradlew :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
./verify core
```

[Verification](VERIFICATION.md) · [Architecture](ARCHITECTURE.md) · [Penna design](DESIGN.md)

The design boards are the target experience. The [Extract Taste](https://github.com/ibelick/skills) runtime in taste is covered by its [MIT license](taste/LICENSE).
