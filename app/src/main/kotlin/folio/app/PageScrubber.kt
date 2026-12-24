package folio.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.widget.SeekBar

/** The invisible touch target is 48dp high. Only the bottom hairline is painted at rest. */
@android.annotation.SuppressLint("ViewConstructor")
internal class PageScrubber(
    context: Context,
    current: Int,
    count: Int,
    night: Boolean,
    private val percent: Boolean = false,
    private val jump: (Int) -> Unit,
) : SeekBar(context), SeekBar.OnSeekBarChangeListener {
    private var tracking = false
    private var cancelled = false
    private var start = current
    private val d = resources.displayMetrics.density
    private val accent = if (night) 0xff81d7c6.toInt() else green
    private val track = if (night) 0x66ffffff else 0x45223631
    private val brush =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            textSize = 14 * d
            textAlign = Paint.Align.CENTER
        }
    private var value = ""

    init {
        contentDescription = context.getString(R.string.browse_pages)
        max = count - 1
        progress = current
        keyProgressIncrement = 1
        background = null
        thumb = null
        thumbOffset = 0
        setPadding((18 * d).toInt(), 0, (18 * d).toInt(), 0)
        layoutDirection = LAYOUT_DIRECTION_LTR
        setOnSeekBarChangeListener(this)
        display(current)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The first and last pages overlap Android's edge-back gesture area.
        systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, w, h))
    }

    override fun onDraw(canvas: Canvas) {
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val x = left + (right - left) * progress / max
        val y = height - 9 * d
        val active = tracking || isFocused
        brush.strokeWidth = if (active) 3 * d else 1.5f * d
        brush.color = track
        canvas.drawLine(left, y, right, y, brush)
        brush.color = accent
        canvas.drawLine(left, y, x, y, brush)
        canvas.drawCircle(x, y, if (active) 6 * d else 3 * d, brush)
        if (tracking) {
            val half = brush.measureText(value) / 2 + 10 * d
            val center = x.coerceIn(half, width.toFloat().coerceAtLeast(2 * half) - half)
            brush.color = ink
            canvas.drawRoundRect(center - half, 0f, center + half, 26 * d, 13 * d, 13 * d, brush)
            brush.color = Color.WHITE
            canvas.drawText(value, center, 18 * d, brush)
        }
    }

    private fun display(index: Int) {
        stateDescription =
            if (percent) "$index%"
            else context.getString(R.string.page_description, index + 1, max + 1)
        value =
            if (percent) "$index%"
            else context.getString(R.string.page_position, index + 1, max + 1)
        invalidate()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
        return super.dispatchTouchEvent(event)
    }

    override fun onStartTrackingTouch(bar: SeekBar) {
        tracking = true
        start = progress
        invalidate()
    }

    override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
        display(value)
        if (fromUser && !tracking) jump(value)
    }

    override fun onStopTrackingTouch(bar: SeekBar) {
        tracking = false
        invalidate()
        if (cancelled) progress = start else jump(progress)
    }
}
