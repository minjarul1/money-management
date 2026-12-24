package com.moneymanager.app.ui

import android.Manifest
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.online.Online
import com.moneymanager.app.data.AutoBackup
import com.moneymanager.app.data.Backup
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.online.UpdateCheck
import com.moneymanager.app.util.Updates
import com.moneymanager.app.reminder.ReminderScheduler
import com.moneymanager.app.sms.NotificationReader
import com.moneymanager.app.sms.Sims
import com.moneymanager.app.util.Background
import com.moneymanager.app.util.ReminderTime
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.today
import java.time.LocalDate

/** Settings. Every change is saved straight away (text fields when you leave the screen). */
class SettingsActivity : BaseActivity() {

    private lateinit var name: EditText
    private lateinit var bkash: EditText
    private lateinit var cushion: EditText
    private lateinit var template: EditText
    private lateinit var preview: TextView
    private lateinit var lateTemplate: EditText
    private lateinit var latePreview: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.body))
        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }
        Online.settings(this, findViewById(R.id.modeSection))
        findViewById<View>(R.id.setSenders).setOnClickListener { SendersActivity.open(this) }
        findViewById<View>(R.id.setBackground).setOnClickListener { BackgroundSetup.show(this) }
        findViewById<View>(R.id.setAppNotices).setOnClickListener { askAppNotices() }
        findViewById<View>(R.id.setPermissions).setOnClickListener { SetupActivity.open(this) }

        // Appearance: these restart the screen so the change shows at once.
        Segs.fill(
            findViewById(R.id.setTheme),
            listOf(getString(R.string.same_as_phone), getString(R.string.theme_light), getString(R.string.theme_dark)),
            THEMES.indexOf(Prefs.theme(this)).coerceAtLeast(0),
        ) { i -> if (THEMES[i] != Prefs.theme(this)) { saveText(); Prefs.setTheme(this, THEMES[i]); recreate() } }
        Segs.fill(
            findViewById(R.id.setLang),
            listOf(getString(R.string.same_as_phone), "English", "বাংলা"),
            LANGS.indexOf(Prefs.lang(this)).coerceAtLeast(0),
        ) { i -> if (LANGS[i] != Prefs.lang(this)) { saveText(); Prefs.setLang(this, LANGS[i]); recreate() } }

        // Reminders
        val time = findViewById<TextView>(R.id.setTime)
        time.text = ReminderTime.label(Prefs.reminderMinutes(this))
        time.setOnClickListener {
            val m = Prefs.reminderMinutes(this)
            TimePickerDialog(this, { _, h, min ->
                val chosen = h * 60 + min
                Prefs.setReminderMinutes(this, chosen)
                ReminderScheduler.schedule(this)
                val saved = Prefs.reminderMinutes(this)
                time.text = ReminderTime.label(saved)
                Motion.bounce(time)
                toast(if (saved != chosen) getString(R.string.reminder_time_clamped, ReminderTime.label(saved))
                else getString(R.string.reminder_time_saved, ReminderTime.label(saved)))
            }, m / 60, m % 60, false).show()
        }
        loadSims()

        name = findViewById<EditText>(R.id.setName).apply { setText(Prefs.myName(this@SettingsActivity)) }
        bkash = findViewById<EditText>(R.id.setBkash).apply { setText(Prefs.myBkash(this@SettingsActivity)) }
        cushion = findViewById<EditText>(R.id.setCushion).apply {
            Prefs.debtCushion(this@SettingsActivity).takeIf { it > 0 }?.let { setText(it.toBigDecimal().stripTrailingZeros().toPlainString()) }
        }
        template = findViewById<EditText>(R.id.setTemplate).apply { setText(Prefs.template(this@SettingsActivity)) }
        preview = findViewById(R.id.setPreview)
        lateTemplate = findViewById<EditText>(R.id.setLateTemplate).apply { setText(Prefs.lateTemplate(this@SettingsActivity)) }
        latePreview = findViewById(R.id.setLatePreview)
        findViewById<Button>(R.id.setResetLate).setOnClickListener { lateTemplate.setText(Prefs.defaultLateTemplate(this)) }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = updatePreview()
        }
        listOf(name, bkash, template, lateTemplate).forEach { it.addTextChangedListener(watcher) }
        updatePreview()
        findViewById<Button>(R.id.setResetTemplate).setOnClickListener {
            template.setText(Prefs.defaultTemplate(this))
        }

        // Data
        findViewById<Button>(R.id.setImport).setOnClickListener { importInbox {} }
        findViewById<Button>(R.id.setRemindNow).setOnClickListener { runRemindersNow {} }
        findViewById<Button>(R.id.setBackup).setOnClickListener {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "money-manager-backup-${LocalDate.now()}.json")
            startActivityForResult(intent, REQ_BACKUP)
        }
        findViewById<Button>(R.id.setRestore).setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "application/octet-stream", "text/plain"))
            startActivityForResult(intent, REQ_RESTORE)
        }

        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        findViewById<TextView>(R.id.setAbout).text = getString(R.string.about, version) + "\n\n" + SetupActivity.authorLine(this)
        setupUpdates()
        findViewById<Button>(R.id.setAutoBackup).setOnClickListener {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "MoneyManager-backup.json")
            startActivityForResult(intent, REQ_AUTO_BACKUP)
        }
        findViewById<Button>(R.id.setAutoBackupOff).setOnClickListener { AutoBackup.turnOff(this); showAutoBackup() }
        showAutoBackup()
        if (intent.getBooleanExtra(EXTRA_ABOUT, false)) {
            val body = findViewById<View>(R.id.body)
            (body.parent as? android.widget.ScrollView)?.let { sv -> sv.post { sv.fullScroll(View.FOCUS_DOWN) } }
        }
    }

    /** Settings › Updates: the switch, what was found, and Check now / Download and install. */
    private fun setupUpdates() {
        findViewById<Switch>(R.id.setUpdates).apply {
            isChecked = Prefs.updateCheck(this@SettingsActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setUpdateCheck(this@SettingsActivity, on) }
        }
        showUpdate(null)
        findViewById<Button>(R.id.setUpdateNow).setOnClickListener { b ->
            val pending = Prefs.availableUpdate(this)
            b.isEnabled = false
            findViewById<TextView>(R.id.setUpdateStatus).setText(R.string.update_checking)
            val app = applicationContext
            Thread {
                val msg: String? = if (pending.isNotEmpty() && Updates.isNewer(UpdateCheck.currentVersion(app), pending)) {
                    when (UpdateCheck.install(this)) {
                        UpdateCheck.Outcome.STARTED -> getString(R.string.update_started)
                        UpdateCheck.Outcome.NEED_PERMISSION -> getString(R.string.update_need_permission)
                        UpdateCheck.Outcome.NO_CHECKSUM -> getString(R.string.update_no_checksum)
                        UpdateCheck.Outcome.BAD_CHECKSUM -> getString(R.string.update_bad_checksum)
                        UpdateCheck.Outcome.BAD_SIGNATURE -> getString(R.string.update_bad_signature)
                        UpdateCheck.Outcome.NO_UPDATE -> { Prefs.setAvailableUpdate(app, ""); null }
                        UpdateCheck.Outcome.FAILED -> getString(R.string.update_failed)
                    }
                } else {
                    if (runCatching { UpdateCheck.checkNow(app) }.isFailure) getString(R.string.update_failed) else null
                }
                runOnUiThread { if (!isDestroyed) { b.isEnabled = true; showUpdate(msg) } }
            }.start()
        }
    }

    /** Settings › Data: is auto-backup on, when it last ran, or why it stopped. */
    private fun showAutoBackup() {
        val on = AutoBackup.uri(this) != null
        val err = Prefs.autoBackupError(this)
        val last = Prefs.lastAutoBackup(this)
        findViewById<TextView>(R.id.setAutoBackupStatus).text = when {
            !on -> getString(R.string.auto_backup_help)
            err.isNotEmpty() -> getString(R.string.auto_backup_failed)
            last > 0 -> getString(R.string.auto_backup_last, com.moneymanager.app.util.timeString(last))
            else -> getString(R.string.auto_backup_help)
        }
        findViewById<Button>(R.id.setAutoBackup).setText(if (on) R.string.auto_backup_change else R.string.auto_backup_choose)
        findViewById<View>(R.id.setAutoBackupOff).visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun showUpdate(message: String?) {
        val version = UpdateCheck.currentVersion(this)
        val pending = Prefs.availableUpdate(this).takeIf { it.isNotEmpty() && Updates.isNewer(version, it) }
        findViewById<TextView>(R.id.setUpdateStatus).text = message
            ?: if (pending != null) getString(R.string.update_found, pending.removePrefix("v")) else getString(R.string.update_none, version)
        findViewById<Button>(R.id.setUpdateNow).text =
            if (pending != null) getString(R.string.update_install, pending.removePrefix("v")) else getString(R.string.update_check_now)
    }

    override fun onResume() {
        super.onResume()
        findViewById<Button>(R.id.setAppNotices).setText(
            if (NotificationReader.isEnabled(this)) R.string.an_title_on else R.string.an_title)
    }

    /** Explains, then opens the system page for notification access (bKash / CellFin app notifications). */
    private fun askAppNotices() {
        val on = NotificationReader.isEnabled(this)
        val msg = if (on) getString(R.string.an_on) else getString(R.string.an_intro) + "\n\n" + getString(R.string.an_restricted)
        AlertDialog.Builder(this)
            .setTitle(R.string.an_title)
            .setMessage(msg)
            .setPositiveButton(R.string.an_open) { _, _ -> NotificationReader.openSettings(this) }
            .apply { if (!on) setNeutralButton(R.string.bg_appinfo_btn) { _, _ -> Background.openAppInfo(this@SettingsActivity) } }
            .setNegativeButton(R.string.bg_later, null)
            .show()
    }

    override fun onPause() {
        super.onPause()
        saveText()
    }

    private fun saveText() {
        if (!::name.isInitialized) return
        Prefs.save(this, name.text.toString(), bkash.text.toString(), template.text.toString())
        Prefs.saveLateTemplate(this, lateTemplate.text.toString())
        Prefs.setDebtCushion(this, Ui.parseAmount(cushion.text) ?: 0.0)
    }

    private fun updatePreview() {
        if (!::latePreview.isInitialized) return
        val me = bkash.text.toString().ifBlank { getString(R.string.me) }
        preview.text = Prefs.fillTemplate(
            template.text.toString().ifBlank { Prefs.defaultTemplate(this) },
            name = getString(R.string.sample_name), dueAmount = "2,000.00", total = "5,000.00",
            dueDate = dayString(today() + 3), myBkash = me, myName = name.text.toString(),
        )
        latePreview.text = Prefs.fillTemplate(
            lateTemplate.text.toString().ifBlank { Prefs.defaultLateTemplate(this) },
            name = getString(R.string.sample_name), dueAmount = "2,000.00", total = "5,000.00",
            dueDate = dayString(today() - 4), myBkash = me, myName = name.text.toString(), daysLate = "4",
        )
    }

    private fun loadSims() {
        Segs.sims(this, findViewById<RadioGroup>(R.id.setSims), Prefs.simSlot(this),
            askPermission = { requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQ_PHONE) },
        ) { slot ->
            Prefs.setSimSlot(this, slot)
            if (slot == 0 || Sims.canList(this)) {
                toast(Sims.describe(this, slot)?.let { getString(R.string.sim_saved, it) } ?: getString(R.string.sim_saved_default))
            }
            updateSimHelp()
        }
        updateSimHelp()
    }

    private fun updateSimHelp() {
        val help = findViewById<TextView>(R.id.setSimHelp)
        val slot = Prefs.simSlot(this)
        help.text = when {
            slot > 0 && !Sims.canList(this) -> getString(R.string.sim_need_permission)
            slot > 0 && Sims.inSlot(this, slot) == null -> getString(R.string.sim_slot_empty, slot)
            slot > 0 -> getString(R.string.sim_help_chosen, Sims.describe(this, slot))
            else -> getString(R.string.sim_help)
        }
        help.setTextColor(getColor(if (slot > 0 && Sims.inSlot(this, slot) == null) R.color.money_out else R.color.text_soft))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PHONE) loadSims()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_BACKUP -> runInBackground({ Backup.export(applicationContext, uri); getString(R.string.backup_done) })
            REQ_AUTO_BACKUP -> runInBackground({
                val ok = AutoBackup.choose(applicationContext, uri)
                runOnUiThread { if (!isDestroyed) showAutoBackup() }
                getString(if (ok) R.string.auto_backup_done else R.string.auto_backup_failed)
            })
            REQ_RESTORE -> confirm(getString(R.string.restore_confirm), getString(R.string.restore)) {
                runInBackground({
                    val r = Backup.import(applicationContext, uri)
                    getString(R.string.restore_done, r.txns, r.loans)
                })
            }
        }
    }

    private fun runInBackground(work: () -> String) {
        val busy = listOf(R.id.setBackup, R.id.setRestore).map { findViewById<View>(it) }
        busy.forEach { it.isEnabled = false }
        Thread {
            val msg = try { work() } catch (e: Exception) { getString(R.string.file_error) }
            runOnUiThread {
                if (!isDestroyed) {
                    busy.forEach { it.isEnabled = true }
                    toast(msg)
                }
            }
        }.start()
    }

    companion object {
        private val LANGS = listOf("", "en", "bn")
        private val THEMES = listOf("", "light", "dark")
        private const val REQ_PHONE = 11
        private const val REQ_BACKUP = 12
        private const val REQ_RESTORE = 13
        private const val REQ_AUTO_BACKUP = 14
        /** Opened from the "update available" notification: scroll to Updates. */
        const val EXTRA_ABOUT = "about"
    }
}
