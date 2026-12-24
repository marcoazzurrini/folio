package folio.reading

import kotlin.math.max
import kotlin.math.min

/** A non-empty rectangle. The enclosing API defines its coordinate space. */
data class Bounds(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top

    init {
        require(width.isFinite() && height.isFinite() && width > 0 && height > 0)
    }

    fun intersect(other: Bounds): Bounds? {
        val x0 = max(left, other.left)
        val y0 = max(top, other.top)
        val x1 = min(right, other.right)
        val y1 = min(bottom, other.bottom)
        return if (x0 < x1 && y0 < y1) Bounds(x0, y0, x1, y1) else null
    }
}

/** Full renderer page, top-left origin, after intrinsic PDF rotation, before user cropping. */
data class PageRegion(val normalized: Bounds) {
    init {
        require(normalized.left >= 0 && normalized.top >= 0)
        require(normalized.right <= 1 && normalized.bottom <= 1)
    }

    companion object {
        val Full = PageRegion(Bounds(0.0, 0.0, 1.0, 1.0))
    }
}

/**
 * Rebuild when the pane changes. All screen coordinates and pan distances are pixels.
 * Zoom is relative to fitting the crop. A positive pan moves paper right or down.
 */
class PageViewport(
    pageWidth: Int,
    pageHeight: Int,
    private val pane: Bounds,
    private val crop: PageRegion = PageRegion.Full,
    zoom: Double = 1.0,
    panX: Double = 0.0,
    panY: Double = 0.0,
) {
    init {
        require(pageWidth > 0 && pageHeight > 0)
        require(zoom.isFinite() && zoom >= 1 && panX.isFinite() && panY.isFinite())
    }

    private val area = crop.normalized
    private val scale = zoom * min(pane.width / (pageWidth * area.width), pane.height / (pageHeight * area.height))
    private val width = pageWidth * scale
    private val height = pageHeight * scale

    init {
        require(width.isFinite() && height.isFinite() && width > 0 && height > 0) {
            "Scaled page dimensions must be representable"
        }
    }

    private fun offset(space: Double, content: Double, pan: Double): Double {
        val limit = max(0.0, (content - space) / 2)
        return (space - content) / 2 + pan.coerceIn(-limit, limit)
    }

    private val x = pane.left + offset(pane.width, width * area.width, panX) - width * area.left
    private val y = pane.top + offset(pane.height, height * area.height, panY) - height * area.top

    /** Returns only visible pixels. Null means the link is outside the current view. */
    fun project(region: PageRegion): Bounds? {
        val r = region.normalized.intersect(area) ?: return null
        return pane.intersect(Bounds(x + r.left * width, y + r.top * height, x + r.right * width, y + r.bottom * height))
    }

    /** Ignore gutters and adjacent panes. Store this result with the document revision and page index. */
    fun capture(selection: Bounds): PageRegion? {
        val r = pane.intersect(selection) ?: return null
        val normalized = Bounds((r.left - x) / width, (r.top - y) / height, (r.right - x) / width, (r.bottom - y) / height)
        return normalized.intersect(area)?.let(::PageRegion)
    }
}
