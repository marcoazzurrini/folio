package folio.app

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.util.LruCache
import android.view.*
import android.view.ViewGroup
import folio.reading.*
import java.util.concurrent.Executors
import kotlin.math.*

class Reader(val host: MainActivity, val book: Book) : View(host) {
    private val worker = Executors.newSingleThreadExecutor()
    private val pdf = lazy { book.renderer() }
    private val annotations = PageLinks(book)
    private var links = emptyList<PageLink>()
    private val cache =
        object : LruCache<Int, Bitmap>(64 * 1024 * 1024) {
            override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
        }
    private var image: Bitmap? = null
    private var failed = false
    private var crop = PageRegion.Full
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var selection: RectF? = null
    private var dragging = false
    var clipping = false
    private var downX = 0f
    private var downY = 0f
    private var oldX = 0f
    private var oldY = 0f
    private var multi = false
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dark =
        ColorMatrixColorFilter(
            floatArrayOf(
                -.82f,
                0f,
                0f,
                0f,
                236f,
                0f,
                -.81f,
                0f,
                0f,
                238f,
                0f,
                0f,
                -.81f,
                0f,
                236f,
                0f,
                0f,
                0f,
                1f,
                0f,
            )
        )
    @Volatile private var generation = 0
    var page = book.page
        private set

    var night = host.readingThemes.theme(book) == 2
    var trim = book.prefs.getBoolean("trim", false)
    val back = ArrayDeque<Int>()
    private val ahead = ArrayDeque<Int>()

    private var spread = false
    val showingPair
        get() = spread && page + 1 < book.count

    fun layoutMode(enabled: Boolean) {
        if (spread != enabled) {
            spread = enabled
            load()
        }
    }

    fun turn(direction: Int) {
        val delta = if (spread) 2 else 1
        if (direction < 0) jump(max(0, page - delta)) else jump(page + delta)
    }

    // Only the visible zoom window gets a second, high-resolution raster.
    @Volatile private var detailTicket = 0
    private var detail: Bitmap? = null
    private val requestDetail = Runnable {
        val b = image ?: return@Runnable
        if (zoom <= 1f || showingPair || width == 0 || height == 0 || worker.isShutdown)
            return@Runnable
        val view = viewport(b)
        val dest = view.project(PageRegion.Full) ?: return@Runnable
        val source = view.capture(dest)?.normalized ?: return@Runnable
        val ratio = min(1.0, 2600.0 / max(dest.width, dest.height))
        val w = max(1, (dest.width * ratio).roundToInt())
        val h = max(1, (dest.height * ratio).roundToInt())
        val ticket = detailTicket
        val index = page
        worker.execute {
            if (ticket != detailTicket) return@execute
            try {
                pdf.value.openPage(index).use { p ->
                    val tile = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    tile.eraseColor(Color.WHITE)
                    val matrix = Matrix()
                    matrix.setRectToRect(
                        RectF(
                            (p.width * source.left).toFloat(),
                            (p.height * source.top).toFloat(),
                            (p.width * source.right).toFloat(),
                            (p.height * source.bottom).toFloat(),
                        ),
                        RectF(0f, 0f, w.toFloat(), h.toFloat()),
                        Matrix.ScaleToFit.FILL,
                    )
                    p.render(tile, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    post {
                        if (ticket == detailTicket) {
                            detail = tile
                            invalidate()
                        }
                    }
                }
            } catch (_: Exception) {
                /* Keep the base raster if a document cannot render a detail. */
            }
        }
    }

    private fun refreshDetail() {
        detailTicket++
        detail = null
        removeCallbacks(requestDetail)
        if (zoom > 1f) postDelayed(requestDetail, 110)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w > 0 && h > 0) {
            clampPan()
            refreshDetail()
        }
    }

    fun close() {
        detailTicket++
        removeCallbacks(requestDetail)
        generation++
        worker.execute {
            runCatching { annotations.close() }
            if (pdf.isInitialized()) pdf.value.close()
            cache.evictAll()
        }
        worker.shutdown()
    }

    fun jump(p: Int, track: Boolean = true) {
        if (p !in 0 until book.count || page == p) return
        if (track) {
            back.addLast(page)
            if (back.size > 100) back.removeFirst()
            ahead.clear()
        }
        page = p
        book.page = p
        load()
    }

    fun history(forward: Boolean) {
        val source = if (forward) ahead else back
        if (source.isEmpty()) {
            host.toast("No more history")
            return
        }
        (if (forward) back else ahead).addLast(page)
        jump(source.removeLast(), false)
    }

    fun load() {
        val seq = ++generation
        val index = page
        val detect = trim
        val pair = showingPair
        val key = if (pair) -index - 1 else index
        failed = false
        resetZoom()
        cancelClip()
        links = emptyList()
        image = cache.get(key)
        crop = PageRegion.Full
        contentDescription = "Page ${page+1} of ${book.count}"
        host.update()
        invalidate()
        worker.execute {
            if (seq != generation) return@execute
            try {
                val bitmap =
                    cache.get(key)
                        ?: (if (pair) pdf.value.spread(index) else pdf.value.bitmap(index, 2560))
                            .also { cache.put(key, it) }
                val targets = annotations.read(index, pair, bitmap.width, bitmap.height)
                val bounds = if (detect) detectPaper(bitmap) else PageRegion.Full
                post {
                    if (seq == generation) {
                        links = targets
                        image = bitmap
                        crop = bounds
                        invalidate()
                    }
                }
                if (
                    !pair &&
                        seq == generation &&
                        index + 1 < book.count &&
                        cache.get(index + 1) == null
                )
                    runCatching { cache.put(index + 1, pdf.value.bitmap(index + 1, 2560)) }
            } catch (e: Exception) {
                post {
                    if (seq == generation) {
                        failed = true
                        invalidate()
                    }
                }
            }
        }
    }

    private fun detectPaper(b: Bitmap): PageRegion {
        var l = b.width
        var t = b.height
        var r = 0
        var bottom = 0
        val row = IntArray(b.width)
        for (y in 0 until b.height step 3) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            for (x in row.indices step 3) if ((row[x] and 0xffffff) < 0xeaeaea) {
                l = min(l, x)
                r = max(r, x)
                t = min(t, y)
                bottom = max(bottom, y)
            }
        }
        if (r - l < b.width / 5 || bottom - t < b.height / 5) return PageRegion.Full
        return PageRegion(
            Bounds(
                max(0.0, l.toDouble() / b.width - .02),
                max(0.0, t.toDouble() / b.height - .02),
                min(1.0, r.toDouble() / b.width + .02),
                min(1.0, bottom.toDouble() / b.height + .02),
            )
        )
    }

    private fun viewport(b: Bitmap) =
        PageViewport(
            b.width,
            b.height,
            Bounds(0.0, 0.0, width.toDouble(), height.toDouble()),
            crop,
            zoom.toDouble(),
            panX.toDouble(),
            panY.toDouble(),
        )

    private fun Bounds.rect() =
        RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

    override fun onDraw(c: Canvas) {
        c.drawColor(if (night) Color.rgb(24, 30, 29) else paper)
        val b = image
        if (b == null) {
            paint.color = if (night) Color.WHITE else muted
            paint.textSize = 16 * d
            val message = if (failed) "Cannot render page" else "Opening page…"
            c.drawText(message, (width - paint.measureText(message)) / 2, height / 2f, paint)
            return
        }
        val visible = viewport(b)
        val dest = visible.project(PageRegion.Full) ?: return
        val src = visible.capture(dest)?.normalized ?: return
        val region =
            Rect(
                (src.left * b.width).roundToInt(),
                (src.top * b.height).roundToInt(),
                (src.right * b.width).roundToInt(),
                (src.bottom * b.height).roundToInt(),
            )
        paint.colorFilter = if (night) dark else null
        paint.alpha = 255
        if (detail == null) c.drawBitmap(b, region, dest.rect(), paint)
        else c.drawBitmap(detail!!, null, dest.rect(), paint)
        paint.colorFilter = null
        selection?.let {
            paint.color = 0x29156D60
            c.drawRect(it, paint)
            paint.color = green
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * d
            c.drawRect(it, paint)
            paint.style = Paint.Style.FILL
        }
    }

    fun resetZoom() {
        zoom = 1f
        panX = 0f
        panY = 0f
        refreshDetail()
        invalidate()
    }

    private fun scaleAt(next: Float, x: Float, y: Float) {
        val z = next.coerceIn(1f, 8f)
        panX = (panX + width / 2 - x) * z / zoom - width / 2 + x
        panY = (panY + height / 2 - y) * z / zoom - height / 2 + y
        zoom = z
        clampPan()
        refreshDetail()
        invalidate()
    }

    private fun clampPan() {
        val b = image ?: return
        val fit =
            PageViewport(
                    b.width,
                    b.height,
                    Bounds(0.0, 0.0, width.toDouble(), height.toDouble()),
                    crop,
                )
                .project(crop) ?: return
        val limitX = max(0f, (fit.width.toFloat() * zoom - width) / 2)
        val limitY = max(0f, (fit.height.toFloat() * zoom - height) / 2)
        panX = panX.coerceIn(-limitX, limitX)
        panY = panY.coerceIn(-limitY, limitY)
    }

    private val pinch =
        ScaleGestureDetector(
                host,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        scaleAt(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
                        return true
                    }
                },
            )
            .apply { isQuickScaleEnabled = false }
    private val gestures =
        GestureDetector(
            host,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (isAttachedToWindow && !clipping) {
                        val view = image?.let { viewport(it) }
                        val target =
                            links.firstOrNull { link ->
                                val rect = view?.project(link.area) ?: return@firstOrNull false
                                e.x.toDouble() in rect.left..rect.right &&
                                    e.y.toDouble() in rect.top..rect.bottom
                            }
                        if (target == null) performClick()
                        else {
                            host.hideTools()
                            jump(target.destination)
                        }
                    }
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (zoom > 1f) resetZoom() else scaleAt(2.4f, e.x, e.y)
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (isAttachedToWindow && !multi && host.notebook != null) beginClip()
                }
            },
        )

    fun beginClip() {
        host.readingFocus?.suspendOverlay(true)
        selection = null
        clipping = true
        dragging = false
        host.hideTools()
        host.toast("Draw a box, then tap it or drag it to the notebook")
        invalidate()
    }

    private var preview: android.widget.ImageView? = null
    private val origin = IntArray(2)

    private fun clipBitmap(): Bitmap? {
        val b = image ?: return null
        val box = selection ?: return null
        val region =
            viewport(b)
                .capture(
                    Bounds(
                        box.left.toDouble(),
                        box.top.toDouble(),
                        box.right.toDouble(),
                        box.bottom.toDouble(),
                    )
                )
                ?.normalized
        if (region != null) {
            val x = (region.left * b.width).toInt()
            val y = (region.top * b.height).toInt()
            val clip =
                Bitmap.createBitmap(
                    b,
                    x,
                    y,
                    max(1, ceil(region.right * b.width).toInt() - x),
                    max(1, ceil(region.bottom * b.height).toInt() - y),
                )
            val thumb =
                if (max(clip.width, clip.height) > 1200) {
                    val ratio = 1200f / max(clip.width, clip.height)
                    Bitmap.createScaledBitmap(
                        clip,
                        max(1, (ratio * clip.width).toInt()),
                        max(1, (ratio * clip.height).toInt()),
                        true,
                    )
                } else clip
            return thumb
        }
        return null
    }

    private fun dragPreview(e: MotionEvent) {
        val ghost =
            preview
                ?: run {
                    val bitmap = clipBitmap() ?: return
                    val factor = minOf(280 * d / bitmap.width, 180 * d / bitmap.height)
                    val w = (bitmap.width * factor).toInt().coerceAtLeast(1)
                    val h = (bitmap.height * factor).toInt().coerceAtLeast(1)
                    val pad = (8 * d).toInt()
                    val layer = host.window.decorView as ViewGroup
                    layer.getLocationOnScreen(origin)
                    android.widget.ImageView(host).apply {
                        setImageBitmap(bitmap)
                        setPadding(pad, pad, pad, pad)
                        background =
                            android.graphics.drawable.GradientDrawable().apply {
                                setColor(Color.WHITE)
                                cornerRadius = 12 * d
                                setStroke(d.toInt(), green)
                            }
                        elevation = 8 * d
                        layout(0, 0, w + 2 * pad, h + 2 * pad)
                        layer.overlay.add(this)
                        alpha = 0f
                        animate().alpha(.96f).setDuration(100).start()
                        preview = this
                    }
                }
        ghost.x = e.rawX - origin[0] - ghost.width / 2
        ghost.y = e.rawY - origin[1] - ghost.height - 18 * d
    }

    private fun place(e: MotionEvent) {
        val target = host.notebook ?: return
        val thumb =
            (preview?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: clipBitmap()
        if (thumb != null) {
            val loc = IntArray(2)
            target.getLocationOnScreen(loc)
            val tx = e.rawX - loc[0]
            val ty = e.rawY - loc[1]
            if (tx in 0f..target.width.toFloat() && ty in 0f..target.height.toFloat())
                target.addClip(thumb, page, tx, ty)
            else target.addClip(thumb, page)
        }
        cancelClip()
    }

    override fun onDetachedFromWindow() {
        cancelClip()
        super.onDetachedFromWindow()
    }

    fun cancelClip() {
        host.readingFocus?.suspendOverlay(false)
        preview?.let { (host.window.decorView as ViewGroup).overlay.remove(it) }
        preview = null
        selection = null
        clipping = false
        invalidate()
    }

    override fun performClick(): Boolean {
        super.performClick()
        host.toggleTools()
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val a = e.actionMasked
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.x
            downY = e.y
            oldX = panX
            oldY = panY
            multi = false
            dragging = selection?.contains(e.x, e.y) == true
        }
        if (clipping) {
            if (a == MotionEvent.ACTION_CANCEL) cancelClip()
            if (a == MotionEvent.ACTION_MOVE && dragging) dragPreview(e)
            if (a == MotionEvent.ACTION_MOVE && !dragging) {
                selection = RectF(downX, downY, e.x, e.y).apply { sort() }
                invalidate()
            }
            if (a == MotionEvent.ACTION_UP) {
                if (dragging) place(e)
                else if ((selection?.width() ?: 0f) < 6 * d || (selection?.height() ?: 0f) < 6 * d)
                    cancelClip()
            }
            return true
        }
        if (e.pointerCount > 1) multi = true
        pinch.onTouchEvent(e)
        gestures.onTouchEvent(e)
        if (multi) return true
        val dx = e.x - downX
        val dy = e.y - downY
        if (a == MotionEvent.ACTION_MOVE && zoom > 1f) {
            panX = oldX + dx
            panY = oldY + dy
            clampPan()
            refreshDetail()
            invalidate()
        }
        if (a == MotionEvent.ACTION_UP && zoom == 1f) {
            val vertical = host.settings.getBoolean("vertical", false)
            val delta = if (vertical) dy else dx
            if (abs(delta) > 42 * d && abs(delta) > abs(if (vertical) dx else dy)) {
                turn(if (delta < 0) 1 else -1)
            }
        }
        return true
    }
}
