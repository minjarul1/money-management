package com.moneymanager.app.sms

import android.content.Context
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Loan
import com.moneymanager.app.ui.Notifier
import com.moneymanager.app.util.Debts
import com.moneymanager.app.util.LoanRules

/**
 * One entry point for every SMS, and for payment-app notifications ([fromApp], see [NotificationReader]):
 * parse → save → (maybe) suggest a loan repayment.
 */
object SmsIngest {

    /** Returns true if a new transaction was saved. */
    fun ingest(ctx: Context, sender: String, body: String, ts: Long, notify: Boolean, trusted: Map<String, String>? = null,
        fromApp: Boolean = false,
    ): Boolean {
        val db = Db.get(ctx)
        // A notification is saved as "bKash app", so lists show where it came from.
        val saved = if (fromApp) sender + AppNotices.SUFFIX else sender
        val mine = trusted ?: db.trusted()
        val parsed = SmsParser.parse(sender, body, mine)
        if (parsed == null) {
            if (fromApp) {
                // Payment apps also post adverts; only receipt-like ones with an amount go to Review.
                if (SmsParser.hasAmount(body) && SmsParser.looksLikeReceipt(body) && !SmsParser.isNoise(body)) {
                    db.insertUnknown(saved, body, ts)
                }
                return false
            }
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
        // The same payment as an SMS and as an app notification: one has no TrxID to match on, so a twin
        // (same account, amount and direction within 10 minutes, from the other channel) is skipped.
        if (db.hasTwin(parsed, ts, fromApp)) return false
        val id = db.insertTxn(parsed, saved, body, ts)
        if (id < 0) return false

        val from = parsed.counterparty
        if (notify && parsed.type.direction > 0) {
            // Money came from a borrower: offer "mark repayment" (lent only, see LoanRules).
            if (from != null) LoanRules.incomingMatch(db.listLoans(Loan.LENT), from)?.let { loan ->
                Notifier.repaymentSuggestion(ctx, loan, parsed.amount, id)
            }
            // More money in the chosen accounts: maybe a debt can be paid back now.
            Debts.notifyAffordable(ctx)
        }
        if (notify && parsed.type.direction < 0 && from != null) {
            // Money sent to someone I owe: offer to count it as paying back.
            LoanRules.outgoingMatch(db.listLoans(Loan.BORROWED), from)?.let { loan ->
                Notifier.countAsPayback(ctx, loan, parsed.amount, id)
            }
        }
        return true
    }
}
