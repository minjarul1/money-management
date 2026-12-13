package com.moneymanager.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Loan
import com.moneymanager.app.sms.TxnType
import com.moneymanager.app.util.Categories
import com.moneymanager.app.util.tk
import com.moneymanager.app.util.tkShort
import com.moneymanager.app.util.today

/** Small presentation helpers shared by the screens. */
object Ui {
    const val TAKA = "৳"

    fun money(amount: Double) = "$TAKA ${amount.tk()}"
    fun moneyShort(amount: Double) = "$TAKA ${amount.tkShort()}"

    /** Whole taka, for big animated headline numbers (no jumping decimals while counting). */
    fun moneyShortRounded(amount: Double) = "$TAKA " + String.format(java.util.Locale.US, "%,.0f", amount)

    /** "+৳ 500.00" / "−৳ 300.00" */
    fun signed(amount: Double, direction: Int) = (if (direction > 0) "+" else "−") + money(amount)

    fun color(ctx: Context, res: Int) = ctx.getColor(res)

    fun sourceColor(ctx: Context, source: String): Int = ctx.getColor(
        when (source.lowercase()) {
            "bkash" -> R.color.src_bkash
            "nagad" -> R.color.src_nagad
            "rocket" -> R.color.src_rocket
            "upay" -> R.color.src_upay
            "cash" -> R.color.src_cash
            else -> R.color.src_bank
        }
    )

    fun sourceLetter(source: String) = source.trim().firstOrNull()?.uppercase() ?: "?"

    fun typeLabel(ctx: Context, type: String): String {
        val res = when (runCatching { TxnType.valueOf(type) }.getOrNull()) {
            TxnType.RECEIVED -> R.string.type_received
            TxnType.CASH_IN -> R.string.type_cash_in
            TxnType.ADD_MONEY -> R.string.type_add_money
            TxnType.CREDIT -> R.string.type_credit
            TxnType.SEND -> R.string.type_send
            TxnType.CASH_OUT -> R.string.type_cash_out
            TxnType.PAYMENT -> R.string.type_payment
            TxnType.RECHARGE -> R.string.type_recharge
            TxnType.BILL -> R.string.type_bill
            TxnType.DEBIT -> R.string.type_debit
            null -> return type
        }
        return ctx.getString(res)
    }

    fun categoryLabels(ctx: Context): Array<String> = ctx.resources.getStringArray(R.array.category_labels)

    fun categoryLabel(ctx: Context, key: String?): String = categoryLabels(ctx)[Categories.indexOf(key)]

    fun tint(view: TextView, bg: Int, fg: Int) {
        view.backgroundTintList = ColorStateList.valueOf(view.context.getColor(bg))
        view.setTextColor(view.context.getColor(fg))
    }

    fun spinner(spinner: Spinner, items: List<String>, selected: Int = 0) {
        val adapter = ArrayAdapter(spinner.context, R.layout.item_spinner, items)
        adapter.setDropDownViewResource(R.layout.item_spinner_drop)
        spinner.adapter = adapter
        if (selected in items.indices) spinner.setSelection(selected)
    }

    /** Loan state for labels and colours. */
    enum class LoanState { PAID, OVERDUE, DUE_TODAY, SOON, LATER }

    fun loanState(l: Loan): LoanState {
        if (l.isPaid) return LoanState.PAID
        val days = l.dueDay - today()
        return when {
            days < 0 -> LoanState.OVERDUE
            days == 0L -> LoanState.DUE_TODAY
            days <= 3 -> LoanState.SOON
            else -> LoanState.LATER
        }
    }

    fun loanStatus(ctx: Context, l: Loan): String {
        val days = l.dueDay - today()
        return when (loanState(l)) {
            LoanState.PAID -> ctx.getString(R.string.status_paid)
            LoanState.OVERDUE -> ctx.resources.getQuantityString(R.plurals.status_overdue, (-days).toInt(), -days)
            LoanState.DUE_TODAY -> ctx.getString(R.string.status_due_today)
            else -> ctx.resources.getQuantityString(R.plurals.status_due_in, days.toInt(), days)
        }
    }

    fun loanStatusColor(l: Loan): Int = when (loanState(l)) {
        LoanState.PAID -> R.color.money_in
        LoanState.OVERDUE -> R.color.money_out
        LoanState.DUE_TODAY, LoanState.SOON -> R.color.due_text
        LoanState.LATER -> R.color.text_soft
    }

    fun parseAmount(s: CharSequence?): Double? =
        s?.toString()?.replace(",", "")?.replace(TAKA, "")?.trim()?.toDoubleOrNull()?.takeIf { it > 0 }
}
