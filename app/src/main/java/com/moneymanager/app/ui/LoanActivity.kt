package com.moneymanager.app.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Loan
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.reminder.ReminderEngine
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.timeString

/** One loan: how much is left, actions, automatic reminders and the full history. */
class LoanActivity : BaseActivity() {

    private lateinit var db: Db
    private var loanId = -1L
    private lateinit var loan: Loan
    private var firstBind = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_loan)
        db = Db.get(this)
        loanId = intent.getLongExtra(EXTRA_ID, -1)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.body))

        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.edit).setOnClickListener { Forms.loan(this, loan) { bind() } }
        findViewById<Button>(R.id.repay).setOnClickListener { repay() }
        // For money I borrowed these two become "Send money" and "Call": nothing is ever sent to a lender.
        findViewById<Button>(R.id.remindSms).setOnClickListener { if (loan.isBorrowed) sendMoney() else smsReminder() }
        findViewById<Button>(R.id.remindEmail).setOnClickListener { if (loan.isBorrowed) call() else emailReminder() }
        findViewById<Button>(R.id.changePlan).setOnClickListener { Forms.plan(this, loan) { bind() } }
        findViewById<Button>(R.id.delete).setOnClickListener {
            confirm(getString(R.string.confirm_delete_loan, loan.name), getString(R.string.delete)) {
                db.deleteLoan(loan.id)
                finish()
            }
        }
        findViewById<Switch>(R.id.autoSwitch).setOnCheckedChangeListener { _, on ->
            if (loan.isBorrowed) {
                if (on != loan.selfRemind) {
                    db.setSelfRemind(loan.id, on)
                    com.moneymanager.app.reminder.ReminderScheduler.schedule(this)
                    bind()
                }
            } else if (on != loan.remindersOn) {
                db.setReminders(loan.id, on)
                com.moneymanager.app.reminder.ReminderScheduler.schedule(this)
                bind()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        bind()
    }

    private fun bind() {
        loan = db.getLoan(loanId) ?: run { finish(); return }
        val l = loan
        findViewById<TextView>(R.id.loanName).text = l.name
        findViewById<TextView>(R.id.loanLabel).text = getString(when {
            l.isBorrowed && l.isPaid -> R.string.debt_paid_label
            l.isBorrowed -> R.string.debt_left_label
            l.isPaid -> R.string.loan_paid_label
            else -> R.string.loan_left_label
        })

        val progress = if (l.amount <= 0) 0 else ((l.paid / l.amount) * 1000).toInt().coerceIn(0, 1000)
        val bar = findViewById<ProgressBar>(R.id.loanProgress)
        if (bar.progress != progress) Motion.fill(bar, progress, if (firstBind) 250 else 0) // fills up on open and after a repayment
        val remainingView = findViewById<TextView>(R.id.loanRemaining)
        Motion.countUp(remainingView, if (l.isPaid) l.amount else l.remaining, Ui::money)
        if (firstBind) { Motion.rise(findViewById(R.id.body), 120); firstBind = false }
        findViewById<TextView>(R.id.loanPaid).text =
            getString(R.string.loan_paid_of, Ui.money(l.paid), Ui.money(l.amount))
        findViewById<TextView>(R.id.loanStatus).apply {
            text = Ui.loanStatus(this@LoanActivity, l) + if (!l.isPaid && l.hasDueDate && Ui.loanState(l) != Ui.LoanState.DUE_TODAY) "  ${Prefs.dueText(l.dueDay, l.dueMinutes)}" else ""
            val (bg, fg) = when (Ui.loanState(l)) {
                Ui.LoanState.PAID -> R.color.in_tint to R.color.money_in
                Ui.LoanState.OVERDUE -> R.color.danger_tint to R.color.money_out
                Ui.LoanState.DUE_TODAY, Ui.LoanState.SOON -> R.color.marigold_tint to R.color.due_text
                Ui.LoanState.LATER -> R.color.ink_raised to R.color.on_ink
            }
            Ui.tint(this, bg, fg)
        }

        findViewById<Button>(R.id.repay).visibility = if (l.isPaid) View.GONE else View.VISIBLE
        findViewById<Button>(R.id.remindSms).isEnabled = !l.isPaid && l.phone.isNotBlank()
        findViewById<Button>(R.id.remindSms).alpha = if (!l.isPaid && l.phone.isNotBlank()) 1f else 0.45f
        findViewById<Button>(R.id.remindEmail).isEnabled = !l.isPaid && l.email.isNotBlank()
        findViewById<Button>(R.id.remindEmail).alpha = if (!l.isPaid && l.email.isNotBlank()) 1f else 0.45f

        val sw = findViewById<Switch>(R.id.autoSwitch)
        if (!l.isBorrowed) sw.isChecked = l.remindersOn // borrowed: set in bindBorrowed (the listener would save it)
        sw.isEnabled = !l.isPaid && l.phone.isNotBlank()
        findViewById<TextView>(R.id.autoHelp).text = when {
            l.isPaid -> getString(R.string.auto_help_paid)
            l.phone.isBlank() -> getString(R.string.auto_help_no_phone)
            !l.remindersOn -> getString(R.string.auto_help_off)
            else -> Ui.planSummary(this, l.plan, l.dueDay, l.dueMinutes) +
                if (l.message.isNotBlank()) "\n" + getString(R.string.sum_custom_msg) else ""
        }
        findViewById<Button>(R.id.changePlan).visibility = if (!l.isPaid && l.phone.isNotBlank()) View.VISIBLE else View.GONE

        if (l.isBorrowed) bindBorrowed(l)

        findViewById<TextView>(R.id.contact).text = buildString {
            append(getString(R.string.contact_phone, l.phone.ifBlank { "–" }))
            if (l.email.isNotBlank()) append('\n').append(getString(R.string.contact_email, l.email))
            if (l.note.isNotBlank()) append('\n').append(getString(R.string.contact_note, l.note))
        }
        bindHistory(l)
    }

    /** Money I borrowed: my own actions and reminders to me only. */
    private fun bindBorrowed(l: Loan) {
        findViewById<Button>(R.id.repay).setText(R.string.debt_pay_back)
        val hasPhone = !l.isPaid && l.phone.isNotBlank()
        findViewById<Button>(R.id.remindSms).apply { setText(R.string.debt_send_money); isEnabled = !l.isPaid; alpha = if (!l.isPaid) 1f else 0.45f }
        findViewById<Button>(R.id.remindEmail).apply { setText(R.string.debt_call); isEnabled = hasPhone; alpha = if (hasPhone) 1f else 0.45f }
        val sw = findViewById<Switch>(R.id.autoSwitch)
        sw.setText(R.string.debt_remind_me)
        sw.isChecked = l.selfRemind
        sw.isEnabled = !l.isPaid
        findViewById<TextView>(R.id.autoHelp).text = when {
            l.isPaid -> getString(R.string.auto_help_paid)
            !l.selfRemind -> getString(R.string.debt_help_off)
            else -> getString(R.string.debt_help_on, l.name) +
                if (l.hasDueDate) "\n" + Ui.planSummary(this, l.plan, l.dueDay, l.dueMinutes) else ""
        }
        findViewById<Button>(R.id.changePlan).visibility = if (!l.isPaid && l.selfRemind && l.hasDueDate) View.VISIBLE else View.GONE
    }

    /** Opens the bKash app (if installed) or the dialer with the lender's number. */
    private fun sendMoney() {
        val bkash = packageManager.getLaunchIntentForPackage("com.bKash.customerapp")
        if (bkash != null) { startActivity(bkash); return }
        toast(getString(R.string.no_bkash_app))
        call()
    }

    private fun call() {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + loan.phone)))
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.sms_failed))
        }
    }

    private class Event(val ts: Long, val title: String, val sub: String, val amount: String?, val dot: Int, val amountColor: Int, val detail: String?)

    private fun bindHistory(l: Loan) {
        val events = mutableListOf<Event>()
        events += Event(l.createdTs, getString(if (l.isBorrowed) R.string.ev_borrowed else R.string.ev_lent), timeString(l.createdTs), Ui.money(l.amount), R.color.text_soft, R.color.text, null)
        for (r in db.listRepayments(l.id)) {
            events += Event(
                r.ts, getString(if (l.isBorrowed) R.string.ev_paid_back else R.string.ev_repaid),
                timeString(r.ts) + ", " + getString(if (r.fromSms) R.string.ev_from_sms else R.string.ev_by_hand),
                "+" + Ui.money(r.amount), R.color.money_in, R.color.money_in, null,
            )
        }
        for (e in db.listReminderLog(l.id)) {
            val (label, dot) = when (e.status) {
                Db.STATUS_DELIVERED -> R.string.st_delivered to R.color.money_in
                Db.STATUS_SENT -> R.string.st_sent to R.color.primary
                Db.STATUS_FAILED -> R.string.st_failed to R.color.money_out
                else -> R.string.st_sending to R.color.marigold
            }
            events += Event(
                e.ts, getString(if (e.channel == "email") R.string.ev_email else R.string.ev_sms),
                timeString(e.ts) + ", " + if (e.channel == "email") getString(R.string.st_opened_mail) else getString(label),
                null, if (e.channel == "email") R.color.primary else dot, R.color.text, e.message,
            )
        }
        val box = findViewById<LinearLayout>(R.id.history)
        box.removeAllViews()
        for (ev in events.sortedByDescending { it.ts }) {
            val v = layoutInflater.inflate(R.layout.row_history, box, false)
            v.findViewById<View>(R.id.histDot).backgroundTintList = ColorStateList.valueOf(getColor(ev.dot))
            v.findViewById<TextView>(R.id.histTitle).text = ev.title
            v.findViewById<TextView>(R.id.histSub).text = ev.sub
            v.findViewById<TextView>(R.id.histAmount).apply {
                text = ev.amount ?: ""
                setTextColor(getColor(ev.amountColor))
            }
            if (ev.detail != null) {
                v.setOnClickListener {
                    AlertDialog.Builder(this).setTitle(ev.title).setMessage(ev.detail).setPositiveButton(R.string.close, null).show()
                }
            } else {
                v.isClickable = false
                v.background = null
            }
            box.addView(v)
        }
    }

    private fun repay() {
        val title = getString(if (loan.isBorrowed) R.string.debt_pay_title else R.string.repay_title, loan.name)
        Forms.amount(this, title, getString(R.string.repay_label), loan.remaining) { amt ->
            db.addRepayment(loan.id, amt, null)
            toast(getString(R.string.repay_saved))
            bind()
        }
    }

    private fun smsReminder() {
        val text = Prefs.reminderText(this, loan)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.send_to_sim, loan.phone, simName(Prefs.simSlot(this))))
            .setMessage(text)
            .setPositiveButton(R.string.send_sms) { _, _ ->
                val ok = ReminderEngine.sendSms(this, loan, text)
                toast(getString(if (ok) R.string.reminder_sent else R.string.sms_failed))
                bind()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun emailReminder() {
        val text = Prefs.reminderText(this, loan)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(loan.email))
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.email_subject))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(intent)
            db.logReminder(loan.id, "email", Db.STATUS_SENT, text)
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.no_email_app))
        }
    }

    companion object {
        const val EXTRA_ID = "loan_id"
    }
}
