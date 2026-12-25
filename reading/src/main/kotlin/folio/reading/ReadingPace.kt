package folio.reading

import kotlin.math.roundToInt

/** Monotonic time, excluding interruptions. A rate is fixed for one pass. */
class ReadingPace {
    private var started: Long? = null
    private var elapsed = 0L
    val running
        get() = started != null

    fun play(now: Long) {
        if (!running) started = now
    }

    private fun duration(now: Long) = elapsed + (started?.let { (now - it).coerceAtLeast(0) } ?: 0L)

    fun pause(now: Long) {
        elapsed = duration(now)
        started = null
    }

    fun reset() {
        elapsed = 0
        started = null
    }

    fun words(now: Long, rate: Int) = duration(now) * rate / 60000.0

    companion object {
        fun adjust(rate: Int, understood: Boolean) =
            (rate * if (understood) 1.05 else .85).roundToInt().coerceIn(40, 400)
    }
}
