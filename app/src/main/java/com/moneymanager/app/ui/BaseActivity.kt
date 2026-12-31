package com.moneymanager.app.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import com.moneymanager.app.R
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.reminder.ReminderEngine
import com.moneymanager.app.sms.InboxImporter
import com.moneymanager.app.sms.SmsParser
import com.moneymanager.app.util.Lang

/** Shared by every screen: in-app language, edge-to-edge layout, contact picker, common actions. */
abstract class BaseActivity : Activity() {

    private var langAtCreate = ""
    private var contactCallback: ((name: String, phone: String) -> Unit)? = null
    private var contactUri: Uri? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        langAtCreate = lookKey()
    }

    override fun onResume() {
        super.onResume()
        if (lookKey() != langAtCreate) recreate()
    }

    /** Language + theme: when either changes in Settings, open screens restart to show it. */
    private fun lookKey() = Prefs.lang(this) + "|" + Prefs.theme(this)

    // ---------- edge-to-edge ----------

    private val isNight: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /**
     * Draws behind the status/navigation bars: [header] gets the status bar height as extra top padding,
     * [bottom] the navigation bar height. [onIme] is told when the keyboard opens or closes.
     */
    @Suppress("DEPRECATION")
    protected fun edgeToEdge(root: View, header: View, bottom: View, onIme: ((Boolean) -> Unit)? = null) {
        val headerTop = header.paddingTop
        val bottomPad = bottom.paddingBottom
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.setSystemBarsAppearance(
                if (isNight) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS or WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS or WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            )
        } else {
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (!isNight) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (Build.VERSION.SDK_INT >= 27 && !isNight) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            window.decorView.systemUiVisibility = flags
        }
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false

        val imeThreshold = (150 * resources.displayMetrics.density).toInt()
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bars: Int
            val ime: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                top = sys.top
                bars = sys.bottom
                ime = insets.getInsets(WindowInsets.Type.ime()).bottom
            } else {
                top = insets.systemWindowInsetTop
                val b = insets.systemWindowInsetBottom
                if (b > imeThreshold) { bars = 0; ime = b } else { bars = b; ime = 0 }
            }
            header.setPadding(header.paddingLeft, headerTop + top, header.paddingRight, header.paddingBottom)
            val imeOpen = ime > bars
            bottom.setPadding(bottom.paddingLeft, bottom.paddingTop, bottom.paddingRight, bottomPad + if (imeOpen) 0 else bars)
            root.setPadding(0, 0, 0, if (imeOpen) ime else 0)
            onIme?.invoke(imeOpen)
            insets
        }
    }

    // ---------- contact picker ----------
    // Android lets the app read just the contact that was picked, without the contacts permission. Some phones
    // (seen on ColorOS / Android 8.1) block that read too: only then is READ_CONTACTS asked for, and the
    // contact already picked is read again.

    fun pickContact(callback: (name: String, phone: String) -> Unit) {
        contactCallback = callback
        contactUri = null
        try {
            startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT)
        } catch (e: ActivityNotFoundException) {
            contactCallback = null
            toast(getString(R.string.no_contacts_app))
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_CONTACT) return
        val cb = contactCallback.also { contactCallback = null } ?: return
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK || readContact(uri, cb)) return
        if (has(Manifest.permission.READ_CONTACTS)) {
            toast(getString(R.string.contact_unreadable))
        } else {
            contactCallback = cb
            contactUri = uri
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACT)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_CONTACT) return
        val cb = contactCallback.also { contactCallback = null } ?: return
        val uri = contactUri.also { contactUri = null } ?: return
        if (!has(Manifest.permission.READ_CONTACTS)) toast(getString(R.string.need_contacts_permission))
        else if (!readContact(uri, cb)) toast(getString(R.string.contact_unreadable))
    }

    /** False when the phone refused the read (an exception, no cursor or no row, depending on the phone). */
    private fun readContact(uri: Uri, cb: (name: String, phone: String) -> Unit): Boolean {
        val picked = try {
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0).orEmpty() to c.getString(1).orEmpty() else null }
        } catch (e: SecurityException) {
            null
        } ?: return false
        cb(picked.first, SmsParser.normalizePhone(picked.second))
        return true
    }

    // ---------- shared actions ----------

    fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun importInbox(onDone: () -> Unit) {
        if (!has(Manifest.permission.READ_SMS)) {
            toast(getString(R.string.need_sms_permission))
            return
        }
        toast(getString(R.string.reading_sms))
        val app = applicationContext
        Thread {
            val n = InboxImporter.import(app)
            Prefs.setImported(app)
            runOnUiThread {
                if (!isDestroyed) {
                    toast(getString(R.string.import_done, n))
                    onDone()
                }
            }
        }.start()
    }

    fun runRemindersNow(onDone: () -> Unit) {
        if (!has(Manifest.permission.SEND_SMS)) {
            toast(getString(R.string.need_sms_permission))
            return
        }
        val app = applicationContext
        Thread {
            val n = ReminderEngine.runDue(app, ignoreTime = true)
            runOnUiThread {
                if (!isDestroyed) {
                    toast(if (n == 0) getString(R.string.no_reminders_due) else getString(R.string.reminders_sent, n))
                    onDone()
                }
            }
        }.start()
    }

    /** "SIM 1 (Teletalk)" or "your default SIM", for confirmations. */
    fun simName(slot: Int): String =
        com.moneymanager.app.sms.Sims.describe(this, slot) ?: getString(R.string.sim_default_name)

    fun confirm(message: String, yes: String = getString(R.string.yes), onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton(yes) { _, _ -> onYes() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REQ_CONTACT = 77
    }
}
