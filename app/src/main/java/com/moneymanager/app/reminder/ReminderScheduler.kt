package com.moneymanager.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.util.ReminderTime
import java.time.ZonedDateTime

/**
 * Wakes the app at the next reminder time of any loan (each loan can have its own time; default from
 * Settings). A 15-minute window keeps it on time without the exact-alarm permission; the receiver
 * schedules the next run after each one, and the daily default time is always included as a safety net.
 */
object ReminderScheduler {
    private const val WINDOW_MS = 15 * 60_000L

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(pi)
        val times = runCatching { ReminderEngine.activeTimes(ctx) }.getOrDefault(emptyList()) + Prefs.reminderMinutes(ctx)
        val next = ReminderTime.nextRunAny(ZonedDateTime.now(), times)
        am.setWindow(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), WINDOW_MS, pi)
    }
}
