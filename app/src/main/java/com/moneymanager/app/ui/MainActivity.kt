package com.moneymanager.app.ui

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.telephony.SmsMessage
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.sms.InboxImporter
import com.moneymanager.app.sms.NotificationReader
import com.moneymanager.app.online.Online
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Loan
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.util.Debts
import com.moneymanager.app.reminder.ReminderScheduler
import com.moneymanager.app.sms.SmsSender
import com.moneymanager.app.util.BalanceCheck
import com.moneymanager.app.util.BalanceGap
import com.moneymanager.app.util.dayShort
import com.moneymanager.app.util.epochDayOf
import com.moneymanager.app.util.today

class MainActivity : BaseActivity() {

    private enum class Tab { MONEY, LOANS, REVIEW, SEND }

    private class NavItem(val root: View, val badge: TextView)

    private var tab = Tab.MONEY
    /** Loans tab: money I lent or money I borrowed. */
    private var loanKind = Loan.LENT
    /** The "you can pay back" pop-up is shown at most once per app open. */
    private var debtPopupShown = false
    private lateinit var db: Db
    private lateinit var list: ListView
    private lateinit var adapter: RowAdapter
    private lateinit var nav: Map<Tab, NavItem>
    private lateinit var fab: ImageButton
    private lateinit var empty: View
    private lateinit var sendPanel: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Online.gate(this)) return
        setContentView(R.layout.activity_main)
        db = Db.get(this)
        list = findViewById(R.id.list)
        fab = findViewById(R.id.fab)
        empty = findViewById(R.id.empty)
        sendPanel = findViewById(R.id.sendPanel)
        adapter = RowAdapter(this)
        adapter.onWallet = { id -> walletFilter = id; refresh() }
        adapter.onAccountOpen = { id -> AccountActivity.open(this, id) }
        adapter.onAccountAdd = { AccountForms.edit(this, null) { id -> AccountActivity.open(this, id) } }
        adapter.onWalletPaper = { t -> Forms.txnDetail(this, t, t.loanId?.let { db.getLoan(it)?.name }) { refresh() } }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> onRowClick(adapter.getItem(pos)) }

        findViewById<TextView>(R.id.headerTitle).text = getString(R.string.app_name)
        findViewById<ImageButton>(R.id.settingsBtn).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        nav = mapOf(
            Tab.MONEY to navItem(R.id.navMoney, R.drawable.ic_wallet, R.string.tab_txns),
            Tab.LOANS to navItem(R.id.navLoans, R.drawable.ic_people, R.string.tab_loans),
            Tab.REVIEW to navItem(R.id.navReview, R.drawable.ic_inbox, R.string.tab_review),
            Tab.SEND to navItem(R.id.navSend, R.drawable.ic_send, R.string.tab_send),
        )
        nav.forEach { (t, item) -> item.root.setOnClickListener { show(t) } }
        fab.setOnClickListener {
            Motion.spin(fab)
            when (tab) {
                Tab.MONEY -> Forms.newTxn(this, null) { refresh() }
                Tab.LOANS -> Forms.loan(this, null, loanKind) { id -> openLoan(id) }
                else -> Unit
            }
        }
        setupSend()
        loanKind = savedInstanceState?.getString(STATE_LOAN_KIND) ?: intent.getStringExtra(EXTRA_LOAN_KIND) ?: Loan.LENT
        Segs.fill(
            findViewById(R.id.loanKind), listOf(getString(R.string.seg_lent), getString(R.string.seg_borrowed)),
            if (loanKind == Loan.BORROWED) 1 else 0,
        ) { i -> loanKind = if (i == 1) Loan.BORROWED else Loan.LENT; refresh(); Motion.stagger(list) }

        val navBar = findViewById<View>(R.id.nav)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), navBar) { imeOpen ->
            navBar.visibility = if (imeOpen) View.GONE else View.VISIBLE
        }

        Notifier.createChannels(this)
        ReminderScheduler.schedule(this)
        tab = savedInstanceState?.getString(STATE_TAB)?.let { runCatching { Tab.valueOf(it) }.getOrNull() } ?: Tab.MONEY
        if (savedInstanceState == null) askPermissions()
        show(tab, animate = false)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_BACKGROUND, false)) BackgroundSetup.show(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_BACKGROUND, false)) BackgroundSetup.show(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_TAB, tab.name)
        outState.putString(STATE_LOAN_KIND, loanKind)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        Online.onMainResume(this) { refresh() }
        catchUpSms()
        NotificationReader.rebind(this)
        maybeDebtPopup()
        com.moneymanager.app.online.UpdateCheck.maybeCheck(this)
        val app = applicationContext
        Thread { runCatching { com.moneymanager.app.data.AutoBackup.runIfDue(app, daily = false) } }.start()
    }

    /** On app open: "You can pay back Karim ৳5,000" for the first debt not yet noticed today. */
    private fun maybeDebtPopup() {
        if (debtPopupShown) return
        val loan = Debts.affordable(this, fresh = true).firstOrNull() ?: return
        debtPopupShown = true
        db.markNoticed(loan.id, today())
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dlg_can_pay_title, loan.name))
            .setMessage(getString(R.string.dlg_can_pay_text, loan.name, Ui.money(loan.remaining), Ui.money(Debts.available(this))))
            .setPositiveButton(R.string.notif_paid) { _, _ ->
                db.addRepayment(loan.id, loan.remaining, null)
                toast(getString(R.string.repay_saved)); refresh()
            }
            .setNeutralButton(R.string.dlg_pay_part) { _, _ ->
                Forms.amount(this, getString(R.string.debt_pay_title, loan.name), getString(R.string.repay_label), loan.remaining) { amt ->
                    db.addRepayment(loan.id, amt.coerceAtMost(loan.remaining), null)
                    toast(getString(R.string.repay_saved)); refresh()
                }
            }
            .setNegativeButton(R.string.notif_later) { _, _ ->
                db.setSnooze(loan.id, System.currentTimeMillis() + com.moneymanager.app.reminder.DebtActionReceiver.LATER_MS)
            }
            .show()
    }

    private fun openBorrowed() {
        loanKind = Loan.BORROWED
        Segs.fill(findViewById(R.id.loanKind), listOf(getString(R.string.seg_lent), getString(R.string.seg_borrowed)), 1) { i ->
            loanKind = if (i == 1) Loan.BORROWED else Loan.LENT; refresh(); Motion.stagger(list)
        }
        show(Tab.LOANS)
    }

    /** Adds SMS the phone did not hand to the app while it was closed (see InboxImporter.catchUp). */
    private fun catchUpSms() {
        if (!Prefs.imported(this) || !has(Manifest.permission.READ_SMS)) return
        val app = applicationContext
        Thread {
            val n = InboxImporter.catchUp(app)
            Notifier.maybeAskBackground(app, InboxImporter.missed)
            if (n > 0) runOnUiThread { if (!isDestroyed) refresh() }
        }.start()
    }

    private fun navItem(id: Int, icon: Int, label: Int): NavItem {
        val root = findViewById<View>(id)
        root.findViewById<ImageView>(R.id.navIcon).setImageResource(icon)
        root.findViewById<TextView>(R.id.navLabel).setText(label)
        root.contentDescription = getString(label)
        return NavItem(root, root.findViewById(R.id.navBadge))
    }

    // ---------- permissions ----------

    private fun askPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS,
            Manifest.permission.READ_PHONE_STATE, // only to send from the SIM you choose
        )
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filterNot { has(it) }
        if (missing.isEmpty()) firstImport() else requestPermissions(missing.toTypedArray(), REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS) { firstImport(); if (tab == Tab.SEND) bindSendSims() }
        if (requestCode == REQ_PHONE) bindSendSims()
    }

    private fun firstImport() {
        if (has(Manifest.permission.READ_SMS) && !Prefs.imported(this)) importInbox { refresh() }
    }

    // ---------- tabs ----------

    private fun show(t: Tab, animate: Boolean = true) {
        val changed = t != tab || !animate
        tab = t
        nav.forEach { (k, item) ->
            item.root.isSelected = k == t
            if (k == t && animate) Motion.bounce(item.root.findViewById(R.id.navIcon))
        }
        val isSend = t == Tab.SEND
        sendPanel.visibility = if (isSend) View.VISIBLE else View.GONE
        findViewById<View>(R.id.loanKind).visibility = if (t == Tab.LOANS) View.VISIBLE else View.GONE
        list.visibility = if (isSend) View.GONE else View.VISIBLE
        Motion.pop(fab, t == Tab.MONEY || t == Tab.LOANS)
        fab.contentDescription = getString(if (t == Tab.LOANS) R.string.add_loan_title else R.string.add_txn_title)
        list.setSelection(0)
        refresh()
        if (changed) {
            Motion.rise(findViewById(R.id.headerLabel))
            Motion.rise(findViewById(R.id.headerStats), 90)
            if (isSend) Motion.rise(sendPanel, 60) else Motion.stagger(list)
            if (empty.visibility == View.VISIBLE) Motion.rise(empty, 80)
            adapter.animateBars = true
        }
    }

    private fun refresh() {
        updateBadges()
        when (tab) {
            Tab.MONEY -> showMoney()
            Tab.LOANS -> showLoans()
            Tab.REVIEW -> showReview()
            Tab.SEND -> showSend()
        }
    }

    private fun updateBadges() {
        val overdue = db.listLoans(Loan.LENT).count { Ui.loanState(it) == Ui.LoanState.OVERDUE }
        setBadge(Tab.LOANS, overdue + Debts.affordable(this, fresh = false).size)
        setBadge(Tab.REVIEW, db.countUnknown())
    }

    private fun setBadge(t: Tab, n: Int) {
        val b = nav.getValue(t).badge
        b.visibility = if (n > 0) View.VISIBLE else View.GONE
        b.text = if (n > 99) "99+" else n.toString()
    }

    /** [amount] counts up from the last shown figure; [format] turns it into text (৳ or a plain count). */
    private fun header(label: String, amount: Double?, stat1: String?, stat2: String?, format: (Double) -> String = Ui::moneyShortRounded) {
        findViewById<TextView>(R.id.headerLabel).text = label
        findViewById<TextView>(R.id.headerAmount).apply {
            visibility = if (amount == null) View.GONE else View.VISIBLE
            if (amount != null) {
                if (tag != label) setTag(R.id.motion_value, null) // new tab: count from zero
                tag = label
                Motion.countUp(this, amount, format)
            }
        }
        findViewById<TextView>(R.id.stat1).apply { text = stat1; visibility = if (stat1 == null) View.GONE else View.VISIBLE }
        findViewById<TextView>(R.id.stat2).apply { text = stat2; visibility = if (stat2 == null) View.GONE else View.VISIBLE }
        findViewById<View>(R.id.headerStats).visibility = if (stat1 == null && stat2 == null) View.GONE else View.VISIBLE
    }

    private fun setRows(rows: List<Row>, emptyTitle: Int, emptyText: Int, emptyAction: Int?, onEmptyAction: (() -> Unit)?) {
        adapter.submit(rows)
        val isEmpty = rows.none { it is Row.TxnRow || it is Row.LoanRow || it is Row.UnknownRow || it is Row.Wallets && it.wallets.isNotEmpty() }
        empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        if (isEmpty) {
            findViewById<FolderView>(R.id.emptyFolder).apply {
                color = getColor(R.color.folder_flap)
                papers = emptyList()
                label = when (tab) { Tab.LOANS -> getString(R.string.tab_loans); Tab.REVIEW -> getString(R.string.tab_review); else -> getString(R.string.tab_txns) }
            }
            findViewById<TextView>(R.id.emptyTitle).setText(emptyTitle)
            findViewById<TextView>(R.id.emptyText).setText(emptyText)
            findViewById<Button>(R.id.emptyAction).apply {
                visibility = if (emptyAction == null) View.GONE else View.VISIBLE
                emptyAction?.let { setText(it) }
                setOnClickListener { onEmptyAction?.invoke() }
            }
        }
    }

    /** Wallet whose folder is open on the Money tab (the list shows only its transactions). */
    private var walletFilter: Long? = null

    private fun showMoney() {
        val (moneyIn, moneyOut) = db.monthTotals()
        header(
            getString(R.string.h_spent_month),
            moneyOut,
            getString(R.string.h_received, Ui.moneyShort(moneyIn)),
            getString(R.string.h_left, (if (moneyIn - moneyOut < 0) "−" else "") + Ui.moneyShort(kotlin.math.abs(moneyIn - moneyOut))),
        )
        val txns = db.listTxns()
        val loanNames = db.listLoans().associate { it.id to it.name }
        val rows = mutableListOf<Row>()
        val gaps = BalanceCheck.findGaps(db.balancePoints())
        if (gaps.isNotEmpty()) rows += Row.Notice(resources.getQuantityString(R.plurals.gaps_notice, gaps.size, gaps.size), gaps)
        val canPay = Debts.affordable(this, fresh = false)
        if (canPay.isNotEmpty()) rows += Row.Notice(
            resources.getQuantityString(R.plurals.banner_can_pay, canPay.size, canPay.size, Ui.money(canPay.sumOf { it.remaining })),
            emptyList(), info = true, action = ::openBorrowed,
        )
        val byAccount = txns.groupBy { it.accountId }
        val summaries = db.accountSummaries()
        val wallets = summaries.map { s ->
            Wallet(s.account.id, s.account.name, s.account.kind, s.balance, byAccount[s.account.id].orEmpty().take(3))
        }
        if (walletFilter != null && wallets.none { it.id == walletFilter }) walletFilter = null
        rows += Row.Wallets(wallets, walletFilter, summaries.sumOf { it.balance })
        if (walletFilter == null) rows += Row.Notice(getString(R.string.sadaqah_link), emptyList(), info = true) { SadaqahActivity.open(this) }
        val spending = db.monthSpendingByCategory()
        if (spending.isNotEmpty() && walletFilter == null) rows += Row.Spending(spending)

        val shown = walletFilter?.let { w -> txns.filter { it.accountId == w } } ?: txns
        var lastDay = Long.MIN_VALUE
        val byDay = shown.groupBy { epochDayOf(it.ts) }
        for (t in shown) {
            val day = epochDayOf(t.ts)
            if (day != lastDay) {
                lastDay = day
                val dayTxns = byDay.getValue(day)
                val net = dayTxns.sumOf { if (it.direction > 0) it.amount else -(it.amount + it.fee) }
                rows += Row.Day(dayLabel(day), (if (net < 0) "−" else "+") + Ui.money(kotlin.math.abs(net)))
            }
            rows += Row.TxnRow(t, t.loanId?.let { loanNames[it] })
        }
        setRows(rows, R.string.empty_money_title, R.string.empty_money_text, R.string.import_sms) { importInbox { refresh() } }
    }

    private fun dayLabel(day: Long): String = when (today() - day) {
        0L -> getString(R.string.today)
        1L -> getString(R.string.yesterday)
        else -> dayShort(day)
    }

    private fun showLoans() {
        val borrowed = loanKind == Loan.BORROWED
        val loans = db.listLoans(loanKind)
        val open = loans.filterNot { it.isPaid }
        val overdue = open.count { Ui.loanState(it) == Ui.LoanState.OVERDUE }
        header(
            getString(if (borrowed) R.string.h_i_owe else R.string.h_owed),
            open.sumOf { it.remaining },
            getString(if (borrowed) R.string.h_open_debts else R.string.h_open_loans, open.size),
            if (overdue > 0) getString(R.string.h_overdue, overdue) else if (loans.isNotEmpty()) getString(R.string.h_none_overdue) else null,
        )
        val rows = mutableListOf<Row>()
        val paidStart = loans.indexOfFirst { it.isPaid }
        loans.forEachIndexed { i, l ->
            if (i == paidStart && i > 0) rows += Row.Day(getString(R.string.paid_back), "")
            rows += Row.LoanRow(l)
        }
        setRows(
            rows, if (borrowed) R.string.empty_debts_title else R.string.empty_loans_title,
            if (borrowed) R.string.empty_debts_text else R.string.empty_loans_text,
            if (borrowed) R.string.add_debt_title else R.string.add_loan_title,
        ) { Forms.loan(this, null, loanKind) { id -> openLoan(id) } }
    }

    private fun showReview() {
        val items = db.listUnknown()
        header(
            getString(R.string.h_review),
            items.size.toDouble(),
            if (items.isEmpty()) getString(R.string.h_review_none) else getString(R.string.h_review_some),
            null,
        ) { n -> Math.round(n).toString() }
        // The hint row only when there are messages; the empty screen has its own "Find bank SMS" button.
        val rows = if (items.isEmpty()) emptyList()
            else listOf<Row>(Row.Notice(getString(R.string.snd_review_notice), emptyList(), info = true)) + items.map { Row.UnknownRow(it) }
        setRows(rows, R.string.empty_review_title, R.string.empty_review_text, R.string.snd_title) { SendersActivity.open(this) }
    }

    // ---------- send tab ----------

    /** SIM slot for the next SMS on the Send tab (starts as the SIM chosen in Settings). */
    private var sendSlot: Int? = null

    private fun showSend() {
        header(getString(R.string.h_send), null, getString(R.string.h_send_sub), null)
        empty.visibility = View.GONE
        bindSendSims()
    }

    private fun bindSendSims() {
        val chosen = sendSlot ?: Prefs.simSlot(this)
        Segs.sims(this, findViewById(R.id.sendSims), chosen,
            askPermission = { requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQ_PHONE) },
        ) { slot -> sendSlot = slot }
    }

    private fun setupSend() {
        val phone = findViewById<EditText>(R.id.sendPhone)
        val text = findViewById<EditText>(R.id.sendText)
        val count = findViewById<TextView>(R.id.sendCount)
        findViewById<ImageButton>(R.id.sendPick).setOnClickListener { pickContact { _, p -> phone.setText(p) } }
        text.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (s.isNullOrEmpty()) { count.text = ""; return }
                val r = SmsMessage.calculateLength(s, false)
                count.text = getString(R.string.sms_count, r[0], r[2])
            }
        })
        findViewById<Button>(R.id.sendBtn).setOnClickListener {
            val to = phone.text.toString().trim()
            val msg = text.text.toString().trim()
            when {
                to.isEmpty() -> { phone.error = getString(R.string.err_phone); phone.requestFocus(); Motion.shake(phone) }
                msg.isEmpty() -> { text.error = getString(R.string.err_message); text.requestFocus(); Motion.shake(text) }
                else -> {
                    val slot = sendSlot ?: Prefs.simSlot(this)
                    confirm(getString(R.string.confirm_send_sim, to, simName(slot)), getString(R.string.send_sms)) {
                        if (SmsSender.send(this, to, msg, slot = slot)) {
                            toast(getString(R.string.sms_sent))
                            text.setText("")
                        } else {
                            toast(getString(R.string.sms_failed))
                        }
                    }
                }
            }
        }
    }

    // ---------- row actions ----------

    private fun onRowClick(row: Row) {
        when (row) {
            is Row.TxnRow -> Forms.txnDetail(this, row.txn, row.loanName) { refresh() }
            is Row.LoanRow -> openLoan(row.loan.id)
            is Row.UnknownRow -> reviewActions(row)
            is Row.Notice -> row.action?.invoke() ?: if (row.info) SendersActivity.open(this) else showGaps(row.gaps)
            else -> Unit
        }
    }

    private fun openLoan(id: Long) {
        startActivity(Intent(this, LoanActivity::class.java).putExtra(LoanActivity.EXTRA_ID, id))
    }

    private fun reviewActions(row: Row.UnknownRow) {
        val u = row.sms
        AlertDialog.Builder(this)
            .setTitle(u.sender)
            .setMessage(u.body)
            .setPositiveButton(R.string.review_add) { _, _ ->
                Forms.newTxn(this, Forms.FromSms(u.sender, u.body, u.ts, u.id)) { refresh() }
            }
            .setNeutralButton(R.string.copy) { _, _ ->
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("sms", u.body))
                toast(getString(R.string.copied))
            }
            .setNegativeButton(R.string.dismiss) { _, _ -> db.deleteUnknown(u.id); refresh() }
            .show()
    }

    private fun showGaps(gaps: List<BalanceGap>) {
        val text = buildString {
            append(getString(R.string.gaps_explain)).append("\n\n")
            for (g in gaps.take(12)) {
                append(getString(
                    R.string.gap_line, g.source, dayShort(epochDayOf(g.ts)),
                    Ui.money(g.expected), Ui.money(g.actual),
                    (if (g.difference < 0) "−" else "+") + Ui.money(kotlin.math.abs(g.difference)),
                )).append("\n\n")
            }
        }.trim()
        AlertDialog.Builder(this)
            .setTitle(R.string.gaps_title)
            .setMessage(text)
            .setPositiveButton(R.string.add_txn_title) { _, _ -> Forms.newTxn(this, null) { refresh() } }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    companion object {
        /** Opened from the "allow background" notification: show the setup dialog. */
        const val EXTRA_BACKGROUND = "background_setup"
        private const val REQ_PERMS = 1
        private const val REQ_PHONE = 2
        private const val STATE_TAB = "tab"
        private const val STATE_LOAN_KIND = "loan_kind"
        /** Open the Loans tab on this kind (from a notice about money I borrowed). */
        const val EXTRA_LOAN_KIND = "loan_kind"
    }
}

/** Fills the spending card's rows. */
internal fun bindSpending(container: LinearLayout, data: List<Pair<String, Double>>, animate: Boolean) {
    val ctx = container.context
    container.removeAllViews()
    val max = data.maxOfOrNull { it.second } ?: return
    val inflater = android.view.LayoutInflater.from(ctx)
    for ((key, amount) in data.take(5)) {
        val v = inflater.inflate(R.layout.item_spend, container, false)
        v.findViewById<TextView>(R.id.spendLabel).text = Ui.categoryLabel(ctx, key)
        v.findViewById<TextView>(R.id.spendAmount).text = Ui.money(amount)
        val bar = v.findViewById<android.widget.ProgressBar>(R.id.spendBar)
        val value = (amount / max * 1000).toInt().coerceIn(8, 1000)
        if (animate) Motion.fill(bar, value, 200L + 70L * container.childCount) else bar.progress = value
        container.addView(v)
    }
}
