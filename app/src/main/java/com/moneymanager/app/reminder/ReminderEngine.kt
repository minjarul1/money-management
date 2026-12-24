package com.moneymanager.app.reminder

import android.content.Context
import com.moneymanager.app.R
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Loan
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.data.ReminderPlan
import com.moneymanager.app.sms.SmsSender
import com.moneymanager.app.ui.Notifier
import com.moneymanager.app.util.Debts
import com.moneymanager.app.util.Lang
import com.moneymanager.app.util.LoanRules
import com.moneymanager.app.util.ReminderTime
import com.moneymanager.app.util.SadaqahMath
import com.moneymanager.app.util.today
import java.time.LocalTime

object ReminderEngine {

    /**
     * Which day gets a reminder (pure, unit-tested). Days are epoch days.
     * - [ReminderPlan.beforeDays] days before the due date (0 = no early reminder) and on the due day
     * - once late: as soon as possible, then every [ReminderPlan.everyDays] days (0 = never),
     *   stopping after [ReminderPlan.maxLate] late reminders (0 = until paid)
     * - never more than once per day
     */
    fun shouldRemind(
        today: Long, dueDay: Long, lastReminderDay: Long?,
        plan: ReminderPlan = ReminderPlan(), lateSent: Int = 0,
    ): Boolean {
        if (lastReminderDay == today) return false
        val daysLeft = dueDay - today
        return when {
            daysLeft == 0L -> true
            daysLeft > 0 -> plan.beforeDays > 0 && daysLeft == plan.beforeDays.toLong()
            else -> {
                if (plan.everyDays <= 0) return false
                if (plan.maxLate > 0 && lateSent >= plan.maxLate) return false
                lastReminderDay == null || lastReminderDay < dueDay || today - lastReminderDay >= plan.everyDays
            }
        }
    }

    /** The time of day this loan's reminders go out. */
    fun remindMinutes(ctx: Context, loan: Loan): Int = ReminderTime.clamp(loan.plan.minutes ?: Prefs.reminderMinutes(ctx))

    /** Sends one reminder SMS for [loan] and logs it (status is updated when the phone reports back). */
    fun sendSms(ctx: Context, loan: Loan, text: String): Boolean {
        if (loan.isBorrowed) return false // never text a lender from the app
        val db = Db.get(ctx)
        val logId = db.logReminder(loan.id, "sms", Db.STATUS_SENDING, text)
        val ok = SmsSender.send(ctx, loan.phone, text, logId)
        if (ok) {
            db.markReminded(loan.id, today())
            if (loan.dueDay < today()) db.countLateReminder(loan.id)
        } else {
            db.updateReminderStatus(logId, Db.STATUS_FAILED)
        }
        return ok
    }

    /**
     * Sends the reminders whose time has come today. With [ignoreTime] (the "send now" button) every
     * reminder due today goes at once. Returns how many SMS were sent. Call from a background thread.
     */
    fun runDue(ctx: Context, ignoreTime: Boolean = false): Int {
        val db = Db.get(ctx)
        val day = today()
        val now = LocalTime.now().let { it.hour * 60 + it.minute }
        val sentTo = mutableListOf<String>()
        // Only money lent: a borrowed debt never texts the lender (LoanRules, tested).
        for (loan in LoanRules.smsTargets(db.listLoans())) {
            if (!ignoreTime && now < remindMinutes(ctx, loan)) continue
            if (!shouldRemind(day, loan.dueDay, loan.lastReminderDay, loan.plan, loan.overdueSent)) continue
            if (sendSms(ctx, loan, Prefs.reminderText(ctx, loan))) sentTo += loan.name
        }
        if (sentTo.isNotEmpty()) {
            val res = Lang.wrap(ctx)
            Notifier.info(ctx, 2001, res.getString(R.string.notif_reminders_sent, sentTo.size), sentTo.joinToString(", "))
        }
        remindMeAboutDebts(ctx, ignoreTime)
        remindSadaqahIntentions(ctx)
        return sentTo.size
    }

    /** Fridays, at most once a week: a gentle word about sadaqah the person intended to give. */
    private fun remindSadaqahIntentions(ctx: Context) {
        val open = Db.get(ctx).listSadaqah().count { !it.isGiven }
        val date = java.time.LocalDate.now()
        if (!SadaqahMath.intentionReminderDue(date, Prefs.sadaqahRemindedDay(ctx), open)) return
        Notifier.sadaqahIntention(ctx, open)
        Prefs.setSadaqahRemindedDay(ctx, date.toEpochDay())
    }

    /**
     * Money I borrowed: a notification to me (never an SMS to the lender) on the plan's days around the
     * due date, then "you can pay back" for debts the chosen accounts can pay. One notice per debt per day.
     */
    private fun remindMeAboutDebts(ctx: Context, ignoreTime: Boolean) {
        val db = Db.get(ctx)
        val day = today()
        val now = LocalTime.now().let { it.hour * 60 + it.minute }
        for (loan in selfReminded(db.listLoans(Loan.BORROWED))) {
            if (!ignoreTime && now < remindMinutes(ctx, loan)) continue
            if (!shouldRemind(day, loan.dueDay, loan.lastNoticeDay, loan.plan, loan.overdueSent)) continue
            Notifier.debtDue(ctx, loan, loan.dueDay - day)
            db.markNoticed(loan.id, day)
            if (loan.dueDay < day) db.countLateReminder(loan.id)
        }
        Debts.notifyAffordable(ctx)
    }

    /** Open borrowed debts with "remind me" on and a due date. */
    private fun selfReminded(loans: List<Loan>) = loans.filter { it.isBorrowed && it.selfRemind && !it.isPaid && it.hasDueDate }

    /** Reminder times (minutes) of loans that may still get reminders, for the scheduler. */
    fun activeTimes(ctx: Context): List<Int> =
        Db.get(ctx).listLoans().let { all -> (LoanRules.smsTargets(all) + selfReminded(all)).map { remindMinutes(ctx, it) } }
}
