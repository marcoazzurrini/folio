package folio.app

import android.graphics.*
import android.os.SystemClock
import android.view.*
import android.widget.*
import folio.reading.ReadingPace
import kotlin.math.*
import org.json.JSONArray

internal enum class FocusMode(
    val title: String,
    val description: String,
    val geometry: String? = null,
) {
    OFF("Off", "Read without a guide."),
    RULER("Reading ruler", "Drag the edge grip to underline a line. Tap to step down."),
    WINDOW("Focus window", "Drag the grip to keep a band of text in view."),
    PARAGRAPH(
        "Paragraph focus",
        "Tap a paragraph to bring it forward. Tap it again for tools.",
        "blocks",
    ),
    TRAIL(
        "Paragraph fade",
        "Tap ahead to dim earlier paragraphs. Tap back to restore them.",
        "blocks",
    ),
    SOFT("Soft fade", "Words gradually dim at your chosen pace.", "words"),
    ERASE("Disappear", "Words vanish in order. Reveal restores the page instantly.", "words"),
    PRACTICE(
        "Adaptive practice",
        "Try a page, then rate your understanding to adjust the next pace.",
        "words",
    );

    companion object {
        fun forBook(book: Book) =
            entries.firstOrNull {
                it.name == book.prefs.getString("focus", null) && (book.epub || it.geometry == null)
            } ?: OFF
    }
}

/** A sibling of the reader, so clips, annotations and original text stay untouched. */
internal class ReadingFocus(private val host: MainActivity, book: Book, val mode: FocusMode) :
    FrameLayout(host) {
    private val d = resources.displayMetrics.density

    private fun dp(value: Int) = (value * d).roundToInt()

    private val prefs = book.prefs
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = LinearLayout(host).apply { gravity = Gravity.CENTER }
    private val grip = View(host)
    private val pace = ReadingPace()
    private var rate = prefs.getInt(if (mode == FocusMode.PRACTICE) "practiceRate" else "pace", 160)
    private var paperColor = 0
    private var accent = green
    private var textInk = ink
    private var position = prefs.getFloat("rulerY", .35f)
    private val windowHeight = dp(prefs.getInt("windowHeight", 96))
    private var current = 0
    private var revealed = false
    private var complete = false
    private val groups = mutableListOf<MutableList<RectF>>()

    private fun now() = SystemClock.uptimeMillis()

    private val guide
        get() = mode.geometry == null

    init {
        setWillNotDraw(false)
        if (guide) {
            addView(grip, LayoutParams(dp(42), dp(48), Gravity.END))
            grip.contentDescription = "Move reading guide"
            grip.isFocusable = true
            grip.setOnClickListener {
                val next = position + dp(32).toFloat() / height.coerceAtLeast(1)
                move(if (next > .94f) .08f else next, true)
            }
            var start = 0f
            var original = 0f
            var moved = false
            grip.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        start = e.rawY
                        original = position
                        moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(e.rawY - start) > 4 * d) moved = true
                        if (moved) move(original + (e.rawY - start) / height, false)
                    }
                    MotionEvent.ACTION_UP -> if (moved) move(position, true) else v.performClick()
                    MotionEvent.ACTION_CANCEL -> move(original, false)
                }
                true
            }
        } else
            addView(
                HorizontalScrollView(host).apply {
                    isFillViewport = true
                    isHorizontalScrollBarEnabled = false
                    addView(bar, LayoutParams(-2, -1))
                },
                LayoutParams(-1, dp(42), Gravity.TOP),
            )
    }

    private fun move(value: Float, save: Boolean) {
        position = value.coerceIn(.06f, .94f)
        grip.y = height * position - dp(24)
        if (save) prefs.edit().putFloat("rulerY", position).apply()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (guide) move(position, false) else clearPage()
    }

    fun colors(bg: Int, night: Boolean) {
        paperColor = bg
        accent = if (night) 0xff87cfbd.toInt() else green
        textInk = if (night) 0xffe1e6de.toInt() else ink
        bar.setBackgroundColor(bg)
        controls()
        invalidate()
    }

    fun clearPage() {
        groups.clear()
        reset()
    }

    fun page(data: JSONArray) {
        if (guide) return
        groups.clear()
        val h = height - dp(42) - dp(44)
        for (i in 0 until data.length()) {
            val r = data.getJSONArray(i)
            if (r.getInt(0) == groups.size) groups.add(mutableListOf())
            groups
                .last()
                .add(
                    RectF(
                            r.getDouble(1).toFloat() * width,
                            dp(42) + r.getDouble(2).toFloat() * h,
                            r.getDouble(3).toFloat() * width,
                            dp(42) + r.getDouble(4).toFloat() * h,
                        )
                        .apply {
                            // Font ink can extend beyond WebView's text range (especially
                            // descenders).
                            inset(-d, -max(d, height() * .10f))
                        }
                )
        }
        reset()
    }

    fun tap(x: Float, y: Float): Boolean {
        if (mode.geometry != "blocks" || visibility != VISIBLE) return false
        val index =
            groups.indexOfFirst { rects ->
                rects.any { x in it.left..it.right && y in (it.top - 3 * d)..(it.bottom + 3 * d) }
            }
        if (index < 0 || (index == current && !revealed)) return false
        current = index
        revealed = false
        controls()
        invalidate()
        return true
    }

    private fun reset() {
        current = 0
        pace.reset()
        complete = false
        revealed = false
        controls()
        invalidate()
    }

    fun pause() {
        if (!pace.running) return
        pace.pause(now())
        controls()
        invalidate()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) pause()
    }

    fun suspendOverlay(value: Boolean) {
        if (value) pause()
        visibility = if (value) INVISIBLE else VISIBLE
    }

    private fun feedback(clear: Boolean) {
        rate = ReadingPace.adjust(rate, clear)
        prefs.edit().putInt("practiceRate", rate).apply()
        reset()
        host.toast("Next pace · $rate words per minute")
    }

    private fun controls() {
        if (guide) return
        bar.removeAllViews()
        fun button(title: String, enabled: Boolean = true, click: (() -> Unit)? = null) {
            bar.addView(
                TextView(host).apply {
                    text = title
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(if (click == null) textInk else accent)
                    minWidth = dp(44)
                    setPadding(dp(9), 0, dp(9), 0)
                    if (click != null) {
                        background =
                            android.graphics.drawable.RippleDrawable(
                                android.content.res.ColorStateList.valueOf(0x30156d60),
                                null,
                                android.graphics.drawable.ColorDrawable(Color.WHITE),
                            )
                        isFocusable = true
                        setOnClickListener { click() }
                        isEnabled = enabled
                        alpha = if (enabled) 1f else .38f
                    }
                },
                LinearLayout.LayoutParams(-2, -1),
            )
        }
        when {
            groups.isEmpty() -> button("No prose on this page")
            mode.geometry == "blocks" -> {
                button("Previous", current > 0) {
                    current--
                    revealed = false
                    controls()
                    invalidate()
                }
                button("${current+1} / ${groups.size}")
                button("Next", current < groups.lastIndex) {
                    current++
                    revealed = false
                    controls()
                    invalidate()
                }
                button(if (revealed) "Focus" else "Show all") {
                    revealed = !revealed
                    controls()
                    invalidate()
                }
            }
            complete && mode == FocusMode.PRACTICE -> {
                button("Too fast") { feedback(false) }
                button("Understood") { feedback(true) }
                button("Replay") { reset() }
            }
            else -> {
                button("$rate wpm")
                button(
                    when {
                        complete -> "Replay"
                        pace.running -> "Pause"
                        pace.words(now(), rate) > 0 -> "Resume"
                        else -> "Start"
                    }
                ) {
                    if (complete) reset()
                    if (pace.running) pause()
                    else {
                        pace.play(now())
                        controls()
                        invalidate()
                    }
                }
                button("Reveal") { reset() }
                if (mode == FocusMode.PRACTICE) button("Slower") { feedback(false) }
            }
        }
        button("Off") { host.setFocusMode(FocusMode.OFF) }
    }

    override fun onDraw(canvas: Canvas) {
        if (guide) {
            val y = height * position
            if (mode == FocusMode.WINDOW) {
                val half = windowHeight / 2f
                paint.color =
                    Color.argb(
                        145,
                        Color.red(paperColor),
                        Color.green(paperColor),
                        Color.blue(paperColor),
                    )
                canvas.drawRect(0f, 0f, width.toFloat(), max(0f, y - half), paint)
                canvas.drawRect(
                    0f,
                    min(height.toFloat(), y + half),
                    width.toFloat(),
                    height.toFloat(),
                    paint,
                )
            } else {
                paint.color = accent
                paint.alpha = 185
                canvas.drawRect(0f, y - d, width.toFloat(), y + d, paint)
            }
            paint.color = accent
            canvas.drawRoundRect(
                width - 16 * d,
                y - 14 * d,
                width + 6 * d,
                y + 14 * d,
                8 * d,
                8 * d,
                paint,
            )
            paint.color = paperColor
            for (i in -1..1) canvas.drawCircle(width - 7 * d, y + i * 5 * d, 1.3f * d, paint)
            return
        }
        if (revealed || groups.isEmpty() || complete) return
        val words = mode.geometry == "words"
        val progress = pace.words(now(), rate)
        if (words && progress >= groups.size + 1) {
            complete = true
            pace.pause(now())
            post { controls() }
            return
        }
        paint.color = paperColor
        for (i in groups.indices) {
            if (words && i >= progress) break
            paint.alpha =
                when (mode) {
                    FocusMode.PARAGRAPH -> if (i == current) 0 else 158
                    FocusMode.TRAIL -> if (i < current) 175 else 0
                    else ->
                        ((progress - i - 0.7).coerceIn(0.0, 1.0) *
                                if (mode == FocusMode.ERASE) 255 else 178)
                            .toInt()
                }
            if (paint.alpha > 0) {
                val boxes = groups[i]
                for (j in boxes.indices) canvas.drawRect(boxes[j], paint)
            }
        }
        if (pace.running) {
            val untilFade = .7 - progress
            if (untilFade > 0) postInvalidateDelayed((untilFade * 60000 / rate).toLong())
            else postInvalidateOnAnimation()
        }
    }
}
