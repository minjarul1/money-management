package com.moneymanager.app.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.AccountSummary
import com.moneymanager.app.data.Db
import com.moneymanager.app.util.epochDayOf
import kotlin.math.abs

/** One account (bKash, a bank account, cash…): balance, this month, spending by category, transactions. */
class AccountActivity : BaseActivity() {

    private lateinit var db: Db
    private lateinit var adapter: RowAdapter
    private var accountId = 0L
    private var summary: AccountSummary? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_account)
        db = Db.get(this)
        accountId = intent.getLongExtra(EXTRA_ID, 0)
        val list = findViewById<ListView>(R.id.accList)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), list)
        adapter = RowAdapter(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ ->
            val row = adapter.getItem(pos)
            if (row is Row.TxnRow) Forms.txnDetail(this, row.txn, row.loanName) { load() }
        }
        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.accAddTxn).setOnClickListener { Forms.newTxn(this, null, null, accountId) { load() } }
        findViewById<View>(R.id.accSetBalance).setOnClickListener { summary?.let { AccountForms.setBalance(this, it) { load() } } }
        findViewById<ImageButton>(R.id.accEdit).setOnClickListener { v -> menu(v) }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        val account = db.getAccount(accountId) ?: run { finish(); return }
        val s = db.accountSummary(account)
        val first = summary == null
        summary = s

        findViewById<TextView>(R.id.accTitle).text = AccountForms.title(account)
        findViewById<TextView>(R.id.accLabel).text = getString(R.string.acc_balance_label, AccountForms.kindLabel(this, account.kind))
        val bal = findViewById<TextView>(R.id.accBalance)
        val fmt: (Double) -> String = { v -> (if (v < 0) "−" else "") + Ui.money(abs(v)) }
        if (first) Motion.countUp(bal, s.balance, fmt) else bal.text = fmt(s.balance)
        findViewById<TextView>(R.id.accIn).text = getString(R.string.acc_month_in, Ui.moneyShort(s.monthIn))
        findViewById<TextView>(R.id.accOut).text = getString(R.string.acc_month_out, Ui.moneyShort(s.monthOut))
        tintHero(AccountForms.kindColor(this, account.kind))

        val txns = db.listTxnsForAccount(accountId)
        val loanNames = db.listLoans().associate { it.id to it.name }
        val rows = mutableListOf<Row>()
        db.monthSpendingByCategory(accountId).takeIf { it.isNotEmpty() }?.let { rows += Row.Spending(it) }
        var lastDay = Long.MIN_VALUE
        val byDay = txns.groupBy { epochDayOf(it.ts) }
        for (t in txns) {
            val day = epochDayOf(t.ts)
            if (day != lastDay) {
                lastDay = day
                val net = byDay.getValue(day).sumOf { if (it.direction > 0) it.amount else -(it.amount + it.fee) }
                rows += Row.Day(dayString(day), (if (net < 0) "−" else "+") + Ui.money(abs(net)))
            }
            rows += Row.TxnRow(t, t.loanId?.let { loanNames[it] })
        }
        adapter.animateBars = first
        adapter.submit(rows)
        findViewById<View>(R.id.accEmpty).visibility = if (txns.isEmpty()) View.VISIBLE else View.GONE
        findViewById<View>(R.id.accList).visibility = if (txns.isEmpty()) View.GONE else View.VISIBLE
    }

    /** The folder card takes the account's colour (bKash pink, bank blue…). */
    private fun tintHero(color: Int) {
        val hero = findViewById<View>(R.id.accHero)
        val bg = (hero.background.mutate() as? LayerDrawable) ?: return
        val back = FolderView.darken(color, 0.12f)
        for (i in 0 until bg.numberOfLayers) {
            val layer = bg.getDrawable(i)
            when (i) {
                0, 1 -> layer.setTintList(ColorStateList.valueOf(back))
                bg.numberOfLayers - 1 -> layer.setTintList(ColorStateList.valueOf(color))
            }
        }
    }

    private fun dayString(day: Long): String = com.moneymanager.app.util.dayString(day)

    private fun menu(anchor: View) {
        val pop = PopupMenu(this, anchor)
        pop.menu.add(0, 1, 0, R.string.acc_edit_title)
        pop.menu.add(0, 2, 1, R.string.acc_delete)
        pop.setOnMenuItemClickListener { item ->
            val account = db.getAccount(accountId) ?: return@setOnMenuItemClickListener true
            when (item.itemId) {
                1 -> AccountForms.edit(this, account) { load() }
                2 -> delete()
            }
            true
        }
        pop.show()
    }

    /** Hand-entered transactions go with the account; SMS ones move to another account you pick. */
    private fun delete() {
        val account = db.getAccount(accountId) ?: return
        val others = db.listAccounts().filter { it.id != accountId }
        confirm(getString(R.string.acc_delete_confirm, account.name), getString(R.string.delete)) {
            if (others.isEmpty() || db.listTxnsForAccount(accountId).none { !it.isManual }) {
                db.deleteAccount(accountId, null); finish(); return@confirm
            }
            AlertDialog.Builder(this)
                .setTitle(R.string.acc_delete_move_to)
                .setItems(others.map { AccountForms.title(it) }.toTypedArray()) { _, i ->
                    db.deleteAccount(accountId, others[i].id)
                    toast(getString(R.string.acc_deleted, account.name))
                    finish()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        fun open(ctx: Context, id: Long) = ctx.startActivity(Intent(ctx, AccountActivity::class.java).putExtra(EXTRA_ID, id))
    }
}
