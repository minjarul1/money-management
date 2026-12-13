package com.moneymanager.app.ui

import android.app.AlertDialog
import android.app.DatePickerDialog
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

    private fun AlertDialog.showKeyboard() = window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)

    // ---------- loan: add or edit ----------

    fun loan(a: BaseActivity, existing: Loan?, onSaved: (Long) -> Unit) {
        val db = Db.get(a)
        val view = a.layoutInflater.inflate(R.layout.dialog_loan, null)
        val name = view.findViewById<EditText>(R.id.loanName)
        val phone = view.findViewById<EditText>(R.id.loanPhone)
        val email = view.findViewById<EditText>(R.id.loanEmail)
        val amount = view.findViewById<EditText>(R.id.loanAmount)
        val due = view.findViewById<TextView>(R.id.loanDue)
        val note = view.findViewById<EditText>(R.id.loanNote)

        var dueDay = existing?.dueDay ?: (today() + 30)
        due.text = dayString(dueDay)
        due.setOnClickListener { pickDay(a, dueDay) { dueDay = it; due.text = dayString(it) } }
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
            .setTitle(if (existing == null) R.string.add_loan_title else R.string.edit_loan_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        if (existing == null) { name.requestFocus(); dialog.showKeyboard() }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().trim()
            val amt = Ui.parseAmount(amount.text)
            when {
                n.isEmpty() -> { name.error = a.getString(R.string.err_name); name.requestFocus() }
                amt == null -> { amount.error = a.getString(R.string.err_amount); amount.requestFocus() }
                else -> {
                    val p = phone.text.toString().trim().let { if (it.isEmpty()) "" else SmsParser.normalizePhone(it) }
                    val e = email.text.toString().trim()
                    val nt = note.text.toString().trim()
                    val id = if (existing == null) db.addLoan(n, p, e, amt, dueDay, nt)
                    else existing.id.also { db.updateLoan(it, n, p, e, amt, dueDay, nt) }
                    dialog.dismiss()
                    onSaved(id)
                }
            }
        }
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
            if (amt == null) input.error = a.getString(R.string.err_amount) else {
                dialog.dismiss()
                onAmount(amt)
            }
        }
    }

    // ---------- transaction: add by hand, or from a Review SMS ----------

    /** Prefill used when turning a Review SMS into a transaction. */
    data class FromSms(val sender: String, val body: String, val ts: Long, val unknownId: Long)

    fun newTxn(a: BaseActivity, fromSms: FromSms?, onSaved: () -> Unit) {
        val db = Db.get(a)
        val view = a.layoutInflater.inflate(R.layout.dialog_txn, null)
        val outBtn = view.findViewById<RadioButton>(R.id.txnOut)
        val inBtn = view.findViewById<RadioButton>(R.id.txnIn)
        val amount = view.findViewById<EditText>(R.id.txnAmount)
        val category = view.findViewById<Spinner>(R.id.txnCategory)
        val sourceSpin = view.findViewById<Spinner>(R.id.txnSource)
        val party = view.findViewById<EditText>(R.id.txnParty)
        val date = view.findViewById<TextView>(R.id.txnDate)
        val note = view.findViewById<EditText>(R.id.txnNote)

        val sources = mutableListOf(a.getString(R.string.src_cash), "bKash", "Nagad", "Rocket", "Upay", a.getString(R.string.src_bank))
        val sourceKeys = mutableListOf("Cash", "bKash", "Nagad", "Rocket", "Upay", "Bank")
        var day = fromSms?.let { epochDayOf(it.ts) } ?: today()
        var guessCategory = "other"

        if (fromSms != null) {
            val src = SmsParser.sourceOf(fromSms.sender, fromSms.body) ?: fromSms.sender
            if (src !in sourceKeys) { sourceKeys.add(0, src); sources.add(0, src) }
            sourceSpin.tag = sourceKeys.indexOf(src)
            SmsParser.firstAmount(fromSms.body)?.let { amount.setText(it.toBigDecimal().stripTrailingZeros().toPlainString()) }
            val lower = fromSms.body.lowercase()
            if (listOf("received", "credited", "cash in", "deposit").any { it in lower }) inBtn.isChecked = true
            SmsParser.firstPhone(fromSms.body)?.let { party.setText(it) }
            guessCategory = Categories.guess(if (inBtn.isChecked) TxnType.RECEIVED else TxnType.PAYMENT, fromSms.body)
                .takeIf { it != "transfer" && it != "shopping" } ?: "other"
        }
        Ui.spinner(sourceSpin, sources, (sourceSpin.tag as? Int) ?: 0)
        Ui.spinner(category, Ui.categoryLabels(a).toList(), Categories.indexOf(guessCategory))
        date.text = dayString(day)
        date.setOnClickListener { pickDay(a, day) { day = it; date.text = dayString(it) } }

        val dialog = AlertDialog.Builder(a)
            .setTitle(if (fromSms == null) R.string.add_txn_title else R.string.review_to_txn_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        if (fromSms == null) { amount.requestFocus(); dialog.showKeyboard() }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val amt = Ui.parseAmount(amount.text)
            if (amt == null) { amount.error = a.getString(R.string.err_amount); amount.requestFocus(); return@setOnClickListener }
            val type = if (inBtn.isChecked) TxnType.RECEIVED else TxnType.PAYMENT
            // Keep the SMS time for Review items; otherwise noon of the chosen day (or now, for today).
            val ts = when {
                fromSms != null && day == epochDayOf(fromSms.ts) -> fromSms.ts
                day == today() -> System.currentTimeMillis()
                else -> startOfDayMillis(day) + 12 * 3_600_000L
            }
            val id = db.insertManualTxn(
                source = sourceKeys[sourceSpin.selectedItemPosition],
                type = type,
                amount = amt,
                counterparty = party.text.toString().trim().let { if (SmsParser.firstPhone(it) != null) SmsParser.normalizePhone(it) else it },
                note = note.text.toString().trim(),
                category = Categories.KEYS[category.selectedItemPosition],
                ts = ts,
                sender = fromSms?.sender,
                body = fromSms?.body,
            )
            if (fromSms != null) db.deleteUnknown(fromSms.unknownId)
            dialog.dismiss()
            a.toast(a.getString(if (id >= 0) R.string.txn_saved else R.string.txn_duplicate))
            onSaved()
        }
        outBtn.isChecked = !inBtn.isChecked
    }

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
            b.setNeutralButton(R.string.delete) { _, _ ->
                a.confirm(a.getString(R.string.confirm_delete_txn), a.getString(R.string.delete)) {
                    db.deleteManualTxn(t.id)
                    onChanged()
                }
            }
        }
        b.show()
    }

    fun sourceLabel(a: BaseActivity, source: String) = when (source) {
        "Cash" -> a.getString(R.string.src_cash)
        "Bank" -> a.getString(R.string.src_bank)
        else -> source
    }
}
