package com.moneymanager.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.util.ReminderTime
import java.time.ZonedDateTime

/**
 * Schedules the next daily reminder run at the time chosen in Settings (default 10:00).
 * A 15-minute window keeps it on time without the exact-alarm permission; the receiver
 * schedules the following day after each run.
 */
object ReminderScheduler {
    private const val WINDOW_MS = 15 * 60_000L

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(pi) // replaces the old repeating alarm from v0.1/v0.2
        val next = ReminderTime.nextRun(ZonedDateTime.now(), Prefs.reminderMinutes(ctx))
        am.setWindow(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), WINDOW_MS, pi)
    }
}
