package com.moneymanager.app.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.online.Online
import com.moneymanager.app.sms.NotificationReader
import com.moneymanager.app.util.Background

/**
 * Asks for every permission, each with the reason it is needed, and for agreement to the privacy policy
 * (required once per [POLICY_VERSION]). Shown on first run before the mode choice, and from
 * Settings › Permissions & privacy ([open]). Every permission stays optional: the app works with what
 * is allowed.
 */
class SetupActivity : BaseActivity() {

    private class Perm(
        val title: Int, val why: Int, val granted: () -> Boolean, val ask: () -> Unit,
        var allow: Button? = null, var done: View? = null,
    )

    private lateinit var perms: List<Perm>
    private var fromSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.body))
        fromSettings = intent.getBooleanExtra(EXTRA_SETTINGS, false)

        perms = buildList {
            add(Perm(R.string.perm_sms, R.string.perm_sms_why, { has(*SMS) }, { request(*SMS) }))
            if (Build.VERSION.SDK_INT >= 33) {
                add(Perm(R.string.perm_notif, R.string.perm_notif_why,
                    { has(Manifest.permission.POST_NOTIFICATIONS) }, { request(Manifest.permission.POST_NOTIFICATIONS) }))
            }
            add(Perm(R.string.perm_phone, R.string.perm_phone_why,
                { has(Manifest.permission.READ_PHONE_STATE) }, { request(Manifest.permission.READ_PHONE_STATE) }))
            add(Perm(R.string.perm_apps, R.string.perm_apps_why,
                { NotificationReader.isEnabled(this@SetupActivity) }, { askAppNotices() }))
            add(Perm(R.string.perm_battery, R.string.perm_battery_why,
                { !Background.batteryRestricted(this@SetupActivity) }, { Background.openBattery(this@SetupActivity) }))
        }
        val rows = findViewById<LinearLayout>(R.id.setupRows)
        val inflater = LayoutInflater.from(this)
        perms.forEachIndexed { i, p ->
            val v = inflater.inflate(R.layout.item_permission, rows, false)
            v.findViewById<TextView>(R.id.pTitle).setText(p.title)
            v.findViewById<TextView>(R.id.pWhy).setText(p.why)
            p.allow = v.findViewById<Button>(R.id.pAllow).apply { setOnClickListener { p.ask() } }
            p.done = v.findViewById(R.id.pDone)
            rows.addView(v)
            Motion.rise(v, 80L + i * 60)
        }
        findViewById<View>(R.id.setupAll).setOnClickListener { allowAll() }

        findViewById<View>(R.id.setupPolicyLink).setOnClickListener { showPolicy(this) }
        val agree = findViewById<CheckBox>(R.id.setupAgree)
        val go = findViewById<Button>(R.id.setupContinue)
        agree.isChecked = Prefs.policyVersion(this) >= POLICY_VERSION
        go.isEnabled = agree.isChecked
        go.alpha = if (agree.isChecked) 1f else 0.45f
        agree.setOnCheckedChangeListener { _, on -> go.isEnabled = on; go.alpha = if (on) 1f else 0.45f }
        if (fromSettings) go.setText(R.string.setup_done)
        go.setOnClickListener {
            Prefs.setPolicyVersion(this, POLICY_VERSION)
            if (!fromSettings) startActivity(Online.next(this))
            finish()
        }

        findViewById<TextView>(R.id.setupAuthor).text = authorLine(this)
        findViewById<android.widget.Switch>(R.id.setupUpdates).apply {
            isChecked = Prefs.updateCheck(this@SetupActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setUpdateCheck(this@SetupActivity, on) }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        for (p in perms) {
            val ok = p.granted()
            p.allow?.visibility = if (ok) View.GONE else View.VISIBLE
            p.done?.visibility = if (ok) View.VISIBLE else View.GONE
        }
        findViewById<View>(R.id.setupAll).visibility = if (perms.all { it.granted() }) View.GONE else View.VISIBLE
    }

    /** All the ordinary permissions in one system dialog; the battery page follows when it returns. */
    private fun allowAll() {
        val missing = buildList {
            addAll(SMS); add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filterNot { has(it) }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), REQ_ALL) else afterAll()
    }

    private fun afterAll() {
        refresh()
        when {
            !NotificationReader.isEnabled(this) -> askAppNotices()
            Background.batteryRestricted(this) -> Background.openBattery(this)
        }
    }

    /** Notification access is a system page, not a dialog: say why first, and how to get past "Restricted". */
    private fun askAppNotices() {
        AlertDialog.Builder(this)
            .setTitle(R.string.an_title)
            .setMessage(getString(R.string.an_intro) + "\n\n" + getString(R.string.an_restricted))
            .setPositiveButton(R.string.an_open) { _, _ -> NotificationReader.openSettings(this) }
            .setNeutralButton(R.string.bg_appinfo_btn) { _, _ -> Background.openAppInfo(this) }
            .setNegativeButton(R.string.bg_later, null)
            .show()
    }

    private fun has(vararg p: String) = p.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun request(vararg p: String) = requestPermissions(arrayOf(*p), REQ_ONE)

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_ALL) afterAll() else refresh()
    }

    companion object {
        /** Raise when the privacy policy changes, so everyone is asked to agree again. */
        const val POLICY_VERSION = 2
        private const val REQ_ALL = 41
        private const val REQ_ONE = 42
        private const val EXTRA_SETTINGS = "from_settings"
        private val SMS = arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS)

        fun needed(a: Activity) = Prefs.policyVersion(a) < POLICY_VERSION

        fun open(a: Activity) = a.startActivity(Intent(a, SetupActivity::class.java).putExtra(EXTRA_SETTINGS, true))

        fun showPolicy(a: Activity) {
            AlertDialog.Builder(a)
                .setTitle(R.string.policy_title)
                .setMessage(a.getString(R.string.policy_text) + "\n\n" + authorLine(a))
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }

        /** "Made by … · GitHub … · Support …" (the support line only when one is set). */
        fun authorLine(a: Activity): String {
            val donate = a.getString(R.string.author_donate)
            return a.getString(R.string.author_line, a.getString(R.string.author_name), a.getString(R.string.author_github)) +
                if (donate.isBlank()) "" else "\n" + a.getString(R.string.author_support, donate)
        }
    }
}
