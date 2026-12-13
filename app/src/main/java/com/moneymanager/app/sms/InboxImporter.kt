package com.moneymanager.app.sms

import android.content.Context
import android.provider.Telephony

/** Reads past SMS from the inbox so history fills in on first run. Call from a background thread. */
object InboxImporter {
    fun import(ctx: Context, days: Int = 180): Int {
        val since = System.currentTimeMillis() - days * 86_400_000L
        var added = 0
        val trusted = com.moneymanager.app.data.Db.get(ctx).trusted()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} >= ?",
                arrayOf(since.toString()),
                "${Telephony.Sms.DATE} ASC",
            )?.use { c ->
                val a = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val b = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val d = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (c.moveToNext()) {
                    val sender = c.getString(a) ?: continue
                    val body = c.getString(b) ?: continue
                    if (SmsIngest.ingest(ctx, sender, body, c.getLong(d), notify = false, trusted = trusted)) added++
                }
            }
        } catch (e: SecurityException) {
            return added // READ_SMS not granted
        }
        return added
    }
}
