package com.moneymanager.app.ui

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Account
import com.moneymanager.app.data.Db
import com.moneymanager.app.data.Sadaqah
import com.moneymanager.app.util.SadaqahMath
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.epochDayOf
import com.moneymanager.app.util.startOfDayMillis
import java.time.LocalDate
import java.time.ZoneId

/**
 * Sadaqah given and intended: a private record. Never synced, never on the web dashboard; it leaves the
 * phone only by Export (CSV) or in the backup file the person saves. The year's total is hidden until tapped.
 */
class SadaqahActivity : BaseActivity() {

    private lateinit var db: Db
    private var showTotal = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sadaqah)
        db = Db.get(this)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.sadScroll))
        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.sadHero).setOnClickListener { showTotal = !showTotal; load() }
        findViewById<Button>(R.id.sadAdd).setOnClickListener { edit(null) }
        findViewById<Button>(R.id.sadExport).setOnClickListener { export() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onPause() {
        super.onPause()
        showTotal = false // hidden again when the person leaves
    }

    private fun load() {
        val items = db.listSadaqah()
        val zone = ZoneId.systemDefault()
        val total = SadaqahMath.yearTotal(items, LocalDate.now().year, zone)
        findViewById<TextView>(R.id.sadTotal).text = if (showTotal) Ui.money(total) else "••••"
        val open = items.count { !it.isGiven }
        findViewById<TextView>(R.id.sadStats).text =
            if (showTotal) getString(R.string.sadaqah_open_count, open) else getString(R.string.sadaqah_tap_show)

        val intended = items.filter { !it.isGiven }
        val given = items.filter { it.isGiven }
        findViewById<View>(R.id.sadEmpty).visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        fill(R.id.sadIntendedHead, R.id.sadIntended, intended)
        fill(R.id.sadGivenHead, R.id.sadGiven, given)
    }

    private fun fill(headId: Int, boxId: Int, items: List<Sadaqah>) {
        findViewById<View>(headId).visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        val box = findViewById<LinearLayout>(boxId)
        box.removeAllViews()
        val kinds = resources.getStringArray(R.array.sadaqah_kinds)
        for (s in items) {
            val v = layoutInflater.inflate(R.layout.row_txn, box, false)
            val kind = kinds.getOrElse(Sadaqah.KINDS.indexOf(s.kind)) { kinds[0] }
            v.findViewById<TextView>(R.id.badge).apply {
                text = kind.take(1)
                backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(if (s.isGiven) R.color.money_in else R.color.marigold))
            }
            v.findViewById<TextView>(R.id.title).text = s.recipient.ifBlank { getString(R.string.sadaqah_anonymous) }
            v.findViewById<TextView>(R.id.sub).text = listOf(dayString(epochDayOf(s.givenTs ?: s.intendedTs)), s.reason)
                .filter { it.isNotBlank() }.joinToString(", ")
            v.findViewById<TextView>(R.id.amount).apply { text = Ui.money(s.amount); setTextColor(getColor(R.color.text)) }
            v.findViewById<TextView>(R.id.tag).apply { text = kind; Ui.tint(this, R.color.primary_tint, R.color.text_soft) }
            v.setOnClickListener { actions(s) }
            box.addView(v)
        }
    }

    private fun actions(s: Sadaqah) {
        val labels = mutableListOf(getString(R.string.edit))
        if (!s.isGiven) labels += getString(R.string.sadaqah_mark_given)
        labels += getString(R.string.delete)
        AlertDialog.Builder(this)
            .setTitle(s.recipient.ifBlank { getString(R.string.sadaqah_anonymous) } + " · " + Ui.money(s.amount))
            .setItems(labels.toTypedArray()) { _, i ->
                when (labels[i]) {
                    getString(R.string.edit) -> edit(s)
                    getString(R.string.sadaqah_mark_given) -> pickAccount { acc ->
                        db.markSadaqahGiven(s.id, System.currentTimeMillis(), acc)
                        toast(getString(R.string.sadaqah_saved)); load()
                    }
                    else -> confirm(getString(R.string.confirm_delete_sadaqah), getString(R.string.delete)) { db.deleteSadaqah(s.id); load() }
                }
            }
            .show()
    }

    /** "Paid from": not recorded (null) or one of the visible accounts. */
    private fun pickAccount(onPick: (Long?) -> Unit) {
        val accounts = db.listAccounts()
        val labels = listOf(getString(R.string.paid_from_none)) + accounts.map { AccountForms.title(it) }
        AlertDialog.Builder(this)
            .setTitle(R.string.label_paid_from)
            .setItems(labels.toTypedArray()) { _, i -> onPick(if (i == 0) null else accounts[i - 1].id) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun edit(existing: Sadaqah?) {
        val view = layoutInflater.inflate(R.layout.dialog_sadaqah, null)
        val amount = view.findViewById<EditText>(R.id.sadAmount)
        val kind = view.findViewById<Spinner>(R.id.sadKind)
        val to = view.findViewById<EditText>(R.id.sadTo)
        val anon = view.findViewById<CheckBox>(R.id.sadAnon)
        val reason = view.findViewById<EditText>(R.id.sadReason)
        val date = view.findViewById<TextView>(R.id.sadDate)
        val from = view.findViewById<Spinner>(R.id.sadFrom)
        val fromLabel = view.findViewById<View>(R.id.sadFromLabel)

        var given = existing?.isGiven ?: true
        var day = epochDayOf(existing?.let { it.givenTs ?: it.intendedTs } ?: System.currentTimeMillis())
        val accounts: List<Account> = db.listAccounts()
        Ui.spinner(kind, resources.getStringArray(R.array.sadaqah_kinds).toList(), Sadaqah.KINDS.indexOf(existing?.kind ?: "sadaqah").coerceAtLeast(0))
        Ui.spinner(from, listOf(getString(R.string.paid_from_none)) + accounts.map { AccountForms.title(it) },
            existing?.accountId?.let { id -> accounts.indexOfFirst { it.id == id } + 1 } ?: 0)
        fun showGiven() { val v = if (given) View.VISIBLE else View.GONE; from.visibility = v; fromLabel.visibility = v }
        Segs.fill(view.findViewById<RadioGroup>(R.id.sadStatus),
            listOf(getString(R.string.sadaqah_given_now), getString(R.string.sadaqah_intend)), if (given) 0 else 1) { i -> given = i == 0; showGiven() }
        showGiven()
        date.text = dayString(day)
        date.setOnClickListener {
            val d = LocalDate.ofEpochDay(day)
            DatePickerDialog(this, { _, y, m, dd -> day = LocalDate.of(y, m + 1, dd).toEpochDay(); date.text = dayString(day) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
        }
        anon.setOnCheckedChangeListener { _, on -> to.isEnabled = !on; to.alpha = if (on) 0.45f else 1f; if (on) to.setText("") }
        existing?.let {
            amount.setText(it.amount.toBigDecimal().stripTrailingZeros().toPlainString())
            to.setText(it.recipient); anon.isChecked = it.recipient.isBlank(); reason.setText(it.reason)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) R.string.sadaqah_add_title else R.string.sadaqah_edit_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val amt = Ui.parseAmount(amount.text)
            if (amt == null) { amount.error = getString(R.string.err_amount); Motion.shake(amount); return@setOnClickListener }
            val k = Sadaqah.KINDS[kind.selectedItemPosition]
            val who = if (anon.isChecked) "" else to.text.toString()
            val status = if (given) Sadaqah.GIVEN else Sadaqah.INTENDED
            // Keep the time of day for today; other days are saved at noon.
            val ts = if (day == epochDayOf(System.currentTimeMillis())) System.currentTimeMillis() else startOfDayMillis(day) + 12 * 3_600_000L
            val acc = if (given && from.selectedItemPosition > 0) accounts[from.selectedItemPosition - 1].id else null
            if (existing == null) db.addSadaqah(amt, k, who, reason.text.toString(), status, ts, acc)
            else db.updateSadaqah(existing.id, amt, k, who, reason.text.toString(), status, ts, acc)
            dialog.dismiss()
            toast(getString(R.string.sadaqah_saved))
            load()
        }
    }

    private fun export() {
        val name = "Sadaqah-" + LocalDate.now() + ".csv"
        startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv").putExtra(Intent.EXTRA_TITLE, name),
            REQ_EXPORT,
        )
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_EXPORT || resultCode != RESULT_OK || uri == null) return
        val app = applicationContext
        val kinds = resources.getStringArray(R.array.sadaqah_kinds)
        val anonymous = getString(R.string.sadaqah_anonymous)
        Thread {
            val ok = runCatching {
                val csv = SadaqahMath.csv(db.listSadaqah(), { k -> kinds.getOrElse(Sadaqah.KINDS.indexOf(k)) { k } }, anonymous, ZoneId.systemDefault())
                app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(csv.toByteArray(Charsets.UTF_8)) } ?: error("no stream")
            }.isSuccess
            runOnUiThread { if (!isDestroyed) toast(getString(if (ok) R.string.sadaqah_exported else R.string.sadaqah_export_failed)) }
        }.start()
    }

    companion object {
        private const val REQ_EXPORT = 41
        fun open(ctx: Context) = ctx.startActivity(Intent(ctx, SadaqahActivity::class.java))
    }
}
