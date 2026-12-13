package com.moneymanager.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Loan
import com.moneymanager.app.data.Txn
import com.moneymanager.app.data.UnknownSms
import com.moneymanager.app.util.BalanceGap
import com.moneymanager.app.util.clockString
import com.moneymanager.app.util.initials
import com.moneymanager.app.util.timeString

/** Everything a main-screen list can show. */
sealed class Row(val type: Int) {
    class Day(val label: String, val net: String) : Row(0)
    class TxnRow(val txn: Txn, val loanName: String?) : Row(1)
    class LoanRow(val loan: Loan) : Row(2)
    class UnknownRow(val sms: UnknownSms) : Row(3)
    class Notice(val text: String, val gaps: List<BalanceGap>) : Row(4)
    class Spending(val data: List<Pair<String, Double>>) : Row(5)
}

class RowAdapter(private val ctx: Context) : BaseAdapter() {
    private var rows: List<Row> = emptyList()

    /** Set when a tab opens: progress bars fill up once, not again while scrolling. */
    var animateBars = false
    private val inflater = LayoutInflater.from(ctx)

    fun submit(newRows: List<Row>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getViewTypeCount() = 6
    override fun getItemViewType(position: Int) = rows[position].type
    override fun isEnabled(position: Int) = rows[position] !is Row.Day && rows[position] !is Row.Spending
    override fun areAllItemsEnabled() = false

    override fun notifyDataSetChanged() {
        super.notifyDataSetChanged()
        // Bars animate only for the first layout after a tab opens.
        if (animateBars) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ animateBars = false }, 600)
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = rows[position]
        val layout = when (row) {
            is Row.Day -> R.layout.row_day
            is Row.TxnRow -> R.layout.row_txn
            is Row.LoanRow -> R.layout.row_loan
            is Row.UnknownRow -> R.layout.row_unknown
            is Row.Notice -> R.layout.row_notice
            is Row.Spending -> R.layout.row_spending
        }
        val v = convertView ?: inflater.inflate(layout, parent, false)
        when (row) {
            is Row.Day -> bindDay(v, row)
            is Row.TxnRow -> bindTxn(v, row)
            is Row.LoanRow -> bindLoan(v, row.loan)
            is Row.UnknownRow -> bindUnknown(v, row.sms)
            is Row.Notice -> v.findViewById<TextView>(R.id.noticeText).text = row.text
            is Row.Spending -> bindSpending(v.findViewById(R.id.spendRows) as LinearLayout, row.data, animateBars)
        }
        return v
    }

    private fun bindDay(v: View, r: Row.Day) {
        v.findViewById<TextView>(R.id.dayLabel).text = r.label
        v.findViewById<TextView>(R.id.dayNet).text = r.net
    }

    private fun bindTxn(v: View, r: Row.TxnRow) {
        val t = r.txn
        v.findViewById<TextView>(R.id.badge).apply {
            text = Ui.sourceLetter(t.source)
            backgroundTintList = ColorStateList.valueOf(Ui.sourceColor(ctx, t.source))
        }
        val category = Ui.categoryLabel(ctx, t.category)
        v.findViewById<TextView>(R.id.title).text = r.loanName ?: t.counterparty ?: t.note.ifBlank { null } ?: category
        val source = when (t.source) {
            "Cash" -> ctx.getString(R.string.src_cash)
            "Bank" -> ctx.getString(R.string.src_bank)
            else -> t.source
        }
        v.findViewById<TextView>(R.id.sub).text = "$source, ${Ui.typeLabel(ctx, t.type)}, ${clockString(t.ts)}"
        v.findViewById<TextView>(R.id.amount).apply {
            text = Ui.signed(t.amount, t.direction)
            setTextColor(ctx.getColor(if (t.direction > 0) R.color.money_in else R.color.money_out))
        }
        val tag = v.findViewById<TextView>(R.id.tag)
        if (r.loanName != null) {
            tag.text = ctx.getString(R.string.tag_repayment)
            Ui.tint(tag, R.color.in_tint, R.color.money_in)
        } else {
            tag.text = category
            Ui.tint(tag, R.color.primary_tint, R.color.text_soft)
        }
    }

    private fun bindLoan(v: View, l: Loan) {
        v.findViewById<TextView>(R.id.avatar).text = initials(l.name)
        v.findViewById<TextView>(R.id.name).text = l.name
        v.findViewById<TextView>(R.id.status).apply {
            text = Ui.loanStatus(ctx, l)
            setTextColor(ctx.getColor(Ui.loanStatusColor(l)))
        }
        v.findViewById<TextView>(R.id.remaining).apply {
            text = Ui.money(if (l.isPaid) l.amount else l.remaining)
            alpha = if (l.isPaid) 0.55f else 1f
        }
        v.findViewById<TextView>(R.id.total).text =
            if (l.isPaid) ctx.getString(R.string.loan_settled) else ctx.getString(R.string.loan_of_total, Ui.money(l.amount))
        val value = if (l.amount <= 0) 0 else ((l.paid / l.amount) * 1000).toInt().coerceIn(0, 1000)
        val bar = v.findViewById<ProgressBar>(R.id.progress)
        if (animateBars) Motion.fill(bar, value, 250) else bar.progress = value
    }

    private fun bindUnknown(v: View, u: UnknownSms) {
        v.findViewById<TextView>(R.id.sender).text = u.sender
        v.findViewById<TextView>(R.id.time).text = timeString(u.ts)
        v.findViewById<TextView>(R.id.body).text = u.body
    }
}
