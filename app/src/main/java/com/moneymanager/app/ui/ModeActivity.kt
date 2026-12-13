package com.moneymanager.app.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import com.moneymanager.app.R
import com.moneymanager.app.online.Account
import com.moneymanager.app.online.Online

/** Asked once, after the opening animation: offline (phone only) or online (account + sync). */
class ModeActivity : BaseActivity() {

    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mode)
        edgeToEdge(findViewById(R.id.root), findViewById(R.id.header), findViewById(R.id.body))

        val folder = findViewById<FolderView>(R.id.modeFolder)
        folder.color = getColor(R.color.folder_flap)
        folder.papers = listOf(
            FolderView.Paper("+৳", null, getColor(R.color.money_in)),
            FolderView.Paper("−৳", null, getColor(R.color.money_out)),
            FolderView.Paper(null),
        )
        ui.postDelayed({ if (!isDestroyed) folder.setOpen(true) }, 300)

        listOf(R.id.modeOffline, R.id.modeOnline).forEachIndexed { i, id ->
            Motion.rise(findViewById(id), 150L + i * 90)
        }
        findViewById<View>(R.id.modeOffline).setOnClickListener { choose(Account.OFFLINE) }
        findViewById<View>(R.id.modeOnline).setOnClickListener { choose(Account.ONLINE) }
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun choose(mode: String) {
        Account.setMode(this, mode)
        startActivity(Online.next(this))
        finish()
    }
}
