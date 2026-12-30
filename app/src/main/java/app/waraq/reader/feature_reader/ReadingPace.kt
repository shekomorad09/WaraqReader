package app.waraq.reader.feature_reader

import android.content.Context
import java.time.LocalDate

/**
 * Local reading pace (v4.1): pages read today, average seconds per
 * page and a rough minutes-left estimate for the current book.
 * Stored only in SharedPreferences — zero permissions, 100% offline.
 */
object ReadingPaceLogic {

    data class Pace(
        val pagesToday: Int,
        val averageSecondsPerPage: Long,
        val minutesLeft: Long?
    )

    fun pace(
        pagesToday: Int,
        totalPageSeconds: Long,
        timedPages: Int,
        pagesLeftInBook: Int
    ): Pace {
        val average = if (timedPages > 0) totalPageSeconds / timedPages else 0L
        val minutesLeft = if (average > 0 && pagesLeftInBook > 0) {
            (average * pagesLeftInBook + 59) / 60
        } else {
            null
        }
        return Pace(pagesToday, average, minutesLeft)
    }
}

class ReadingPaceStore(context: Context) {

    private val prefs = context.getSharedPreferences("waraq_pace", Context.MODE_PRIVATE)

    /** Records one finished page view of [seconds] (bounded, sane). */
    fun recordPage(seconds: Long) {
        val today = LocalDate.now().toString()
        val storedDay = prefs.getString(KEY_DAY, null)
        val pagesToday = if (storedDay == today) prefs.getInt(KEY_TODAY, 0) else 0
        val bounded = seconds.coerceIn(2, 1800)
        prefs.edit()
            .putString(KEY_DAY, today)
            .putInt(KEY_TODAY, pagesToday + 1)
            .putLong(KEY_SECONDS, prefs.getLong(KEY_SECONDS, 0L) + bounded)
            .putInt(KEY_TIMED, prefs.getInt(KEY_TIMED, 0) + 1)
            .apply()
    }

    fun pace(pagesLeftInBook: Int): ReadingPaceLogic.Pace {
        val today = LocalDate.now().toString()
        val pagesToday = if (prefs.getString(KEY_DAY, null) == today) {
            prefs.getInt(KEY_TODAY, 0)
        } else {
            0
        }
        return ReadingPaceLogic.pace(
            pagesToday = pagesToday,
            totalPageSeconds = prefs.getLong(KEY_SECONDS, 0L),
            timedPages = prefs.getInt(KEY_TIMED, 0),
            pagesLeftInBook = pagesLeftInBook
        )
    }

    private companion object {
        const val KEY_DAY = "day"
        const val KEY_TODAY = "pages_today"
        const val KEY_SECONDS = "total_seconds"
        const val KEY_TIMED = "timed_pages"
    }
}
