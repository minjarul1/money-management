package com.moneymanager.app.util

import java.time.ZonedDateTime

/** Reminder time rules (pure, unit-tested): daytime only, never at night. */
object ReminderTime {
    const val DEFAULT = 10 * 60
    const val EARLIEST = 8 * 60
    const val LATEST = 21 * 60

    fun clamp(minutes: Int) = minutes.coerceIn(EARLIEST, LATEST)

    /** Next moment at [minutes] after midnight that is still in the future. */
    fun nextRun(now: ZonedDateTime, minutes: Int): ZonedDateTime {
        val m = clamp(minutes)
        var t = now.withHour(m / 60).withMinute(m % 60).withSecond(0).withNano(0)
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t
    }

    /** The soonest of several daily times. */
    fun nextRunAny(now: ZonedDateTime, times: List<Int>): ZonedDateTime =
        (times.ifEmpty { listOf(DEFAULT) }).map { nextRun(now, it) }.minByOrNull { it.toInstant() }!!

    /** "10:00 AM" */
    fun label(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(java.util.Locale.US, "%d:%02d %s", h12, m, if (h < 12) "AM" else "PM")
    }
}
