package com.moneymanager.app.sms

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import com.moneymanager.app.data.Prefs

/** Sends SMS from the SIM chosen in Settings (or the phone's default SIM). */
object SmsSender {

    /**
     * Returns false if the SMS could not be handed to the phone. When [logId] is given,
     * [SmsStatusReceiver] later records "sent"/"delivered"/"failed" in reminder_log.
     */
    fun send(ctx: Context, phone: String, text: String, logId: Long? = null, subId: Int = Prefs.simId(ctx)): Boolean {
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return false
        if (phone.isBlank() || text.isBlank()) return false
        // A SIM that was removed falls back to the phone's default SIM.
        if (subId >= 0 && Sims.canList(ctx) && Sims.list(ctx).none { it.subId == subId }) {
            return send(ctx, phone, text, logId, -1)
        }
        return try {
            val sm = manager(ctx, subId)
            val parts = sm.divideMessage(text)
            val sent = logId?.let { status(ctx, it, SmsStatusReceiver.ACTION_SENT) }
            val delivered = logId?.let { status(ctx, it, SmsStatusReceiver.ACTION_DELIVERED) }
            if (parts.size > 1) {
                // Only the last part reports, so "delivered" means the whole message arrived.
                val sentList = sent?.let { pi -> ArrayList(parts.indices.map { i -> if (i == parts.lastIndex) pi else null }) }
                val delList = delivered?.let { pi -> ArrayList(parts.indices.map { i -> if (i == parts.lastIndex) pi else null }) }
                sm.sendMultipartTextMessage(phone, null, parts, sentList, delList)
            } else {
                sm.sendTextMessage(phone, null, text, sent, delivered)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun manager(ctx: Context, subId: Int): SmsManager {
        val base: SmsManager = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
        if (subId < 0) return base
        return if (Build.VERSION.SDK_INT >= 31) {
            base.createForSubscriptionId(subId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subId)
        }
    }

    private fun status(ctx: Context, logId: Long, action: String): PendingIntent {
        val intent = Intent(ctx, SmsStatusReceiver::class.java)
            .setAction(action)
            .putExtra(SmsStatusReceiver.EXTRA_LOG, logId)
        val code = (logId * 2 + if (action == SmsStatusReceiver.ACTION_SENT) 0 else 1).toInt()
        return PendingIntent.getBroadcast(ctx, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
