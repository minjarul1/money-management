package com.moneymanager.app.sms

import android.content.Context
import com.moneymanager.app.data.Db
import com.moneymanager.app.ui.Notifier

/** One entry point for every SMS: parse → save → (maybe) suggest a loan repayment. */
object SmsIngest {

    /** Returns true if a new transaction was saved. */
    fun ingest(ctx: Context, sender: String, body: String, ts: Long, notify: Boolean, trusted: Map<String, String>? = null): Boolean {
        val db = Db.get(ctx)
        val mine = trusted ?: db.trusted()
        val parsed = SmsParser.parse(sender, body, mine)
        if (parsed == null) {
            // A trusted money sender, but we could not read it: keep it for the Review tab.
            // Also a bank message from an ordinary number the person has not tracked (Islami Bank and
            // CellFin send from one): not trusted as a transaction, but kept in Review so it is not lost.
            val known = SmsParser.sourceOf(sender, body, mine) != null ||
                (Banks.isMobileNumber(sender) && (Banks.findInText(body) != null || SmsParser.walletHeader(body) != null))
            if (known && SmsParser.hasAmount(body) && !SmsParser.isNoise(body)) {
                db.insertUnknown(sender, body, ts)
                // A bank writing from a number nobody tracks yet: offer a one-tap Track, once per sender.
                if (Banks.isMobileNumber(sender) && Banks.key(sender) !in mine) {
                    Banks.bankNameInText(body)?.let { Notifier.askTrack(ctx, sender, it) }
                }
            }
            return false
        }
        val id = db.insertTxn(parsed, sender, body, ts)
        if (id < 0) return false

        val from = parsed.counterparty
        if (notify && parsed.type.direction > 0 && from != null) {
            db.findOpenLoanByPhone(from)?.let { loan -> Notifier.repaymentSuggestion(ctx, loan, parsed.amount, id) }
        }
        return true
    }
}
