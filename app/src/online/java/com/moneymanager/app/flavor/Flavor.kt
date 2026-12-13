package com.moneymanager.app.flavor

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
import com.moneymanager.app.ui.Motion

/** Online version: an account (email/phone code) and sync with the person's own server. */
object Flavor {
    const val ONLINE = true

    /** Sync again when the app is opened if the last sync is older than this. */
    private const val AUTO_SYNC_MS = 10 * 60 * 1000L

    @Volatile private var syncing = false

    fun afterIntro(a: Activity): Intent =
        Intent(a, if (Account.signedIn(a)) MainActivity::class.java else LoginActivity::class.java)

    fun gate(a: Activity): Boolean {
        if (Account.signedIn(a)) return true
        a.startActivity(Intent(a, LoginActivity::class.java))
        a.finish()
        return false
    }

    fun onMainResume(a: BaseActivity, onDataChanged: () -> Unit) {
        if (!Account.signedIn(a) || syncing) return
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
