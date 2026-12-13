package com.moneymanager.app.online

import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.RadioGroup
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.ui.BaseActivity
import com.moneymanager.app.ui.FolderView
import com.moneymanager.app.ui.MainActivity
import com.moneymanager.app.ui.Motion
import com.moneymanager.app.ui.Segs
import org.json.JSONObject

/** Sign in with a one-time code sent to an email address (or a phone, if the server can send SMS). */
class LoginActivity : BaseActivity() {

    private lateinit var folder: FolderView
    private lateinit var who: EditText
    private lateinit var code: EditText
    private lateinit var msg: TextView
    private lateinit var send: Button
    private lateinit var verify: Button
    private lateinit var resend: Button
    private val ui = Handler(Looper.getMainLooper())

    private var phone = false
    private var sentTo = ""
    private var waitLeft = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Account.signedIn(this)) { openApp(); return }
        setContentView(R.layout.activity_login)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.body))

        folder = findViewById(R.id.loginFolder)
        who = findViewById(R.id.loginWho)
        code = findViewById(R.id.loginCode)
        msg = findViewById(R.id.loginMsg)
        send = findViewById(R.id.loginSend)
        verify = findViewById(R.id.loginVerify)
        resend = findViewById(R.id.loginResend)

        folder.scale = 1.1f
        folder.color = getColor(R.color.folder_flap)
        folder.label = getString(R.string.login_folder_label)
        folder.papers = listOf(
            FolderView.Paper("+৳", null, getColor(R.color.money_in)),
            FolderView.Paper("−৳", null, getColor(R.color.money_out)),
            FolderView.Paper(null),
        )
        // Opening animation: the folder opens on its own shortly after the screen appears.
        ui.postDelayed({ if (!isDestroyed) folder.setOpen(true) }, 450)

        send.setOnClickListener { sendCode() }
        who.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { sendCode(); true } else false }
        verify.setOnClickListener { verifyCode() }
        resend.setOnClickListener { sendCode() }
        findViewById<Button>(R.id.loginChange).setOnClickListener { showStart() }
        code.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { if (s?.length == 6) verifyCode() }
        })
        findViewById<TextView>(R.id.loginServer).setOnClickListener { askServer(null) }
        findViewById<Button>(R.id.loginOffline).setOnClickListener {
            Account.setMode(this, Account.OFFLINE)
            openApp()
        }
        setupWhere()
        showServer()
        checkServer()
    }

    /** Free server or your own: shown only when this build has a free server. */
    private fun setupWhere() {
        if (Account.builtIn(this).isBlank()) return
        findViewById<View>(R.id.whereBox).visibility = View.VISIBLE
        val note = findViewById<TextView>(R.id.loginWhereNote)
        fun showNote() = note.setText(if (Account.usesOwn(this)) R.string.login_where_own_note else R.string.login_where_free_note)
        showNote()
        Segs.fill(
            findViewById(R.id.loginWhere),
            listOf(getString(R.string.login_where_free), getString(R.string.login_where_own)),
            if (Account.usesOwn(this)) 1 else 0,
        ) { i ->
            val own = i == 1
            Account.setUsesOwn(this, own)
            showNote()
            showServer()
            message("")
            if (own && Account.ownServer(this).isBlank()) askServer(null) else checkServer()
        }
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------- server ----------

    private fun showServer() {
        val s = Account.server(this)
        val label = findViewById<TextView>(R.id.loginServer)
        // On the free server there is nothing to set: hide the address line.
        label.visibility = if (Account.usesOwn(this)) View.VISIBLE else View.GONE
        label.text = if (s.isBlank()) getString(R.string.login_server_none) else getString(R.string.login_server, s)
    }

    /** Asks the server what it supports (phone login is optional). */
    private fun checkServer() {
        val server = Account.server(this)
        if (server.isBlank()) return
        background({ Api.health(server) }) { h ->
            if (h == null) return@background
            setPhoneEnabled(h.optJSONObject("login")?.optBoolean("phone") == true)
        }
    }

    private fun setPhoneEnabled(enabled: Boolean) {
        val group = findViewById<RadioGroup>(R.id.loginMethod)
        group.visibility = if (enabled) View.VISIBLE else View.GONE
        if (!enabled) { if (phone) setMethod(false); return }
        Segs.fill(group, listOf(getString(R.string.login_email), getString(R.string.login_phone)), if (phone) 1 else 0) { i -> setMethod(i == 1) }
    }

    private fun setMethod(usePhone: Boolean) {
        phone = usePhone
        findViewById<TextView>(R.id.loginWhoLabel).setText(if (phone) R.string.login_phone else R.string.login_email)
        who.inputType = if (phone) InputType.TYPE_CLASS_PHONE else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        who.setHint(if (phone) R.string.login_phone_hint else R.string.login_email_hint)
        if (Build.VERSION.SDK_INT >= 26) who.setAutofillHints(if (phone) View.AUTOFILL_HINT_PHONE else View.AUTOFILL_HINT_EMAIL_ADDRESS)
        who.setText("")
        who.requestFocus()
        message("")
    }

    private fun askServer(then: (() -> Unit)?) {
        val pad = (20 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            setText(Account.ownServer(this@LoginActivity))
            hint = "https://money.example.com"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle(R.string.login_server_title)
            .setMessage(R.string.login_server_help)
            .setView(box)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val url = Account.normalize(input.text.toString())
                if (url.isBlank()) return@setPositiveButton
                message(getString(R.string.login_checking))
                background({ Api.health(url) }) { h ->
                    if (h == null) return@background
                    Account.setServer(this, url)
                    if (Account.builtIn(this).isNotBlank()) Account.setUsesOwn(this, true)
                    showServer()
                    setPhoneEnabled(h.optJSONObject("login")?.optBoolean("phone") == true)
                    message(getString(R.string.login_server_ok, h.optString("name")))
                    then?.invoke()
                }
            }
            .show()
    }

    // ---------- code ----------

    private fun body(): JSONObject = JSONObject().put(if (phone) "phone" else "email", sentTo)

    private fun sendCode() {
        val server = Account.server(this)
        if (server.isBlank()) { askServer { sendCode() }; return }
        val value = who.text.toString().trim()
        if (value.isEmpty()) { Motion.shake(who); who.requestFocus(); return }
        sentTo = value
        message(getString(R.string.login_sending))
        send.isEnabled = false
        resend.isEnabled = false
        background({ Api.call(server, "POST", "/api/auth/start", body()) }, onError = { e ->
            send.isEnabled = true
            if (e is ApiError && e.code == "wait") { showCode(sentTo); countdown(e.body.optInt("wait", 60)); true } else false
        }) { r ->
            send.isEnabled = true
            if (r == null) return@background
            showCode(r.optString("to", sentTo))
            message(getString(R.string.login_code_minutes, r.optInt("minutes", 10)))
            countdown(60)
        }
    }

    private fun showCode(to: String) {
        findViewById<View>(R.id.startBox).visibility = View.GONE
        findViewById<View>(R.id.loginMethod).visibility = View.GONE
        findViewById<View>(R.id.codeBox).visibility = View.VISIBLE
        findViewById<TextView>(R.id.loginCodeLabel).text = getString(R.string.login_code_sent, to)
        code.setText("")
        code.requestFocus()
        // The folder closes and opens again: "your code is in the mail".
        folder.setOpen(false)
        ui.postDelayed({ if (!isDestroyed) folder.setOpen(true) }, 380)
    }

    private fun showStart() {
        findViewById<View>(R.id.codeBox).visibility = View.GONE
        findViewById<View>(R.id.startBox).visibility = View.VISIBLE
        checkServer()
        message("")
        who.requestFocus()
    }

    private fun countdown(seconds: Int) {
        waitLeft = seconds
        ui.removeCallbacks(tick)
        tick.run()
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (waitLeft > 0) {
                resend.isEnabled = false
                resend.text = getString(R.string.login_resend_in, waitLeft)
                waitLeft--
                ui.postDelayed(this, 1000)
            } else {
                resend.isEnabled = true
                resend.setText(R.string.login_resend)
            }
        }
    }

    private fun verifyCode() {
        val c = code.text.toString().trim()
        if (c.length != 6 || !verify.isEnabled) { if (c.length != 6) Motion.shake(code); return }
        verify.isEnabled = false
        message(getString(R.string.login_checking))
        val server = Account.server(this)
        val req = body().put("code", c).put("device", "${Build.MANUFACTURER} ${Build.MODEL}".take(80))
        background({ Api.call(server, "POST", "/api/auth/verify", req) }, onError = { e ->
            verify.isEnabled = true
            Motion.shake(code)
            code.selectAll()
            if (e is ApiError && e.code == "wrong_code" && e.body.has("left")) {
                message(getString(R.string.err_wrong_code_left, e.body.optInt("left")), error = true); true
            } else false
        }) { r ->
            verify.isEnabled = true
            if (r == null) return@background
            val user = r.getJSONObject("user")
            Account.signIn(this, r.getString("token"), user.optString("email").takeIf { it.isNotBlank() && it != "null" } ?: user.optString("phone"))
            toast(getString(R.string.login_signed_in))
            openApp()
        }
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    // ---------- helpers ----------

    private fun message(text: String, error: Boolean = false) {
        msg.text = text
        msg.setTextColor(getColor(if (error) R.color.money_out else R.color.text_soft))
    }

    /**
     * Runs [work] off the main thread. [onError] may handle a failure itself (return true);
     * otherwise a plain-language message is shown and [done] gets null.
     */
    private fun <T> background(work: () -> T, onError: ((Exception) -> Boolean)? = null, done: (T?) -> Unit) {
        Thread {
            val result = try { Result.success(work()) } catch (e: Exception) { Result.failure(e) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                val e = result.exceptionOrNull() as Exception?
                if (e != null && onError?.invoke(e) != true) message(errorText(this, e), error = true)
                done(result.getOrNull())
            }
        }.start()
    }

    companion object {
        fun errorText(a: BaseActivity, e: Exception): String = when ((e as? ApiError)?.code) {
            null -> a.getString(R.string.err_network)
            "bad_email" -> a.getString(R.string.err_bad_email)
            "bad_phone" -> a.getString(R.string.err_bad_phone)
            "phone_disabled" -> a.getString(R.string.err_phone_disabled)
            "too_many" -> a.getString(R.string.err_too_many)
            "signup_closed" -> a.getString(R.string.err_signup_closed)
            "send_failed" -> a.getString(R.string.err_send_failed)
            "code_expired" -> a.getString(R.string.err_code_expired)
            "wrong_code" -> a.getString(R.string.err_wrong_code)
            "not_server" -> a.getString(R.string.err_not_server)
            else -> a.getString(R.string.err_server, e.message ?: "")
        }
    }
}
