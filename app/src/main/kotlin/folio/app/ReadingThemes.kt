package folio.app

import android.content.SharedPreferences
import folio.reading.ReadingSchedule
import java.time.ZonedDateTime

internal class ReadingThemes(private val settings: SharedPreferences) {
    val enabled
        get() = settings.getBoolean("scheduledNight", false)

    val schedule
        get() =
            ReadingSchedule(
                settings.getInt("nightStart", 21 * 60),
                settings.getInt("paperStart", 7 * 60),
            )

    fun configure(enabled: Boolean, times: ReadingSchedule = schedule) {
        settings
            .edit()
            .putBoolean("scheduledNight", enabled)
            .putInt("nightStart", times.nightStart)
            .putInt("paperStart", times.paperStart)
            .putLong("scheduleRevision", settings.getLong("scheduleRevision", 0) + 1)
            .apply()
    }

    // Expire a book's temporary override even when Folio slept through both switches.
    private fun key(period: ReadingSchedule.Period) =
        "${settings.getLong("scheduleRevision", 0)}/${period.since}"

    fun theme(book: Book): Int {
        val prefs = book.prefs
        if (!enabled)
            return if (book.epub) prefs.getInt("theme", 0)
            else if (prefs.getBoolean("night", false)) 2 else 0
        val period = schedule.period(ZonedDateTime.now())
        if (prefs.getString("overridePeriod", null) == key(period))
            return prefs.getInt("overrideTheme", 0)
        return if (period.night) 2 else 0
    }

    fun select(book: Book, theme: Int) {
        val edit = book.prefs.edit()
        if (enabled) {
            edit
                .putString("overridePeriod", key(schedule.period(ZonedDateTime.now())))
                .putInt("overrideTheme", theme)
        } else if (book.epub) edit.putInt("theme", theme) else edit.putBoolean("night", theme == 2)
        edit.apply()
    }
}
