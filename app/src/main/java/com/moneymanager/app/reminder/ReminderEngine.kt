package com.moneymanager.app.reminder

import android.content.Context
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.sms.SmsSender
import com.moneymanager.app.ui.Notifier
import com.moneymanager.app.util.today

object ReminderEngine {

    /**
     * Reminder schedule (pure, unit-tested). Days are epoch days.
     * - 3 days before due and on the due day
     * - once overdue: first reminder as soon as possible, then every 7 days
     * - never more than once per day
     */
    fun shouldRemind(today: Long, dueDay: Long, lastReminderDay: Long?): Boolean {
        if (lastReminderDay == today) return false
        val daysLeft = dueDay - today
        return when {
            daysLeft == 3L || daysLeft == 0L -> true
            daysLeft < 0 -> lastReminderDay == null || lastReminderDay < dueDay || today - lastReminderDay >= 7
            else -> false
        }
    }

    /** Sends all reminders due today. Returns how many SMS were sent. Call from a background thread. */
    fun runDue(ctx: Context): Int {
        val db = Db.get(ctx)
        val day = today()
        val sentTo = mutableListOf<String>()
        for (loan in db.listLoans()) {
            if (!loan.remindersOn || loan.phone.isBlank() || loan.isPaid) continue
            if (!shouldRemind(day, loan.dueDay, loan.lastReminderDay)) continue
            val text = Prefs.reminderText(ctx, loan)
            val ok = SmsSender.send(ctx, loan.phone, text)
            db.logReminder(loan.id, "sms", ok, text)
            if (ok) {
                db.markReminded(loan.id, day)
                sentTo += loan.name
            }
        }
        if (sentTo.isNotEmpty()) {
            Notifier.info(ctx, 2001, "Sent ${sentTo.size} loan reminder(s)", sentTo.joinToString(", "))
        }
        return sentTo.size
    }
}
