package com.moneymanager.app.sms

import android.content.Context
import android.provider.Telephony

/** Reads past SMS from the inbox so history fills in on first run. Call from a background thread. */
object InboxImporter {

    /**
     * Picks up SMS that arrived since the last look, in case the phone did not deliver them to the app
     * (some phones, Infinix and Xiaomi among them, block apps in the background). Only newer messages are
     * read, so Review items the person dismissed do not come back. Returns how many were added; when
     * it is above 0 outside the one-time re-read, the phone is keeping SMS from the app ([missed]).
     */
    /** Raise when the parser learns formats it used to miss, to re-read the last two weeks once. */
    private const val CATCH_UP_VERSION = 1

    fun catchUp(ctx: Context): Int {
        val now = System.currentTimeMillis()
        val last = com.moneymanager.app.data.Prefs.lastCatchUp(ctx)
        if (now - last < 30_000L) return 0
        com.moneymanager.app.data.Prefs.setLastCatchUp(ctx, now)
        // After an update that reads more formats, look back further once (CATCH_UP_VERSION).
        val again = com.moneymanager.app.data.Prefs.catchUpVersion(ctx) < CATCH_UP_VERSION
        if (again) com.moneymanager.app.data.Prefs.setCatchUpVersion(ctx, CATCH_UP_VERSION)
        val since = if (last == 0L || again) now - 14 * 86_400_000L else last - 60_000L
        val n = import(ctx, sinceTs = since)
        missed = if (last == 0L || again) 0 else n
        return n
    }

    /** SMS the last [catchUp] found that the app should have received on its own. */
    @Volatile var missed = 0
        private set

    fun import(ctx: Context, days: Int = 180, sinceTs: Long? = null): Int {
        val since = sinceTs ?: (System.currentTimeMillis() - days * 86_400_000L)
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
        // Already-saved SMS from tracked senders that belong in another account (CellFin vs the bank).
        com.moneymanager.app.data.Db.get(ctx).refileTracked(trusted)
        return added
    }
}
