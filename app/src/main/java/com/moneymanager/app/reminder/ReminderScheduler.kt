package com.moneymanager.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.ZonedDateTime

/** Schedules the daily reminder run at 10:00 (inexact, battery friendly, no special permission). */
object ReminderScheduler {
    private const val HOUR = 10

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val now = ZonedDateTime.now()
        var first = now.withHour(HOUR).withMinute(0).withSecond(0).withNano(0)
        if (!first.isAfter(now)) first = first.plusDays(1)
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, first.toInstant().toEpochMilli(), AlarmManager.INTERVAL_DAY, pi)
    }
}
