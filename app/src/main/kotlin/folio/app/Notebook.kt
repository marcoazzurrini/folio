package folio.app

import android.graphics.*
import android.util.AtomicFile
import android.view.*
import java.io.*
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.*

private val writer = Executors.newSingleThreadExecutor()

private sealed class Entry {
    abstract val bounds: RectF

    data class Stroke(val color: Int, val size: Float, val points: FloatArray) : Entry() {
        val path =
            Path().apply {
                moveTo(points[0], points[1])
                for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
                if (points.size == 2) rLineTo(.01f, .01f)
            }
        override val bounds =
            RectF().also {
                path.computeBounds(it, true)
                it.inset(-size, -size)
            }
    }

    data class Clip(
        val page: Int,
        val name: String,
        override val bounds: RectF,
        val bitmap: Bitmap,
    ) : Entry()
}

class Notebook(val host: MainActivity, val book: Book, val follow: (Int) -> Unit) : View(host) {
    private val d = resources.displayMetrics.density
    private val data = AtomicFile(File(book.dir, "notebook"))
    private val entries = mutableListOf<Entry>()
    private val undo = ArrayDeque<List<Entry>>()
    private val redo = ArrayDeque<List<Entry>>()
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private var scale = book.prefs.getFloat("scale", 1f) * d
    private var dx = book.prefs.getFloat("dx", 0f) * d
    private var dy = book.prefs.getFloat("dy", 0f) * d
    private val points = ArrayList<Float>()
    private val path = Path()
    private var active = -1
    private var navigating = false
    private var lastX = 0f
    private var lastY = 0f
    private var lastSpan = 0f
    private var ready = false
    internal var colors = NotebookColors.print
        set(value) {
            field = value
            invalidate()
        }

    var color = ink
    var size = 2.4f
    var erasing = false
    var penOnly = false

    init {
        contentDescription = "Study notebook"
        writer.execute {
            try {
                val loaded = mutableListOf<Entry>()
                if (data.baseFile.exists())
                    DataInputStream(data.openRead().buffered()).use { input ->
                        check(input.readInt() == 1)
                        repeat(input.readInt()) {
                            loaded +=
                                if (input.readBoolean()) {
                                    val page = input.readInt()
                                    val name = input.readUTF()
                                    val b =
                                        RectF(
                                            input.readFloat(),
                                            input.readFloat(),
                                            input.readFloat(),
                                            input.readFloat(),
                                        )
                                    Entry.Clip(
                                        page,
                                        name,
                                        b,
                                        checkNotNull(
                                            BitmapFactory.decodeFile(File(book.dir, name).path)
                                        ),
                                    )
                                } else
                                    Entry.Stroke(
                                        input.readInt(),
                                        input.readFloat(),
                                        FloatArray(input.readInt()) { input.readFloat() },
                                    )
                        }
                    }
                post {
                    entries.addAll(loaded)
                    ready = true
                    invalidate()
                }
            } catch (e: Exception) {
                post { host.toast("Notebook could not be opened. Original files preserved.") }
            }
        }
    }

    private fun save() {
        val snapshot = entries.toList()
        writer.execute {
            try {
                snapshot.filterIsInstance<Entry.Clip>().forEach { clip ->
                    val file = File(book.dir, clip.name)
                    if (!file.exists()) {
                        val tmp = File(book.dir, "pending.png")
                        tmp.outputStream().use {
                            check(clip.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                        check(tmp.renameTo(file))
                    }
                }
                val stream = data.startWrite()
                try {
                    val out = DataOutputStream(stream.buffered())
                    out.writeInt(1)
                    out.writeInt(snapshot.size)
                    for (item in snapshot) {
                        out.writeBoolean(item is Entry.Clip)
                        when (item) {
                            is Entry.Stroke -> {
                                out.writeInt(item.color)
                                out.writeFloat(item.size)
                                out.writeInt(item.points.size)
                                item.points.forEach { out.writeFloat(it) }
                            }
                            is Entry.Clip -> {
                                out.writeInt(item.page)
                                out.writeUTF(item.name)
                                with(item.bounds) {
                                    out.writeFloat(left)
                                    out.writeFloat(top)
                                    out.writeFloat(right)
                                    out.writeFloat(bottom)
                                }
                            }
                        }
                    }
                    out.flush()
                    data.finishWrite(stream)
                } catch (e: Exception) {
                    data.failWrite(stream)
                    throw e
                }
            } catch (e: Exception) {
                post { host.toast("Could not save notes. Free space and try again.") }
            }
        }
        invalidate()
    }

    private fun remember() {
        if (undo.size >= 50) undo.removeFirst()
        undo.addLast(entries.toList())
        redo.clear()
    }

    fun step(forward: Boolean) {
        val source = if (forward) redo else undo
        if (source.isEmpty()) return
        (if (forward) undo else redo).addLast(entries.toList())
        entries.clear()
        entries.addAll(source.removeLast())
        save()
    }

    fun addClip(image: Bitmap, page: Int, x: Float = width / 2f, y: Float = height / 2f) {
        if (!ready) {
            host.toast("Notebook is loading")
            return
        }
        val factor = min(width * .65f / image.width, height * .52f / image.height) / scale
        val w = image.width * factor
        val h = image.height * factor
        val l = (x.coerceIn(w * scale / 2, width - w * scale / 2) - dx) / scale - w / 2
        val t = (y.coerceIn(h * scale / 2, height - h * scale / 2) - dy) / scale - h / 2
        remember()
        entries +=
            Entry.Clip(
                page,
                UUID.randomUUID().toString() + ".png",
                RectF(l, t, l + w, t + h),
                image,
            )
        save()
    }

    fun home() {
        dx = 0f
        dy = 0f
        scale = d
        savePosition()
        invalidate()
    }

    private fun savePosition() {
        book.prefs
            .edit()
            .putFloat("scale", scale / d)
            .putFloat("dx", dx / d)
            .putFloat("dy", dy / d)
            .apply()
    }

    fun export(uri: android.net.Uri) {
        if (!ready || entries.isEmpty()) {
            host.toast("No notes to export")
            return
        }
        val snapshot = entries.toList()
        writer.execute {
            val result = runCatching {
                val bounds = RectF(snapshot.first().bounds)
                snapshot.forEach { bounds.union(it.bounds) }
                val pdf = android.graphics.pdf.PdfDocument()
                try {
                    val factor = min(2f, 4000f / max(bounds.width(), bounds.height() + 24f))
                    val page =
                        pdf.startPage(
                            android.graphics.pdf.PdfDocument.PageInfo.Builder(
                                    ceil(bounds.width() * factor).toInt() + 80,
                                    ceil((bounds.height() + 24) * factor).toInt() + 80,
                                    1,
                                )
                                .create()
                        )
                    val canvas = page.canvas
                    canvas.translate(40f, 40f)
                    canvas.scale(factor, factor)
                    canvas.translate(-bounds.left, -bounds.top)
                    drawEntries(
                        canvas,
                        snapshot,
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        },
                    )
                    pdf.finishPage(page)
                    checkNotNull(host.contentResolver.openOutputStream(uri, "wt")).use {
                        pdf.writeTo(it)
                    }
                } finally {
                    pdf.close()
                }
            }
            host.runOnUiThread {
                host.toast(if (result.isSuccess) "Notebook exported" else "Could not write PDF")
            }
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(colors.background)
        var spacing = 22 * scale
        while (spacing < 12 * d) spacing *= 2
        paint.color = colors.dots
        paint.strokeWidth = 1.6f * d
        var x = dx % spacing
        while (x < width) {
            var y = dy % spacing
            while (y < height) {
                c.drawPoint(x, y, paint)
                y += spacing
            }
            x += spacing
        }
        c.save()
        c.translate(dx, dy)
        c.scale(scale, scale)
        drawEntries(c, entries, paint, colors)
        if (points.isNotEmpty()) stroke(c, path, colors.stroke(color), size)
        c.restore()
    }

    private fun drawEntries(
        c: Canvas,
        entries: List<Entry>,
        paint: Paint,
        palette: NotebookColors = NotebookColors.print,
    ) {
        for (item in entries) {
            val b = item.bounds
            if (c.quickReject(b.left, b.top, b.right, b.bottom + 28)) continue
            when (item) {
                is Entry.Stroke ->
                    stroke(c, item.path, palette.stroke(item.color), item.size, paint)
                is Entry.Clip -> {
                    paint.style = Paint.Style.FILL
                    paint.color = palette.surface
                    c.drawRoundRect(
                        b.left - 6,
                        b.top - 6,
                        b.right + 6,
                        b.bottom + 26,
                        10f,
                        10f,
                        paint,
                    )
                    paint.color = if (palette.night) palette.border else 0xffc7dad4.toInt()
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1f
                    c.drawRoundRect(
                        b.left - 6,
                        b.top - 6,
                        b.right + 6,
                        b.bottom + 26,
                        10f,
                        10f,
                        paint,
                    )
                    paint.style = Paint.Style.FILL
                    paint.color = Color.WHITE
                    c.drawBitmap(item.bitmap, null, b, paint)
                    paint.color = palette.stroke(green)
                    paint.textSize = 13f
                    c.drawText(
                        if (book.epub) "↗  Passage" else "↗  Page " + (item.page + 1),
                        b.left + 4,
                        b.bottom + 17,
                        paint,
                    )
                }
            }
        }
    }

    private fun stroke(c: Canvas, p: Path, col: Int, s: Float, paint: Paint = this.paint) {
        paint.style = Paint.Style.STROKE
        paint.color = col
        paint.strokeWidth = s
        c.drawPath(p, paint)
    }

    private fun reset() {
        points.clear()
        path.reset()
        active = -1
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!ready) return true
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_CANCEL) {
            reset()
            return true
        }
        if (action == MotionEvent.ACTION_DOWN) navigating = false
        val pen =
            e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
                e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
        if (!pen && e.pointerCount >= 2) {
            reset()
            val x = (e.x + e.getX(1)) / 2
            val y = (e.y + e.getY(1)) / 2
            val span = hypot(e.x - e.getX(1), e.y - e.getY(1)).coerceAtLeast(1f)
            if (navigating && action == MotionEvent.ACTION_MOVE) {
                val next = (scale * span / lastSpan).coerceIn(.2f * d, 6 * d)
                dx = x - (lastX - dx) * next / scale
                dy = y - (lastY - dy) * next / scale
                scale = next
            }
            navigating = true
            lastX = x
            lastY = y
            lastSpan = span
            if (action == MotionEvent.ACTION_POINTER_UP) savePosition()
            return true
        }
        if (navigating) return true
        val x = (e.x - dx) / scale
        val y = (e.y - dy) / scale
        val erase = erasing || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
        if (action == MotionEvent.ACTION_DOWN) {
            val clip =
                entries.filterIsInstance<Entry.Clip>().lastOrNull {
                    x in it.bounds.left..it.bounds.right &&
                        y in it.bounds.top..it.bounds.bottom + 24
                }
            if (!pen && !erase && clip != null && y >= clip.bounds.bottom) {
                follow(clip.page)
                return true
            }
            if (!pen && penOnly) return true
            active = e.getPointerId(0)
            path.moveTo(x, y)
        }
        if (active != e.getPointerId(0)) return true
        if (erase) {
            if (action == MotionEvent.ACTION_DOWN) {
                val hit =
                    entries.indexOfLast { item ->
                        when (item) {
                            is Entry.Clip -> item.bounds.contains(x, y)
                            is Entry.Stroke ->
                                item.points.indices.step(2).any { k ->
                                    hypot(x - item.points[k], y - item.points[k + 1]) <
                                        14 * d / scale + item.size
                                }
                        }
                    }
                if (hit >= 0) {
                    remember()
                    entries.removeAt(hit)
                    save()
                }
            }
            return true
        }
        if (
            action == MotionEvent.ACTION_MOVE ||
                action == MotionEvent.ACTION_DOWN ||
                action == MotionEvent.ACTION_UP
        ) {
            for (h in 0 until e.historySize) {
                val hx = (e.getHistoricalX(h) - dx) / scale
                val hy = (e.getHistoricalY(h) - dy) / scale
                points.add(hx)
                points.add(hy)
                path.lineTo(hx, hy)
            }
            points.add(x)
            points.add(y)
            path.lineTo(x, y)
            invalidate()
            if (action == MotionEvent.ACTION_UP) {
                if (
                    android.os.Build.VERSION.SDK_INT < 33 ||
                        e.flags and MotionEvent.FLAG_CANCELED == 0
                ) {
                    remember()
                    entries += Entry.Stroke(color, size, points.toFloatArray())
                    save()
                }
                reset()
            }
        }
        return true
    }
}
