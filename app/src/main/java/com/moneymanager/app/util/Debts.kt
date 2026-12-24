package com.moneymanager.app.util

import android.content.Context
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Loan
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.ui.Notifier

/** Android glue for [DebtCheck]: which borrowed debts the chosen accounts can pay back now. */
object Debts {

    /** Money free for debts now (chosen accounts minus the cushion). */
    fun available(ctx: Context): Double {
        val db = Db.get(ctx)
        val funds = db.accountSummaries(includeHidden = true).map {
            DebtCheck.Fund(it.balance, it.account.forDebts, it.account.hidden)
        }
        return DebtCheck.available(funds, Prefs.debtCushion(ctx))
    }

    /**
     * Debts that can be paid back now. With [fresh] only those not yet noticed today (for a notice or the
     * pop-up); without, every affordable one (for the banner and the badge).
     */
    fun affordable(ctx: Context, fresh: Boolean): List<Loan> {
        val open = Db.get(ctx).listLoans(Loan.BORROWED).filter { !it.isPaid }
        if (open.isEmpty()) return emptyList()
        val debts = open.map {
            DebtCheck.Debt(it.id, it.remaining, it.dueDay, it.snoozeUntil, if (fresh) it.lastNoticeDay else null, it.selfRemind)
        }
        val ids = DebtCheck.affordable(debts, available(ctx), today(), System.currentTimeMillis())
        val byId = open.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    /** Posts "you can pay back" for each fresh affordable debt (once a day each). Background thread. */
    fun notifyAffordable(ctx: Context) {
        val db = Db.get(ctx)
        for (loan in affordable(ctx, fresh = true)) {
            Notifier.canPayBack(ctx, loan)
            db.markNoticed(loan.id, today())
        }
    }
}
