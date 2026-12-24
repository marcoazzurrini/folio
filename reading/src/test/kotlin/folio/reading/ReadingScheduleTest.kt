package folio.reading

import java.time.ZonedDateTime
import kotlin.test.*

class ReadingScheduleTest {
    private val schedule = ReadingSchedule(21 * 60, 7 * 60)

    private fun at(time: String) = ZonedDateTime.parse("2026-12-25T${time}Z")

    @Test
    fun overnightAndDaytime() {
        for (start in listOf(21 * 60, 9 * 60 + 15)) {
            val end = if (start > 720) 420 else 17 * 60
            val rule = ReadingSchedule(start, end)
            for (minute in 0 until 1440) {
                val now = at("00:00").plusMinutes(minute.toLong())
                val expected = (minute - start + 1440) % 1440 < (end - start + 1440) % 1440
                assertEquals(expected, rule.period(now).night)
            }
        }
        assertFailsWith<IllegalArgumentException> { ReadingSchedule(420, 420) }
    }

    @Test
    fun manualChoiceLastsOnlyForCurrentPeriod() {
        val night = schedule.period(at("21:00"))
        assertEquals(night, schedule.period(at("21:00").plusHours(9)))
        assertNotEquals(night, schedule.period(at("21:00").plusHours(10)))
        assertNotEquals(night, schedule.period(at("21:00").plusDays(1)))
        assertNotEquals(night, schedule.period(at("20:59")))
    }

    @Test
    fun daylightSaving() {
        val rule = ReadingSchedule(150, 420)
        fun berlin(time: String) = ZonedDateTime.parse("${time}[Europe/Berlin]")
        assertFalse(rule.period(berlin("2026-03-29T01:59+01:00")).night)
        assertTrue(rule.period(berlin("2026-03-29T03:00+02:00")).night)
        assertEquals(
            rule.period(berlin("2026-10-25T02:31+02:00")),
            rule.period(berlin("2026-10-25T02:05+01:00")),
        )
    }
}
