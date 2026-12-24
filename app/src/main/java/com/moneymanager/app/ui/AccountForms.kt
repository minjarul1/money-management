package com.moneymanager.app.ui

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Spinner
import com.moneymanager.app.R
import com.moneymanager.app.data.Account
import com.moneymanager.app.data.AccountSummary
import com.moneymanager.app.data.Db
import com.moneymanager.app.sms.Banks
import com.moneymanager.app.ui.Forms.showKeyboard

/** Kinds of account, their names and colours, and the add/edit/balance dialogs. */
object AccountForms {

    val KINDS = listOf("bkash", "nagad", "rocket", "upay", "bank", "card", "cash", "other")

    fun kindLabels(ctx: Context): List<String> = listOf(
        "bKash", "Nagad", "Rocket", "Upay",
        ctx.getString(R.string.kind_bank), ctx.getString(R.string.kind_card),
        ctx.getString(R.string.src_cash), ctx.getString(R.string.kind_other),
    )

    fun kindLabel(ctx: Context, kind: String) = kindLabels(ctx).getOrElse(KINDS.indexOf(kind)) { kind }

    fun kindColor(ctx: Context, kind: String): Int = ctx.getColor(
        when (kind) {
            "bkash" -> R.color.src_bkash
            "nagad" -> R.color.src_nagad
            "rocket" -> R.color.src_rocket
            "upay" -> R.color.src_upay
            "cash" -> R.color.src_cash
            "card" -> R.color.src_card
            "other" -> R.color.primary
            else -> R.color.src_bank
        }
    )

    /** The SMS sender an account of this kind normally gets messages from. */
    private fun defaultSource(kind: String, name: String) = when (kind) {
        "bkash" -> "bKash"
        "nagad" -> "Nagad"
        "rocket" -> "Rocket"
        "upay" -> "Upay"
        "cash" -> "Cash"
        else -> name.trim()
    }

    /** "bKash ••0000" style label used in lists and spinners. */
    fun title(a: Account): String = a.name + (a.number.filter { it.isDigit() }.takeLast(4).takeIf { it.length == 4 }?.let { " ••$it" } ?: "")

    /** Add an account ([existing] = null) or edit one. [onSaved] gets the account id. */
    fun edit(a: BaseActivity, existing: Account?, onSaved: (Long) -> Unit) {
        val db = Db.get(a)
        val view = a.layoutInflater.inflate(R.layout.dialog_account, null)
        val kind = view.findViewById<Spinner>(R.id.accKind)
        val name = view.findViewById<EditText>(R.id.accName)
        val number = view.findViewById<EditText>(R.id.accNumber)
        val balance = view.findViewById<EditText>(R.id.accBalance)
        val source = view.findViewById<EditText>(R.id.accSource)
        val note = view.findViewById<EditText>(R.id.accNote)
        val forDebts = view.findViewById<android.widget.Switch>(R.id.accForDebts)
        forDebts.isChecked = existing?.forDebts ?: true

        Ui.spinner(kind, kindLabels(a), KINDS.indexOf(existing?.kind ?: "bkash").coerceAtLeast(0))
        if (existing != null) {
            name.setText(existing.name)
            number.setText(existing.number)
            source.setText(existing.source)
            note.setText(existing.note)
            view.findViewById<View>(R.id.accBalanceBox).visibility = View.GONE // use "Set balance" instead
        }
        // Until the person types their own SMS sender, follow the kind (bKash → "bKash", bank → its name).
        var sourceTouched = existing != null
        var filling = false
        fun autoFill() {
            if (sourceTouched) return
            filling = true
            source.setText(defaultSource(KINDS[kind.selectedItemPosition], name.text.toString()))
            filling = false
        }
        source.addTextChangedListener(watcher { if (!filling) sourceTouched = true })
        val pick = view.findViewById<View>(R.id.accPickBank)
        pick.setOnClickListener {
            val banks = Banks.ALL.filter { !it.wallet }.sortedBy { it.name }
            AlertDialog.Builder(a)
                .setTitle(R.string.acc_pick_bank)
                .setItems(banks.map { it.name }.toTypedArray()) { _, i ->
                    val b = banks[i]
                    name.setText(b.name)
                    filling = true; source.setText(b.keys.first()); filling = false
                    sourceTouched = true
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        name.addTextChangedListener(watcher { autoFill() })
        kind.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                pick.visibility = if (KINDS[pos] == "bank" || KINDS[pos] == "card") View.VISIBLE else View.GONE
                // A blank name, or one that is just a kind's name, follows the kind; a typed name is kept.
                val labels = kindLabels(a)
                val current = name.text.toString()
                if (current.isBlank() || current in labels) {
                    name.setText(if (KINDS[pos] in listOf("bkash", "nagad", "rocket", "upay", "cash")) labels[pos] else "")
                }
                autoFill()
            }
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }

        val dialog = AlertDialog.Builder(a)
            .setTitle(if (existing == null) R.string.acc_add_title else R.string.acc_edit_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().trim()
            if (n.isEmpty()) { name.error = a.getString(R.string.acc_err_name); Motion.shake(name); return@setOnClickListener }
            val k = KINDS[kind.selectedItemPosition]
            val src = source.text.toString().trim().ifEmpty { defaultSource(k, n) }
            val id = if (existing == null) {
                val bal = if (balance.text.isBlank()) 0.0 else Ui.parseSignedAmount(balance.text)
                if (bal == null) { balance.error = a.getString(R.string.err_amount); Motion.shake(balance); return@setOnClickListener }
                db.addAccount(n, k, number.text.toString(), src, bal, if (balance.text.isBlank()) 0L else System.currentTimeMillis(), note.text.toString())
            } else {
                db.updateAccount(existing.id, n, k, number.text.toString(), src, note.text.toString()); existing.id
            }
            db.setAccountForDebts(id, forDebts.isChecked)
            dialog.dismiss()
            a.toast(a.getString(R.string.acc_saved, n))
            onSaved(id)
        }
    }

    /** "My balance is … now". */
    fun setBalance(a: BaseActivity, s: AccountSummary, onSaved: () -> Unit) {
        val pad = (22 * a.resources.displayMetrics.density).toInt()
        val input = EditText(a).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(s.balance.toBigDecimal().setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString())
            setSelectAllOnFocus(true)
        }
        val box = FrameLayout(a).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        val dialog = AlertDialog.Builder(a)
            .setTitle(a.getString(R.string.acc_set_balance_title, s.account.name))
            .setMessage(R.string.acc_set_balance_help)
            .setView(box)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        input.requestFocus()
        dialog.showKeyboard()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val v = Ui.parseSignedAmount(input.text)
            if (v == null) { input.error = a.getString(R.string.err_amount); Motion.shake(input); return@setOnClickListener }
            Db.get(a).setBalanceNow(s.account.id, v)
            dialog.dismiss()
            onSaved()
        }
    }

    /** Pick another account for one transaction. */
    fun move(a: BaseActivity, txnId: Long, currentId: Long?, onMoved: () -> Unit) {
        val db = Db.get(a)
        val accounts = db.listAccounts()
        AlertDialog.Builder(a)
            .setTitle(R.string.acc_move_title)
            .setSingleChoiceItems(accounts.map { title(it) }.toTypedArray(), accounts.indexOfFirst { it.id == currentId }) { d, i ->
                db.setTxnAccount(txnId, accounts[i].id)
                d.dismiss()
                a.toast(a.getString(R.string.acc_moved, accounts[i].name))
                onMoved()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun watcher(after: () -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) = after()
    }
}
