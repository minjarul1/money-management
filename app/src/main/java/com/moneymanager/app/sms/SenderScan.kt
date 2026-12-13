package com.moneymanager.app.sms

import android.content.Context
import android.provider.Telephony

/**
 * Finds money messages the app is not reading: SMS that mention an amount but come from a sender that
 * is neither built in nor tracked. Shown on the "Find bank SMS" screen so the person can check them and
 * choose to track a sender. Reads the inbox only; nothing is saved. Call from a background thread.
 */
object SenderScan {

    data class Candidate(
        val sender: String,
        val key: String,
        val count: Int,
        val lastTs: Long,
        val lastBody: String,
        val bank: Bank?,
        val mobile: Boolean,
        /** A bank named inside the message text (banks that send from phone numbers). */
        val named: Bank?,
        val telco: Boolean,
    ) {
        /** Bank-like messages first, phone-company offers last. */
        val score: Int get() = when {
            bank != null && !telco -> 0
            named != null -> 1
            BANK_WORDS.containsMatchIn(lastBody) && !telco -> 2
            telco -> 4
            else -> 3
        }
    }

    private val BANK_WORDS = Regex("""\b(?:A/?C|account|credited|debited|deposit|withdraw\w*)\b""", RegexOption.IGNORE_CASE)

    fun scan(ctx: Context, trusted: Map<String, String>, days: Int = 180): List<Candidate> {
        val since = System.currentTimeMillis() - days * 86_400_000L
        data class Acc(var sender: String, var count: Int, var lastTs: Long, var lastBody: String)
        val groups = LinkedHashMap<String, Acc>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} DESC",
            )?.use { c ->
                val a = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val b = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val d = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (c.moveToNext()) {
                    val sender = c.getString(a) ?: continue
                    val body = c.getString(b) ?: continue
                    if (SmsParser.sourceOf(sender, body, trusted) != null) continue // already read (or in Review)
                    if (!SmsParser.hasAmount(body) || SmsParser.isNoise(body)) continue
                    val key = Banks.key(sender).ifEmpty { continue }
                    val g = groups.getOrPut(key) { Acc(sender, 0, c.getLong(d), body) }
                    g.count++
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        return groups.map { (key, g) ->
            Candidate(g.sender.trim(), key, g.count, g.lastTs, g.lastBody, Banks.find(g.sender), Banks.isMobileNumber(g.sender),
                Banks.findInText(g.lastBody), Banks.isTelco(g.sender))
        }.sortedWith(compareBy<Candidate> { it.score }.thenByDescending { it.lastTs })
    }
}
