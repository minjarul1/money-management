package com.moneymanager.app.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Db
import com.moneymanager.app.sms.Banks
import com.moneymanager.app.sms.InboxImporter
import com.moneymanager.app.sms.SenderScan
import com.moneymanager.app.util.timeString

/**
 * "Find bank SMS": shows money messages from senders the app does not read yet (so the person can see
 * and check them), lets them track a sender (optionally picking the bank from the built-in list), add a
 * single message as a transaction, add a sender by hand, and stop tracking one.
 */
class SendersActivity : BaseActivity() {

    private lateinit var db: Db
    private lateinit var found: LinearLayout
    private lateinit var tracked: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_senders)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.body))
        db = Db.get(this)
        found = findViewById(R.id.sndFound)
        tracked = findViewById(R.id.sndTracked)
        status = findViewById(R.id.sndStatus)
        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.sndAdd).setOnClickListener { addByHand() }
        findViewById<Button>(R.id.sndBanks).setOnClickListener { showBankList() }
        findViewById<TextView>(R.id.sndIntro).text =
            getString(R.string.snd_intro, resources.getQuantityString(R.plurals.snd_bank_count, Banks.ALL.size, Banks.ALL.size))
        showTracked()
        scan()
    }

    // ---------- found in the inbox ----------

    private fun scan() {
        found.removeAllViews()
        if (!has(Manifest.permission.READ_SMS)) { status.setText(R.string.snd_need_sms); return }
        status.setText(R.string.snd_scanning)
        val trusted = db.trusted()
        Thread {
            val list = SenderScan.scan(applicationContext, trusted)
            runOnUiThread { if (!isDestroyed) showFound(list) }
        }.start()
    }

    private fun showFound(list: List<SenderScan.Candidate>) {
        found.removeAllViews()
        status.text = if (list.isEmpty()) getString(R.string.snd_found_none) else getString(R.string.snd_found_some)
        list.forEachIndexed { i, c ->
            val v = layoutInflater.inflate(R.layout.item_sender, found, false)
            val bank = c.bank ?: c.named
            v.findViewById<TextView>(R.id.sTitle).text = bank?.let { "${c.sender} · ${it.name}" } ?: c.sender
            v.findViewById<TextView>(R.id.sMeta).text =
                resources.getQuantityString(R.plurals.snd_count, c.count, c.count) + " · " + timeString(c.lastTs)
            v.findViewById<TextView>(R.id.sBody).text = c.lastBody
            v.findViewById<View>(R.id.sWarn).visibility = if (c.mobile) View.VISIBLE else View.GONE
            v.findViewById<Button>(R.id.sMain).apply {
                setText(R.string.snd_track)
                setOnClickListener { chooseName(c.sender, bank?.name) { name -> track(c.sender, name, c.mobile) } }
            }
            v.findViewById<Button>(R.id.sSecond).apply {
                setText(R.string.snd_add_one)
                setOnClickListener {
                    Forms.newTxn(this@SendersActivity, Forms.FromSms(c.sender, c.lastBody, c.lastTs, -1)) { scan() }
                }
            }
            found.addView(v)
            Motion.rise(v, 40L * i.coerceAtMost(8))
        }
    }

    // ---------- tracked by hand ----------

    private fun showTracked() {
        tracked.removeAllViews()
        val list = db.listTrusted()
        findViewById<View>(R.id.sndTrackedEmpty).visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        for (t in list) {
            val v = layoutInflater.inflate(R.layout.item_sender, tracked, false)
            v.findViewById<TextView>(R.id.sTitle).text = t.name
            v.findViewById<TextView>(R.id.sMeta).text = getString(R.string.snd_sender_is, t.sender)
            v.findViewById<View>(R.id.sBody).visibility = View.GONE
            v.findViewById<View>(R.id.sWarn).visibility = if (Banks.isMobileNumber(t.sender)) View.VISIBLE else View.GONE
            v.findViewById<Button>(R.id.sMain).visibility = View.GONE
            v.findViewById<Button>(R.id.sSecond).apply {
                setText(R.string.snd_stop)
                setOnClickListener {
                    confirm(getString(R.string.snd_stop_confirm, t.name), getString(R.string.snd_stop)) {
                        db.removeTrusted(t.key)
                        showTracked()
                        scan()
                    }
                }
            }
            tracked.addView(v)
        }
    }

    /** Saves the sender, then reads the inbox again so its past messages appear at once. */
    private fun track(sender: String, name: String, mobile: Boolean) {
        val go = {
            db.addTrusted(sender, name)
            showTracked()
            status.setText(R.string.snd_importing)
            Thread {
                val n = InboxImporter.import(applicationContext)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    toast(resources.getQuantityString(R.plurals.snd_imported, n, n, name))
                    scan()
                }
            }.start()
        }
        if (mobile) confirm(getString(R.string.snd_mobile_confirm, sender), getString(R.string.snd_track)) { go() } else go()
    }

    private fun addByHand() {
        val pad = (22 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            hint = getString(R.string.snd_add_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine()
        }
        val box = LinearLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        val d = AlertDialog.Builder(this)
            .setTitle(R.string.snd_add)
            .setMessage(R.string.snd_add_help)
            .setView(box)
            .setPositiveButton(R.string.next, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val sender = input.text.toString().trim()
            if (Banks.key(sender).isEmpty()) { Motion.shake(input); return@setOnClickListener }
            d.dismiss()
            chooseName(sender, Banks.find(sender)?.name) { name -> track(sender, name, Banks.isMobileNumber(sender)) }
        }
    }

    /** Which bank is this? Pick from the list (suggested one first) or type a name. */
    private fun chooseName(sender: String, suggested: String?, onName: (String) -> Unit) {
        val names = Banks.ALL.map { it.name }.sorted().toMutableList()
        suggested?.let { names.remove(it); names.add(0, it) }
        val other = getString(R.string.snd_other_name)
        names.add(0, other)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.snd_which_bank, sender))
            .setItems(names.toTypedArray()) { _, i ->
                if (i == 0) typeName(sender, onName) else onName(names[i])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun typeName(sender: String, onName: (String) -> Unit) {
        val pad = (22 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply { setText(sender); setSelectAllOnFocus(true); inputType = InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_CLASS_TEXT }
        val box = LinearLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        AlertDialog.Builder(this)
            .setTitle(R.string.snd_name_title)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ -> input.text.toString().trim().ifEmpty { sender }.let(onName) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showBankList() {
        val lines = Banks.ALL.sortedBy { it.name }.map { b -> "${b.name}  —  ${b.keys.joinToString(", ")}" }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.snd_bank_list_title, Banks.ALL.size))
            .setItems(lines.toTypedArray(), null)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    companion object {
        fun open(ctx: Context) = ctx.startActivity(Intent(ctx, SendersActivity::class.java))
    }
}
