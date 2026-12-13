package com.moneymanager.app.ui

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Spinner
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Backup
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.sms.Sim
import com.moneymanager.app.sms.Sims
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.today
import java.time.LocalDate

class SettingsActivity : BaseActivity() {

    private lateinit var name: EditText
    private lateinit var bkash: EditText
    private lateinit var template: EditText
    private lateinit var preview: TextView
    private lateinit var simSpinner: Spinner
    private lateinit var langSpinner: Spinner
    private var sims: List<Sim> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.body))
        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }

        name = findViewById<EditText>(R.id.setName).apply { setText(Prefs.myName(this@SettingsActivity)) }
        bkash = findViewById<EditText>(R.id.setBkash).apply { setText(Prefs.myBkash(this@SettingsActivity)) }
        template = findViewById<EditText>(R.id.setTemplate).apply { setText(Prefs.template(this@SettingsActivity)) }
        preview = findViewById(R.id.setPreview)
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = updatePreview()
        }
        listOf(name, bkash, template).forEach { it.addTextChangedListener(watcher) }
        updatePreview()

        findViewById<Button>(R.id.setResetTemplate).setOnClickListener {
            template.setText(Prefs.defaultTemplate(this))
        }

        simSpinner = findViewById(R.id.setSim)
        loadSims()
        findViewById<TextView>(R.id.setSimHelp).setOnClickListener {
            if (!Sims.canList(this)) requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQ_PHONE)
        }

        langSpinner = findViewById(R.id.setLang)
        Ui.spinner(langSpinner, listOf(getString(R.string.lang_system), "English", "বাংলা"), LANGS.indexOf(Prefs.lang(this)).coerceAtLeast(0))

        findViewById<Button>(R.id.setSave).setOnClickListener { save() }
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
        findViewById<TextView>(R.id.setAbout).text = getString(R.string.about, version)
    }

    private fun updatePreview() {
        preview.text = Prefs.fillTemplate(
            template.text.toString().ifBlank { Prefs.defaultTemplate(this) },
            name = getString(R.string.sample_name), dueAmount = "2,000.00", total = "5,000.00",
            dueDate = dayString(today() + 3),
            myBkash = bkash.text.toString().ifBlank { getString(R.string.me) },
            myName = name.text.toString(),
        )
    }

    private fun loadSims() {
        sims = Sims.list(this)
        val labels = listOf(getString(R.string.sim_default)) + sims.map { it.label }
        val selected = sims.indexOfFirst { it.subId == Prefs.simId(this) } + 1
        Ui.spinner(simSpinner, labels, selected)
        findViewById<TextView>(R.id.setSimHelp).text = when {
            !Sims.canList(this) -> getString(R.string.sim_need_permission)
            sims.size <= 1 -> getString(R.string.sim_only_one)
            else -> getString(R.string.sim_help)
        }
        findViewById<TextView>(R.id.setSimHelp).setTextColor(
            getColor(if (!Sims.canList(this)) R.color.primary else R.color.text_soft)
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PHONE) loadSims()
    }

    private fun save() {
        Prefs.save(this, name.text.toString(), bkash.text.toString(), template.text.toString())
        val simPos = simSpinner.selectedItemPosition
        Prefs.setSimId(this, if (simPos <= 0) -1 else sims[simPos - 1].subId)
        val lang = LANGS[langSpinner.selectedItemPosition.coerceIn(0, LANGS.lastIndex)]
        toast(getString(R.string.saved))
        if (lang != Prefs.lang(this)) {
            Prefs.setLang(this, lang)
            recreate()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_BACKUP -> runInBackground({ Backup.export(applicationContext, uri); getString(R.string.backup_done) })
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
        private const val REQ_PHONE = 11
        private const val REQ_BACKUP = 12
        private const val REQ_RESTORE = 13
    }
}
