package com.moneymanager.app.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.moneymanager.app.R
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Loan
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.reminder.ReminderEngine
import com.moneymanager.app.reminder.ReminderScheduler
import com.moneymanager.app.sms.InboxImporter
import com.moneymanager.app.sms.SmsParser
import com.moneymanager.app.sms.SmsSender
import com.moneymanager.app.sms.TxnType
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.timeString
import com.moneymanager.app.util.tk
import com.moneymanager.app.util.today
import java.time.LocalDate

class MainActivity : Activity() {

    private enum class Tab { MONEY, LOANS, REVIEW, SEND }

    private var tab = Tab.MONEY
    private lateinit var db: Db
    private lateinit var summary: TextView
    private lateinit var list: ListView
    private lateinit var sendPanel: View
    private lateinit var addLoan: Button
    private lateinit var tabs: Map<Tab, Button>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        db = Db.get(this)
        summary = findViewById(R.id.summary)
        list = findViewById(R.id.list)
        sendPanel = findViewById(R.id.sendPanel)
        addLoan = findViewById(R.id.addLoan)
        tabs = mapOf(
            Tab.MONEY to findViewById<Button>(R.id.tabTxns),
            Tab.LOANS to findViewById<Button>(R.id.tabLoans),
            Tab.REVIEW to findViewById<Button>(R.id.tabReview),
            Tab.SEND to findViewById<Button>(R.id.tabSend),
        )
        tabs.forEach { (t, b) -> b.setOnClickListener { show(t) } }
        addLoan.setOnClickListener { loanDialog() }
        findViewById<Button>(R.id.sendBtn).setOnClickListener { sendManual() }

        Notifier.createChannels(this)
        ReminderScheduler.schedule(this)
        askPermissions()
        show(Tab.MONEY)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ---------- menu ----------

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, MENU_IMPORT, 0, "Import SMS (last 6 months)")
        menu.add(0, MENU_REMIND, 0, "Send due reminders now")
        menu.add(0, MENU_SETTINGS, 0, "Settings")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            MENU_IMPORT -> importInbox()
            MENU_REMIND -> runRemindersNow()
            MENU_SETTINGS -> settingsDialog()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    // ---------- permissions & import ----------

    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        val wanted = mutableListOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filterNot { has(it) }
        if (missing.isEmpty()) firstImport() else requestPermissions(missing.toTypedArray(), REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS) firstImport()
    }

    private fun firstImport() {
        if (has(Manifest.permission.READ_SMS) && !Prefs.imported(this)) importInbox()
    }

    private fun importInbox() {
        if (!has(Manifest.permission.READ_SMS)) {
            toast("Allow SMS permission first (App info ▸ Permissions)")
            return
        }
        toast("Reading SMS…")
        val app = applicationContext
        Thread {
            val n = InboxImporter.import(app)
            Prefs.setImported(app)
            runOnUiThread {
                if (!isDestroyed) {
                    toast("Added $n transactions")
                    refresh()
                }
            }
        }.start()
    }

    private fun runRemindersNow() {
        if (!has(Manifest.permission.SEND_SMS)) {
            toast("Allow SMS permission first")
            return
        }
        val app = applicationContext
        Thread {
            val n = ReminderEngine.runDue(app)
            runOnUiThread {
                if (!isDestroyed) {
                    toast(if (n == 0) "No reminders due today" else "Sent $n reminder(s)")
                    refresh()
                }
            }
        }.start()
    }

    // ---------- tabs ----------

    private fun show(t: Tab) {
        tab = t
        tabs.forEach { (k, b) -> b.alpha = if (k == t) 1f else 0.45f }
        list.visibility = if (t == Tab.SEND) View.GONE else View.VISIBLE
        sendPanel.visibility = if (t == Tab.SEND) View.VISIBLE else View.GONE
        addLoan.visibility = if (t == Tab.LOANS) View.VISIBLE else View.GONE
        refresh()
    }

    private fun refresh() {
        when (tab) {
            Tab.MONEY -> showMoney()
            Tab.LOANS -> showLoans()
            Tab.REVIEW -> showReview()
            Tab.SEND -> summary.text = "Send an SMS from your SIM"
        }
    }

    private fun setItems(items: List<String>, onClick: (Int) -> Unit) {
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
        list.setOnItemClickListener { _, _, pos, _ -> onClick(pos) }
    }

    private fun showMoney() {
        val (moneyIn, moneyOut) = db.monthTotals()
        val txns = db.listTxns()
        summary.text = buildString {
            append("This month   in Tk ${moneyIn.tk()}   ·   out Tk ${moneyOut.tk()}")
            if (txns.isEmpty()) append("\n\nNo transactions yet. Menu ▸ Import SMS.")
        }
        setItems(txns.map { t ->
            val sign = if (t.direction > 0) "+" else "−"
            val label = runCatching { TxnType.valueOf(t.type).label }.getOrDefault(t.type)
            buildString {
                append("$sign Tk ${t.amount.tk()}   ${t.source} · $label")
                if (t.loanId != null) append(" · loan repayment")
                append("\n")
                t.counterparty?.let { append("$it   ") }
                append(timeString(t.ts))
                t.balance?.let { append("   Bal ${it.tk()}") }
            }
        }) { i ->
            AlertDialog.Builder(this).setTitle(txns[i].source).setMessage(txns[i].body).setPositiveButton("OK", null).show()
        }
    }

    private fun showLoans() {
        val loans = db.listLoans()
        val open = loans.filterNot { it.isPaid }
        summary.text = buildString {
            append("People owe you Tk ${open.sumOf { it.remaining }.tk()}  (${open.size} open)")
            if (loans.isEmpty()) append("\n\nNo loans yet. Tap \"Add loan\" below.")
        }
        setItems(loans.map { l ->
            val status = if (l.isPaid) "PAID ✓" else dueLabel(l.dueDay)
            buildString {
                append("${l.name}   Tk ${l.remaining.tk()} of ${l.amount.tk()}\n")
                append("$status · due ${dayString(l.dueDay)}")
                if (!l.remindersOn) append(" · reminders off")
            }
        }) { i -> loanActions(loans[i]) }
    }

    private fun dueLabel(dueDay: Long): String {
        val days = dueDay - today()
        return when {
            days < 0 -> "OVERDUE ${-days} day(s)"
            days == 0L -> "DUE TODAY"
            else -> "in $days day(s)"
        }
    }

    private fun showReview() {
        val items = db.listUnknown()
        summary.text = if (items.isEmpty()) {
            "Nothing to review. Money SMS the app can't read will show here."
        } else {
            "${items.size} money SMS not understood. Copy them (hide numbers) so a rule can be added."
        }
        setItems(items.map { "${it.sender} · ${timeString(it.ts)}\n${it.body.take(120)}" }) { i ->
            val u = items[i]
            AlertDialog.Builder(this)
                .setTitle(u.sender)
                .setMessage(u.body)
                .setPositiveButton("Close", null)
                .setNeutralButton("Copy") { _, _ ->
                    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("sms", u.body))
                    toast("Copied")
                }
                .setNegativeButton("Dismiss") { _, _ -> db.deleteUnknown(u.id); refresh() }
                .show()
        }
    }

    // ---------- loans ----------

    private fun loanActions(l: Loan) {
        val options = arrayOf(
            "Record repayment",
            "Send SMS reminder now",
            "Email reminder",
            if (l.remindersOn) "Turn auto reminders OFF" else "Turn auto reminders ON",
            "Delete loan",
        )
        AlertDialog.Builder(this)
            .setTitle("${l.name}${if (l.phone.isNotBlank()) " · ${l.phone}" else ""}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> repayDialog(l)
                    1 -> smsReminder(l)
                    2 -> emailReminder(l)
                    3 -> { db.setReminders(l.id, !l.remindersOn); refresh() }
                    4 -> confirm("Delete the loan for ${l.name}?") { db.deleteLoan(l.id); refresh() }
                }
            }
            .show()
    }

    private fun repayDialog(l: Loan) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Amount (owed: ${l.remaining.tk()})"
        }
        AlertDialog.Builder(this)
            .setTitle("Repayment from ${l.name}")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val amount = input.text.toString().replace(",", "").toDoubleOrNull()
                if (amount == null || amount <= 0) toast("Enter an amount") else {
                    db.addRepayment(l.id, amount, null)
                    refresh()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun smsReminder(l: Loan) {
        if (l.phone.isBlank()) { toast("This loan has no phone number"); return }
        val text = Prefs.reminderText(this, l)
        AlertDialog.Builder(this)
            .setTitle("Send to ${l.phone}?")
            .setMessage(text)
            .setPositiveButton("Send") { _, _ ->
                val ok = SmsSender.send(this, l.phone, text)
                db.logReminder(l.id, "sms", ok, text)
                if (ok) db.markReminded(l.id, today())
                toast(if (ok) "Reminder sent" else "Could not send SMS (check permission/SIM)")
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun emailReminder(l: Loan) {
        if (l.email.isBlank()) { toast("This loan has no email"); return }
        val text = Prefs.reminderText(this, l)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(l.email))
            putExtra(Intent.EXTRA_SUBJECT, "Payment reminder")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(intent)
            db.logReminder(l.id, "email", true, text)
        } catch (e: ActivityNotFoundException) {
            toast("No email app found")
        }
    }

    private fun loanDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_loan, null)
        val name = view.findViewById<EditText>(R.id.loanName)
        val phone = view.findViewById<EditText>(R.id.loanPhone)
        val email = view.findViewById<EditText>(R.id.loanEmail)
        val amount = view.findViewById<EditText>(R.id.loanAmount)
        val dueBtn = view.findViewById<Button>(R.id.loanDue)
        val note = view.findViewById<EditText>(R.id.loanNote)
        var dueDay = today() + 30
        dueBtn.text = "Due: ${dayString(dueDay)}"
        dueBtn.setOnClickListener {
            val d = LocalDate.ofEpochDay(dueDay)
            DatePickerDialog(this, { _, y, m, day ->
                dueDay = LocalDate.of(y, m + 1, day).toEpochDay()
                dueBtn.text = "Due: ${dayString(dueDay)}"
            }, d.year, d.monthValue - 1, d.dayOfMonth).show()
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Money I lent")
            .setView(view)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().trim()
            val a = amount.text.toString().replace(",", "").toDoubleOrNull()
            when {
                n.isEmpty() -> toast("Enter a name")
                a == null || a <= 0 -> toast("Enter the amount")
                else -> {
                    val p = phone.text.toString().trim().let { if (it.isEmpty()) "" else SmsParser.normalizePhone(it) }
                    db.addLoan(n, p, email.text.toString().trim(), a, dueDay, note.text.toString().trim())
                    dialog.dismiss()
                    refresh()
                }
            }
        }
    }

    // ---------- send SMS ----------

    private fun sendManual() {
        val phoneView = findViewById<EditText>(R.id.sendPhone)
        val textView = findViewById<EditText>(R.id.sendText)
        val phone = phoneView.text.toString().trim()
        val text = textView.text.toString().trim()
        if (phone.isEmpty() || text.isEmpty()) { toast("Enter number and message"); return }
        confirm("Send this SMS to $phone?") {
            if (SmsSender.send(this, phone, text)) {
                toast("SMS sent")
                textView.setText("")
            } else {
                toast("Could not send SMS (check permission/SIM)")
            }
        }
    }

    // ---------- settings ----------

    private fun settingsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_settings, null)
        val name = view.findViewById<EditText>(R.id.setName).apply { setText(Prefs.myName(this@MainActivity)) }
        val bkash = view.findViewById<EditText>(R.id.setBkash).apply { setText(Prefs.myBkash(this@MainActivity)) }
        val template = view.findViewById<EditText>(R.id.setTemplate).apply { setText(Prefs.template(this@MainActivity)) }
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setView(view)
            .setPositiveButton("Save") { _, _ ->
                Prefs.save(this, name.text.toString(), bkash.text.toString(), template.text.toString())
                toast("Saved")
            }
            .setNeutralButton("Reset message") { _, _ ->
                Prefs.save(this, name.text.toString(), bkash.text.toString(), Prefs.DEFAULT_TEMPLATE)
                toast("Reminder message reset")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- helpers ----------

    private fun confirm(message: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton("Yes") { _, _ -> onYes() }
            .setNegativeButton("No", null)
            .show()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REQ_PERMS = 1
        private const val MENU_IMPORT = 1
        private const val MENU_REMIND = 2
        private const val MENU_SETTINGS = 3
    }
}
