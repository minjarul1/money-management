package com.moneymanager.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/** Receives every incoming SMS (multi-part messages are joined). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return
        val sender = parts[0].originatingAddress ?: return
        val body = parts.joinToString("") { it.messageBody ?: "" }
        val ts = System.currentTimeMillis()
        val app = ctx.applicationContext
        val pending = goAsync()
        Thread {
            try {
                SmsIngest.ingest(app, sender, body, ts, notify = true)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
