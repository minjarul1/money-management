package com.moneymanager.app.online

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.ui.BaseActivity
import com.moneymanager.app.ui.MainActivity
import com.moneymanager.app.ui.ModeActivity
import com.moneymanager.app.ui.Motion
import com.moneymanager.app.ui.Segs
import com.moneymanager.app.ui.SetupActivity

/**
 * Offline / online mode. Offline never touches the network.
 * Online = an account (email or phone code) and sync with the person's own server.
 */
object Online {

    /** Sync again when the app is opened if the last sync is older than this. */
    private const val AUTO_SYNC_MS = 10 * 60 * 1000L

    @Volatile private var syncing = false

    /** Where to go after the opening animation (or when a screen needs the mode settled first). */
    fun next(a: Activity): Intent = Intent(a, when {
        SetupActivity.needed(a) -> SetupActivity::class.java
        Account.mode(a).isEmpty() -> ModeActivity::class.java
        Account.isOnline(a) && !Account.signedIn(a) -> LoginActivity::class.java
        else -> MainActivity::class.java
    })

    fun afterIntro(a: Activity): Intent = next(a)

    /** False if the mode is not chosen yet, or online mode needs a sign-in first (that screen opens). */
    fun gate(a: Activity): Boolean {
        val n = next(a)
        if (n.component?.className == MainActivity::class.java.name) return true
        a.startActivity(n)
        a.finish()
        return false
    }

    fun onMainResume(a: BaseActivity, onDataChanged: () -> Unit) {
        if (!Account.isOnline(a) || !Account.signedIn(a) || syncing) return
        if (System.currentTimeMillis() - Account.lastSync(a) < AUTO_SYNC_MS) return
        sync(a) { r ->
            when (r) {
                is Sync.Result.Ok -> if (r.newTxns + r.newLoans > 0) onDataChanged()
                Sync.Result.SignedOut -> { a.toast(a.getString(R.string.sync_signed_out)); gate(a) }
                is Sync.Result.Failed -> Unit // shown in Settings; we try again next time
            }
        }
    }

    private fun sync(a: BaseActivity, done: (Sync.Result) -> Unit) {
        syncing = true
        Thread {
            val r = Sync.run(a.applicationContext)
            syncing = false
            a.runOnUiThread { if (!a.isDestroyed) done(r) }
        }.start()
    }

    fun settings(a: BaseActivity, host: LinearLayout) {
        host.removeAllViews()
        host.visibility = View.VISIBLE
        val v = LayoutInflater.from(a).inflate(R.layout.settings_account, host, true)
        val online = Account.isOnline(a)
        Segs.fill(
            v.findViewById(R.id.accMode),
            listOf(a.getString(R.string.mode_offline), a.getString(R.string.mode_online)),
            if (online) 1 else 0,
        ) { i ->
            if (i == 1 && !Account.isOnline(a)) {
                Account.setMode(a, Account.ONLINE)
                toLogin(a)
            } else if (i == 0 && Account.isOnline(a)) {
                a.confirm(a.getString(R.string.mode_go_offline_confirm), a.getString(R.string.mode_go_offline)) {
                    val token = Account.token(a)
                    val server = Account.server(a)
                    if (token != null) Thread { runCatching { Api.call(server, "POST", "/api/logout", org.json.JSONObject(), token) } }.start()
                    Account.signOut(a)
                    Account.setMode(a, Account.OFFLINE)
                    a.toast(a.getString(R.string.mode_now_offline))
                    settings(a, host)
                }
            }
        }
        v.findViewById<TextView>(R.id.accModeHelp).setText(if (online) R.string.mode_online_desc else R.string.mode_offline_desc)
        val signedIn = online && Account.signedIn(a)
        v.findViewById<View>(R.id.accCard).visibility = if (signedIn) View.VISIBLE else View.GONE
        v.findViewById<View>(R.id.accActions).visibility = if (signedIn) View.VISIBLE else View.GONE
        if (!signedIn) return
        val status = v.findViewById<TextView>(R.id.accStatus)
        val syncBtn = v.findViewById<Button>(R.id.accSync)
        val server = Account.server(a)

        v.findViewById<TextView>(R.id.accWho).text = a.getString(R.string.account_signed_in, Account.who(a))
        v.findViewById<TextView>(R.id.accServer).text = a.getString(R.string.account_server, server)
        v.findViewById<View>(R.id.accInsecure).visibility = if (Account.insecure(server)) View.VISIBLE else View.GONE

        fun showStatus() {
            val last = Account.lastSync(a)
            val err = Account.lastError(a)
            status.text = when {
                err != null -> a.getString(R.string.sync_failed, err)
                last == 0L -> a.getString(R.string.sync_never)
                else -> a.getString(R.string.sync_last, DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))
            }
            status.setTextColor(a.getColor(if (err != null) R.color.money_out else R.color.text_soft))
        }
        showStatus()

        syncBtn.setOnClickListener {
            if (syncing) return@setOnClickListener
            syncBtn.isEnabled = false
            syncBtn.setText(R.string.sync_running)
            sync(a) { r ->
                syncBtn.isEnabled = true
                syncBtn.setText(R.string.sync_now)
                showStatus()
                when (r) {
                    is Sync.Result.Ok -> { Motion.bounce(syncBtn); a.toast(a.getString(R.string.sync_done, r.newTxns, r.newLoans)) }
                    Sync.Result.SignedOut -> { a.toast(a.getString(R.string.sync_signed_out)); toLogin(a) }
                    is Sync.Result.Failed -> a.toast(LoginActivity.errorText(a, r.error))
                }
            }
        }

        v.findViewById<Button>(R.id.accWeb).setOnClickListener {
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(server))) }
            catch (e: ActivityNotFoundException) { a.toast(server) }
        }

        v.findViewById<Button>(R.id.accSignOut).setOnClickListener {
            a.confirm(a.getString(R.string.sign_out_confirm), a.getString(R.string.sign_out)) {
                val token = Account.token(a)
                Thread { runCatching { Api.call(server, "POST", "/api/logout", org.json.JSONObject(), token) } }.start()
                Account.signOut(a)
                toLogin(a)
            }
        }

        v.findViewById<Button>(R.id.accDelete).setOnClickListener {
            a.confirm(a.getString(R.string.delete_account_confirm), a.getString(R.string.delete_account)) {
                val token = Account.token(a)
                Thread {
                    val r = runCatching { Api.call(server, "DELETE", "/api/account", org.json.JSONObject(), token) }
                    a.runOnUiThread {
                        if (r.isSuccess) {
                            Account.signOut(a)
                            a.toast(a.getString(R.string.account_deleted))
                            toLogin(a)
                        } else {
                            a.toast(LoginActivity.errorText(a, r.exceptionOrNull() as Exception))
                        }
                    }
                }.start()
            }
        }
    }

    private fun toLogin(a: Activity) {
        a.startActivity(Intent(a, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        a.finish()
    }
}
