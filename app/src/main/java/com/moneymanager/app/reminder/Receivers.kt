package com.moneymanager.app.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moneymanager.app.data.Db

/** Fired daily by AlarmManager. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val app = ctx.applicationContext
        val pending = goAsync()
        Thread {
            try {
                ReminderEngine.runDue(app)
                runCatching { com.moneymanager.app.online.UpdateCheck.maybeCheck(app) }
                runCatching { com.moneymanager.app.data.AutoBackup.runIfDue(app, daily = true) }
            } finally {
                ReminderScheduler.schedule(app) // tomorrow
                pending.finish()
            }
        }.start()
    }
}

/** Alarms are cleared on reboot: schedule again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ReminderScheduler.schedule(ctx)
            com.moneymanager.app.sms.NotificationReader.rebind(ctx)
        }
    }
}

/** "Mark repayment" button on the money-received notification. */
class LoanActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != ACTION_REPAY) return
        val loanId = intent.getLongExtra(EXTRA_LOAN, -1)
        val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0)
        val txnId = intent.getLongExtra(EXTRA_TXN, -1).takeIf { it >= 0 }
        val notifId = intent.getIntExtra(EXTRA_NOTIF, 0)
        if (loanId >= 0 && amount > 0) Db.get(ctx).addRepayment(loanId, amount, txnId)
        ctx.getSystemService(NotificationManager::class.java)?.cancel(notifId)
    }

    companion object {
        const val ACTION_REPAY = "com.moneymanager.app.REPAY"
        const val EXTRA_LOAN = "loan"
        const val EXTRA_AMOUNT = "amount"
        const val EXTRA_TXN = "txn"
        const val EXTRA_NOTIF = "notif"
    }
}

/** Buttons on notices about money I borrowed: Paid (records a payment back) and Later (3 days). */
class DebtActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val loanId = intent.getLongExtra(EXTRA_LOAN, -1)
        val notifId = intent.getIntExtra(EXTRA_NOTIF, 0)
        val db = Db.get(ctx)
        val loan = db.getLoan(loanId)
        if (loan != null && loan.isBorrowed) when (intent.action) {
            ACTION_PAID -> {
                val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0).takeIf { it > 0 } ?: loan.remaining
                val txnId = intent.getLongExtra(EXTRA_TXN, -1).takeIf { it >= 0 }
                if (!loan.isPaid) db.addRepayment(loan.id, amount.coerceAtMost(loan.remaining), txnId)
            }
            ACTION_LATER -> db.setSnooze(loan.id, System.currentTimeMillis() + LATER_MS)
        }
        ctx.getSystemService(NotificationManager::class.java)?.cancel(notifId)
    }

    companion object {
        const val ACTION_PAID = "com.moneymanager.app.DEBT_PAID"
        const val ACTION_LATER = "com.moneymanager.app.DEBT_LATER"
        const val EXTRA_LOAN = "loan"
        const val EXTRA_AMOUNT = "amount"
        const val EXTRA_TXN = "txn"
        const val EXTRA_NOTIF = "notif"
        /** "Later" silences a debt's "you can pay back" notice for 3 days. */
        const val LATER_MS = 3 * 86_400_000L
    }
}
