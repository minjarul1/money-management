package com.moneymanager.app.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moneymanager.app.data.Db

/** Records whether a reminder SMS left the phone and whether it was delivered. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val logId = intent.getLongExtra(EXTRA_LOG, -1)
        if (logId < 0) return
        val ok = resultCode == Activity.RESULT_OK
        val status = when (intent.action) {
            ACTION_SENT -> if (ok) Db.STATUS_SENT else Db.STATUS_FAILED
            ACTION_DELIVERED -> Db.STATUS_DELIVERED
            else -> return
        }
        Db.get(ctx).updateReminderStatus(logId, status)
    }

    companion object {
        const val ACTION_SENT = "com.moneymanager.app.SMS_SENT"
        const val ACTION_DELIVERED = "com.moneymanager.app.SMS_DELIVERED"
        const val EXTRA_LOG = "log"
    }
}
