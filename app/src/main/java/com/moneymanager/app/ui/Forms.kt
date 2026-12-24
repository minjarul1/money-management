package com.moneymanager.app.ui

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Loan
import com.moneymanager.app.data.Txn
import com.moneymanager.app.sms.SmsParser
import com.moneymanager.app.sms.TxnType
import com.moneymanager.app.util.Categories
import com.moneymanager.app.util.ReminderTime
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.epochDayOf
import com.moneymanager.app.util.startOfDayMillis
import com.moneymanager.app.util.timeString
import com.moneymanager.app.util.today
import java.time.LocalDate

/** The app's dialogs: loan form, transaction form, transaction details, amount entry. */
object Forms {

    private fun pickDay(a: BaseActivity, day: Long, onPicked: (Long) -> Unit) {
        val d = LocalDate.ofEpochDay(day)
        DatePickerDialog(a, { _, y, m, dd -> onPicked(LocalDate.of(y, m + 1, dd).toEpochDay()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    fun AlertDialog.showKeyboard() = window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)

    // ---------- loan: add or edit ----------

    /** Add or edit money lent or ([kind] = borrowed) money I borrowed. */
    fun loan(a: BaseActivity, existing: Loan?, kind: String = existing?.kind ?: Loan.LENT, onSaved: (Long) -> Unit) {
        val db = Db.get(a)
        val borrowed = kind == Loan.BORROWED
        val view = a.layoutInflater.inflate(R.layout.dialog_loan, null)
        val name = view.findViewById<EditText>(R.id.loanName)
        val phone = view.findViewById<EditText>(R.id.loanPhone)
        val email = view.findViewById<EditText>(R.id.loanEmail)
        val amount = view.findViewById<EditText>(R.id.loanAmount)
        val due = view.findViewById<TextView>(R.id.loanDue)
        val dueTime = view.findViewById<TextView>(R.id.loanDueTime)
        val note = view.findViewById<EditText>(R.id.loanNote)

        var dueDay = existing?.dueDay?.takeIf { it != Loan.NO_DUE_DAY } ?: (today() + 30)
        due.text = dayString(dueDay)
        due.setOnClickListener { pickDay(a, dueDay) { dueDay = it; due.text = dayString(it) } }
        // Borrowed: the lender, no email, and "No fixed date" is allowed.
        val noDue = view.findViewById<android.widget.CheckBox>(R.id.loanNoDue)
        if (borrowed) {
            view.findViewById<TextView>(R.id.loanWhoLabel).setText(R.string.label_lender)
            view.findViewById<View>(R.id.loanEmailLabel).visibility = View.GONE
            email.visibility = View.GONE
            noDue.visibility = View.VISIBLE
            noDue.isChecked = existing?.hasDueDate == false
            fun showNoDue() { val on = !noDue.isChecked; due.isEnabled = on; dueTime.isEnabled = on; due.alpha = if (on) 1f else 0.45f; dueTime.alpha = due.alpha }
            showNoDue()
            noDue.setOnCheckedChangeListener { _, _ -> showNoDue() }
        }
        var dueMinutes: Int? = existing?.dueMinutes
        fun showDueTime() { dueTime.text = dueMinutes?.let { ReminderTime.label(it) } ?: a.getString(R.string.any_time) }
        showDueTime()
        dueTime.setOnClickListener {
            val m = dueMinutes ?: (17 * 60)
            TimePickerDialog(a, { _, h, mm -> dueMinutes = h * 60 + mm; showDueTime() }, m / 60, m % 60, false).show()
        }
        dueTime.setOnLongClickListener { dueMinutes = null; showDueTime(); true }
        view.findViewById<ImageButton>(R.id.loanPick).setOnClickListener {
            a.pickContact { n, p ->
                if (name.text.isBlank()) name.setText(n)
                phone.setText(p)
            }
        }
        existing?.let {
            name.setText(it.name); phone.setText(it.phone); email.setText(it.email)
            amount.setText(it.amount.toBigDecimal().stripTrailingZeros().toPlainString()); note.setText(it.note)
        }

        val dialog = AlertDialog.Builder(a)
            .setTitle(when {
                borrowed && existing == null -> R.string.add_debt_title
                borrowed -> R.string.edit_debt_title
                existing == null -> R.string.add_loan_title
                else -> R.string.edit_loan_title
            })
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        if (existing == null) { name.requestFocus(); dialog.showKeyboard() }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().trim()
            val amt = Ui.parseAmount(amount.text)
            when {
                n.isEmpty() -> { name.error = a.getString(R.string.err_name); name.requestFocus(); Motion.shake(name) }
                amt == null -> { amount.error = a.getString(R.string.err_amount); amount.requestFocus(); Motion.shake(amount) }
                else -> {
                    val p = phone.text.toString().trim().let { if (it.isEmpty()) "" else SmsParser.normalizePhone(it) }
                    val e = email.text.toString().trim()
                    val nt = note.text.toString().trim()
                    val day = if (borrowed && noDue.isChecked) Loan.NO_DUE_DAY else dueDay
                    val mins = if (borrowed && noDue.isChecked) null else dueMinutes
                    val id = if (existing == null) db.addLoan(n, p, e, amt, day, mins, nt, kind)
                    else existing.id.also { db.updateLoan(it, n, p, e, amt, day, mins, nt) }
                    com.moneymanager.app.reminder.ReminderScheduler.schedule(a)
                    dialog.dismiss()
                    onSaved(id)
                }
            }
        }
    }

    // ---------- reminder plan for one loan ----------

    private val BEFORE = listOf(0, 1, 3, 7)
    private val EVERY = listOf(1, 3, 7, 0)
    private val MAX = listOf(0, 3, 5, 10)

    fun plan(a: BaseActivity, loan: Loan, onSaved: () -> Unit) {
        val db = Db.get(a)
        val view = a.layoutInflater.inflate(R.layout.dialog_plan, null)
        val time = view.findViewById<TextView>(R.id.planTime)
        val message = view.findViewById<EditText>(R.id.planMessage)
        val help = view.findViewById<TextView>(R.id.planHelp)
        val summary = view.findViewById<TextView>(R.id.planSummary)

        var minutes: Int? = loan.plan.minutes
        var before = loan.plan.beforeDays
        var every = loan.plan.everyDays
        var max = loan.plan.maxLate
        var custom = loan.message.isNotBlank()

        fun refresh() {
            val m = minutes ?: com.moneymanager.app.data.Prefs.reminderMinutes(a)
            time.text = ReminderTime.label(m) + if (minutes == null) "  " + a.getString(R.string.plan_time_default_tag) else ""
            message.visibility = if (custom && !loan.isBorrowed) View.VISIBLE else View.GONE
            help.text = a.getString(if (custom) R.string.plan_custom_help else R.string.plan_default_help)
            summary.text = Ui.planSummary(a, com.moneymanager.app.data.ReminderPlan(minutes, before, every, max), loan.dueDay, loan.dueMinutes)
        }
        message.setText(loan.message.ifBlank { com.moneymanager.app.data.Prefs.lateTemplate(a) })

        time.setOnClickListener {
            val m = minutes ?: com.moneymanager.app.data.Prefs.reminderMinutes(a)
            TimePickerDialog(a, { _, h, mm ->
                minutes = ReminderTime.clamp(h * 60 + mm)
                if (minutes != h * 60 + mm) a.toast(a.getString(R.string.reminder_time_clamped, ReminderTime.label(minutes!!)))
                refresh()
            }, m / 60, m % 60, false).show()
        }
        Segs.fill(view.findViewById(R.id.planBefore),
            listOf(a.getString(R.string.plan_no), a.getString(R.string.plan_1d), a.getString(R.string.plan_3d), a.getString(R.string.plan_7d)),
            BEFORE.indexOf(before).coerceAtLeast(0)) { before = BEFORE[it]; refresh() }
        Segs.fill(view.findViewById(R.id.planEvery),
            listOf(a.getString(R.string.plan_daily), a.getString(R.string.plan_3d), a.getString(R.string.plan_weekly), a.getString(R.string.plan_never)),
            EVERY.indexOf(every).coerceAtLeast(0)) { every = EVERY[it]; refresh() }
        Segs.fill(view.findViewById(R.id.planMax),
            listOf(a.getString(R.string.plan_until_paid), "3", "5", "10"),
            MAX.indexOf(max).coerceAtLeast(0)) { max = MAX[it]; refresh() }
        if (loan.isBorrowed) {
            custom = false
            for (id in listOf(R.id.planMsgLabel, R.id.planMsgMode, R.id.planMessage, R.id.planHelp)) view.findViewById<View>(id).visibility = View.GONE
        }
        Segs.fill(view.findViewById(R.id.planMsgMode),
            listOf(a.getString(R.string.plan_msg_default), a.getString(R.string.plan_msg_custom)),
            if (custom) 1 else 0) { custom = it == 1; refresh() }
        refresh()

        AlertDialog.Builder(a)
            .setTitle(a.getString(R.string.plan_title, loan.name))
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                db.setPlan(loan.id, com.moneymanager.app.data.ReminderPlan(minutes, before, every, max),
                    if (custom) message.text.toString() else "")
                com.moneymanager.app.reminder.ReminderScheduler.schedule(a)
                a.toast(a.getString(R.string.plan_saved))
                onSaved()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------- amount (repayment) ----------

    fun amount(a: BaseActivity, title: String, label: String, full: Double?, onAmount: (Double) -> Unit) {
        val view = a.layoutInflater.inflate(R.layout.dialog_amount, null)
        val input = view.findViewById<EditText>(R.id.amountInput)
        view.findViewById<TextView>(R.id.amountLabel).text = label
        val fullBtn = view.findViewById<TextView>(R.id.amountFull)
        if (full != null && full > 0) {
            fullBtn.text = a.getString(R.string.full_amount, Ui.money(full))
            fullBtn.setOnClickListener { input.setText(full.toBigDecimal().stripTrailingZeros().toPlainString()); input.setSelection(input.length()) }
        } else {
            fullBtn.visibility = View.GONE
        }
        val dialog = AlertDialog.Builder(a)
            .setTitle(title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        input.requestFocus()
        dialog.showKeyboard()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val amt = Ui.parseAmount(input.text)
            if (amt == null) { input.error = a.getString(R.string.err_amount); Motion.shake(input) } else {
                dialog.dismiss()
                onAmount(amt)
            }
        }
    }

    // ---------- transaction: add by hand, or from a Review SMS ----------

    /** Prefill used when turning a Review SMS into a transaction. */
    data class FromSms(val sender: String, val body: String, val ts: Long, val unknownId: Long)

    /**
     * Add a transaction by hand, save a Review SMS as one ([fromSms]), or edit a hand-entered one ([existing]).
     */
    fun newTxn(a: BaseActivity, fromSms: FromSms?, existing: Txn? = null, accountId: Long? = null, onSaved: () -> Unit) {
        val db = Db.get(a)
        val view = a.layoutInflater.inflate(R.layout.dialog_txn, null)
        val inBtn = view.findViewById<RadioButton>(R.id.txnIn)
        val amount = view.findViewById<EditText>(R.id.txnAmount)
        val category = view.findViewById<Spinner>(R.id.txnCategory)
        val sourceSpin = view.findViewById<Spinner>(R.id.txnSource)
        val party = view.findViewById<EditText>(R.id.txnParty)
        val date = view.findViewById<TextView>(R.id.txnDate)
        val time = view.findViewById<TextView>(R.id.txnTime)
        val note = view.findViewById<EditText>(R.id.txnNote)

        // Accounts to choose from; there is always at least a Cash account.
        if (db.listAccounts().isEmpty()) db.addAccount(a.getString(R.string.src_cash), "cash", "", "Cash", 0.0, 0L, "")
        val accounts = db.listAccounts()
        var chosenAccount: Long? = accountId ?: existing?.accountId
        val startTs = existing?.ts ?: fromSms?.ts ?: System.currentTimeMillis()
        var day = epochDayOf(startTs)
        var minutes = minutesOfDay(startTs)
        var categoryKey = "other"
        var sourceKey = "Cash"

        if (fromSms != null) {
            sourceKey = SmsParser.sourceOf(fromSms.sender, fromSms.body) ?: fromSms.sender
            if (chosenAccount == null) chosenAccount = accounts.firstOrNull { it.source.equals(sourceKey, true) }?.id
            SmsParser.firstAmount(fromSms.body)?.let { amount.setText(plain(it)) }
            val lower = fromSms.body.lowercase()
            if (listOf("received", "credited", "cash in", "deposit").any { it in lower }) inBtn.isChecked = true
            SmsParser.firstPhone(fromSms.body)?.let { party.setText(it) }
            categoryKey = Categories.guess(if (inBtn.isChecked) TxnType.RECEIVED else TxnType.PAYMENT, fromSms.body)
                .takeIf { it != "transfer" && it != "shopping" } ?: "other"
        }
        if (existing != null) {
            sourceKey = existing.source
            amount.setText(plain(existing.amount))
            if (existing.direction > 0) inBtn.isChecked = true
            party.setText(existing.counterparty.orEmpty())
            note.setText(existing.note)
            categoryKey = existing.category ?: "other"
        }
        if (chosenAccount == null) chosenAccount = accounts.firstOrNull { it.source.equals(sourceKey, true) }?.id
        Ui.spinner(sourceSpin, accounts.map { AccountForms.title(it) }, accounts.indexOfFirst { it.id == chosenAccount }.coerceAtLeast(0))
        Ui.spinner(category, Ui.categoryLabels(a).toList(), Categories.indexOf(categoryKey))
        date.text = dayString(day)
        date.setOnClickListener { pickDay(a, day) { day = it; date.text = dayString(it) } }
        time.text = ReminderTime.label(minutes)
        time.setOnClickListener {
            TimePickerDialog(a, { _, h, m -> minutes = h * 60 + m; time.text = ReminderTime.label(minutes) }, minutes / 60, minutes % 60, false).show()
        }

        val b = AlertDialog.Builder(a)
            .setTitle(when {
                existing != null -> R.string.edit_txn_title
                fromSms != null -> R.string.review_to_txn_title
                else -> R.string.add_txn_title
            })
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
        if (existing != null) {
            b.setNeutralButton(R.string.delete) { _, _ ->
                a.confirm(a.getString(R.string.confirm_delete_txn), a.getString(R.string.delete)) {
                    db.deleteManualTxn(existing.id)
                    onSaved()
                }
            }
        }
        val dialog = b.show()
        if (fromSms == null && existing == null) { amount.requestFocus(); dialog.showKeyboard() }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val amt = Ui.parseAmount(amount.text)
            if (amt == null) {
                amount.error = a.getString(R.string.err_amount); amount.requestFocus(); Motion.shake(amount)
                return@setOnClickListener
            }
            val type = if (inBtn.isChecked) TxnType.RECEIVED else TxnType.PAYMENT
            val ts = startOfDayMillis(day) + minutes * 60_000L
            val account = accounts[sourceSpin.selectedItemPosition]
            val src = account.source
            val cp = party.text.toString().trim().let { if (SmsParser.firstPhone(it) != null) SmsParser.normalizePhone(it) else it }
            val cat = Categories.KEYS[category.selectedItemPosition]
            val nt = note.text.toString().trim()
            val ok = if (existing != null) {
                db.updateManualTxn(existing.id, src, type, amt, cp, nt, cat, ts, account.id); true
            } else {
                db.insertManualTxn(src, type, amt, cp, nt, cat, ts, sender = fromSms?.sender, body = fromSms?.body, accountId = account.id) >= 0
            }
            if (fromSms != null && fromSms.unknownId > 0) db.deleteUnknown(fromSms.unknownId)
            dialog.dismiss()
            a.toast(a.getString(if (ok) R.string.txn_saved else R.string.txn_duplicate))
            onSaved()
        }
    }

    private fun plain(d: Double) = d.toBigDecimal().stripTrailingZeros().toPlainString()

    private fun minutesOfDay(ts: Long): Int =
        java.time.Instant.ofEpochMilli(ts).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { it.hour * 60 + it.minute }

    // ---------- transaction details ----------

    fun txnDetail(a: BaseActivity, t: Txn, loanName: String?, onChanged: () -> Unit) {
        val db = Db.get(a)
        val view = a.layoutInflater.inflate(R.layout.dialog_txn_detail, null)
        view.findViewById<TextView>(R.id.dType).text = "${sourceLabel(a, t.source)}, ${Ui.typeLabel(a, t.type)}"
        view.findViewById<TextView>(R.id.dAmount).apply {
            text = Ui.signed(t.amount, t.direction)
            setTextColor(a.getColor(if (t.direction > 0) R.color.money_in else R.color.money_out))
        }
        view.findViewById<TextView>(R.id.dMeta).text = buildString {
            t.counterparty?.let { append(a.getString(if (t.direction > 0) R.string.meta_from else R.string.meta_to, it)).append('\n') }
            append(timeString(t.ts))
            if (t.fee > 0) append('\n').append(a.getString(R.string.meta_fee, Ui.money(t.fee)))
            t.balance?.let { append('\n').append(a.getString(R.string.meta_balance, Ui.money(it))) }
            t.trxId?.let { append('\n').append(a.getString(R.string.meta_trx, it)) }
            loanName?.let { append('\n').append(a.getString(R.string.meta_loan, it)) }
            if (t.isManual) append('\n').append(a.getString(R.string.meta_manual))
        }
        val account = t.accountId?.let { db.getAccount(it) }
        view.findViewById<TextView>(R.id.dAccount).apply {
            text = a.getString(R.string.acc_detail_line, account?.let { AccountForms.title(it) } ?: a.getString(R.string.acc_none))
        }
        var dialogRef: AlertDialog? = null
        view.findViewById<View>(R.id.dAccountChange).setOnClickListener {
            AccountForms.move(a, t.id, t.accountId) { dialogRef?.dismiss(); onChanged() }
        }
        val category = view.findViewById<Spinner>(R.id.dCategory)
        val startIndex = Categories.indexOf(t.category ?: "other")
        Ui.spinner(category, Ui.categoryLabels(a).toList(), startIndex)
        val note = view.findViewById<EditText>(R.id.dNote).apply { setText(t.note) }
        if (t.body.isBlank()) {
            view.findViewById<View>(R.id.dSmsLabel).visibility = View.GONE
            view.findViewById<View>(R.id.dSms).visibility = View.GONE
        } else {
            view.findViewById<TextView>(R.id.dSms).text = t.body
        }

        val b = AlertDialog.Builder(a)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                val newCat = Categories.KEYS[category.selectedItemPosition]
                if (category.selectedItemPosition != startIndex) {
                    db.setCategory(t.id, newCat)
                    if (!t.counterparty.isNullOrBlank()) a.toast(a.getString(R.string.category_learned, t.counterparty))
                }
                if (note.text.toString().trim() != t.note) db.updateNote(t.id, note.text.toString())
                onChanged()
            }
            .setNegativeButton(R.string.close, null)
        if (t.isManual) {
            b.setNeutralButton(R.string.edit) { _, _ -> newTxn(a, null, db.getTxn(t.id) ?: t) { onChanged() } }
        }
        dialogRef = b.show()
    }

    fun sourceName(ctx: android.content.Context, source: String) = when (source) {
        "Cash" -> ctx.getString(R.string.src_cash)
        "Bank" -> ctx.getString(R.string.src_bank)
        else -> source
    }

    fun sourceLabel(a: BaseActivity, source: String) = when (source) {
        "Cash" -> a.getString(R.string.src_cash)
        "Bank" -> a.getString(R.string.src_bank)
        else -> source
    }
}
