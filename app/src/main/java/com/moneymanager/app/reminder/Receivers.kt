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
