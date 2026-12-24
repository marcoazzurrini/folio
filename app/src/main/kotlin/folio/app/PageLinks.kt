package folio.app

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import folio.reading.Bounds
import folio.reading.PageRegion
import kotlin.math.roundToInt

internal data class PageLink(val area: PageRegion, val destination: Int)

/** Read internal destinations on the PDF worker. Android still renders every page. */
internal class PageLinks(private val book: Book) : AutoCloseable {
    private val source = lazy {
        try {
            PDDocument.load(book.file, MemoryUsageSetting.setupMixed(8L * 1024 * 1024))
        } catch (_: Exception) {
            null
        }
    }

    override fun close() {
        if (source.isInitialized()) source.value?.close()
    }

    fun read(index: Int, pair: Boolean, width: Int, height: Int): List<PageLink> {
        val doc = source.value ?: return emptyList()
        val result = mutableListOf<PageLink>()
        var left = 0
        for (i in index..(if (pair) index + 1 else index)) {
            try {
                val page = doc.getPage(i)
                val box = page.cropBox
                val ratio =
                    if (page.rotation % 180 == 0) box.width / box.height else box.height / box.width
                val pixels =
                    if (pair && i == index) (height * ratio).roundToInt().coerceAtLeast(1)
                    else width - left
                val offset = left.toDouble() / width
                val span = pixels.toDouble() / width
                left += pixels + 1
                for (link in page.annotations.filterIsInstance<PDAnnotationLink>()) {
                    try {
                        val dest = link.destination ?: (link.action as? PDActionGoTo)?.destination
                        val target =
                            when (dest) {
                                is PDPageDestination -> dest
                                is PDNamedDestination ->
                                    doc.documentCatalog.findNamedDestinationPage(dest)
                                else -> null
                            }?.retrievePageNumber() ?: continue
                        if (target !in 0 until book.count) continue
                        val region =
                            normalize(page, link.rectangle ?: continue, offset, span) ?: continue
                        result.add(PageLink(region, target))
                    } catch (_: Exception) {
                        // Ignore a malformed annotation without losing the other links.
                    }
                }
            } catch (_: Exception) {
                break
            }
        }
        return result
    }

    // PDF rectangles have a bottom-left origin. Rotate into the same raster as the reader.
    private fun normalize(page: PDPage, r: PDRectangle, offset: Double, span: Double): PageRegion? {
        val box = page.cropBox
        val l = (r.lowerLeftX - box.lowerLeftX).toDouble() / box.width
        val t = (box.upperRightY - r.upperRightY).toDouble() / box.height
        val right = (r.upperRightX - box.lowerLeftX).toDouble() / box.width
        val b = (box.upperRightY - r.lowerLeftY).toDouble() / box.height
        val rotated =
            when (page.rotation) {
                90 -> Bounds(1 - b, l, 1 - t, right)
                180 -> Bounds(1 - right, 1 - b, 1 - l, 1 - t)
                270 -> Bounds(t, 1 - right, b, 1 - l)
                else -> Bounds(l, t, right, b)
            }.intersect(PageRegion.Full.normalized) ?: return null
        return PageRegion(
            Bounds(
                offset + span * rotated.left,
                rotated.top,
                (offset + span * rotated.right).coerceAtMost(1.0),
                rotated.bottom,
            )
        )
    }
}
