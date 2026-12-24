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
    /** A tappable notice. [info] = a helpful hint (violet) rather than a warning. */
    /** A tappable notice; [action] (if set) runs on tap instead of the default for its kind. */
    class Notice(val text: String, val gaps: List<BalanceGap>, val info: Boolean = false, val action: (() -> Unit)? = null) : Row(4)
    class Spending(val data: List<Pair<String, Double>>) : Row(5)
    class Wallets(val wallets: List<Wallet>, val selected: Long?, val total: Double) : Row(6)
}

/** One wallet folder: its latest balance (from SMS) and its last three transactions as papers. */
data class Wallet(val id: Long, val name: String, val kind: String, val balance: Double, val recent: List<Txn>)

private const val ADD_TAG = "add_account"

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
    override fun getViewTypeCount() = 7
    override fun getItemViewType(position: Int) = rows[position].type
    override fun isEnabled(position: Int) =
        rows[position] !is Row.Day && rows[position] !is Row.Spending && rows[position] !is Row.Wallets

    /** A wallet folder was opened (source) or closed (null). */
    var onWallet: ((Long?) -> Unit)? = null
    /** "Open" an account's own screen, and the "Add account" tile. */
    var onAccountOpen: ((Long) -> Unit)? = null
    var onAccountAdd: (() -> Unit)? = null
    /** A paper (one of the last three transactions) in an open folder was tapped. */
    var onWalletPaper: ((Txn) -> Unit)? = null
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
            is Row.Wallets -> R.layout.row_wallets
        }
        val v = convertView ?: inflater.inflate(layout, parent, false)
        when (row) {
            is Row.Day -> bindDay(v, row)
            is Row.TxnRow -> bindTxn(v, row)
            is Row.LoanRow -> bindLoan(v, row.loan)
            is Row.UnknownRow -> bindUnknown(v, row.sms)
            is Row.Notice -> {
                v.findViewById<TextView>(R.id.noticeText).text = row.text
                v.findViewById<View>(R.id.noticeBox).backgroundTintList =
                    android.content.res.ColorStateList.valueOf(ctx.getColor(if (row.info) R.color.primary_tint else R.color.marigold_tint))
                v.findViewById<android.widget.ImageView>(R.id.noticeIcon).apply {
                    setImageResource(if (row.info) R.drawable.ic_inbox else R.drawable.ic_warning)
                    imageTintList = android.content.res.ColorStateList.valueOf(ctx.getColor(if (row.info) R.color.primary else R.color.marigold))
                }
            }
            is Row.Spending -> bindSpending(v.findViewById(R.id.spendRows) as LinearLayout, row.data, animateBars)
            is Row.Wallets -> bindWallets(v, row)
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

    private fun bindWallets(v: View, r: Row.Wallets) {
        val selected = r.wallets.firstOrNull { it.id == r.selected }
        v.findViewById<TextView>(R.id.walletTotal).text =
            ctx.getString(R.string.acc_total, (if (r.total < 0) "−" else "") + Ui.moneyShort(kotlin.math.abs(r.total)))
        v.findViewById<TextView>(R.id.walletHint).text =
            selected?.let { ctx.getString(R.string.wallets_showing, it.name) } ?: ctx.getString(R.string.wallets_hint)
        v.findViewById<TextView>(R.id.walletOpen).apply {
            visibility = if (selected != null) View.VISIBLE else View.GONE
            text = selected?.let { ctx.getString(R.string.acc_open, it.name) }
            setOnClickListener { selected?.let { onAccountOpen?.invoke(it.id) } }
        }
        val row = v.findViewById<LinearLayout>(R.id.walletRow)
        // Folders are reused (so opening one animates); the "Add account" tile is always last.
        row.findViewWithTag<View>(ADD_TAG)?.let { row.removeView(it) }
        while (row.childCount > r.wallets.size) row.removeViewAt(row.childCount - 1)
        while (row.childCount < r.wallets.size) row.addView(inflater.inflate(R.layout.item_wallet, row, false))
        r.wallets.forEachIndexed { i, w ->
            val item = row.getChildAt(i)
            val folder = item.findViewById<FolderView>(R.id.walletFolder)
            folder.scale = 0.62f
            folder.color = AccountForms.kindColor(ctx, w.kind)
            folder.label = w.name
            folder.contentDescription = w.name
            folder.papers = w.recent.map { t ->
                FolderView.Paper(
                    (if (t.direction > 0) "+" else "−") + Ui.moneyShort(t.amount),
                    t.counterparty ?: Ui.typeLabel(ctx, t.type),
                    ctx.getColor(if (t.direction > 0) R.color.money_in else R.color.money_out),
                )
            }
            val open = w.id == r.selected
            folder.setOpen(open, animate = folder.isOpen != open && folder.isAttachedToWindow)
            folder.onToggle = { o -> onWallet?.invoke(if (o) w.id else null) }
            folder.onPaperClick = { idx -> w.recent.getOrNull(idx)?.let { onWalletPaper?.invoke(it) } }
            item.findViewById<TextView>(R.id.walletName).text = w.name
            item.findViewById<TextView>(R.id.walletBalance).text = (if (w.balance < 0) "−" else "") + Ui.money(kotlin.math.abs(w.balance))
            item.findViewById<TextView>(R.id.walletName).setOnClickListener { onAccountOpen?.invoke(w.id) }
            item.findViewById<TextView>(R.id.walletBalance).setOnClickListener { onAccountOpen?.invoke(w.id) }
        }
        val add = inflater.inflate(R.layout.item_wallet_add, row, false)
        add.tag = ADD_TAG
        add.setOnClickListener { onAccountAdd?.invoke() }
        row.addView(add)
    }

    private fun bindUnknown(v: View, u: UnknownSms) {
        v.findViewById<TextView>(R.id.sender).text = u.sender
        v.findViewById<TextView>(R.id.time).text = timeString(u.ts)
        v.findViewById<TextView>(R.id.body).text = u.body
    }
}
