package folio.reading

import java.time.LocalDate
import java.time.ZonedDateTime

/** Local minutes after midnight. The most recent switch owns the current period. */
data class ReadingSchedule(val nightStart: Int = 21 * 60, val paperStart: Int = 7 * 60) {
    init {
        require(nightStart in 0..1439 && paperStart in 0..1439 && nightStart != paperStart)
    }

    data class Period(val night: Boolean, val since: ZonedDateTime)

    fun period(now: ZonedDateTime): Period {
        fun switch(date: LocalDate, minute: Int): ZonedDateTime {
            val local = date.atTime(minute / 60, minute % 60)
            // A skipped time fires as soon as the gap ends. A repeated time fires once.
            val transition = now.zone.rules.getTransition(local)
            return if (transition?.isGap == true) transition.dateTimeAfter.atZone(now.zone)
            else local.atZone(now.zone)
        }
        fun latest(minute: Int): ZonedDateTime {
            val today = now.toLocalDate()
            val time = switch(today, minute)
            return if (time > now) switch(today.minusDays(1), minute) else time
        }
        val night = latest(nightStart)
        val paper = latest(paperStart)
        return if (night > paper || (night == paper && nightStart > paperStart)) Period(true, night)
        else Period(false, paper)
    }
}
