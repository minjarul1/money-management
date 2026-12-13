package com.moneymanager.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moneymanager.app.R
import com.moneymanager.app.data.Db
import com.moneymanager.app.ui.Notifier
import com.moneymanager.app.util.Lang

/** "Track" on the new-bank-number notification: trust the sender, then read its past SMS. */
class SenderActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != ACTION_TRACK) return
        val sender = intent.getStringExtra(EXTRA_SENDER) ?: return
        val name = intent.getStringExtra(EXTRA_NAME) ?: return
        val notif = intent.getIntExtra(EXTRA_NOTIF, 0)
        val app = ctx.applicationContext
        val pending = goAsync()
        Thread {
            try {
                Db.get(app).addTrusted(sender, name)
                Notifier.cancel(app, notif)
                val n = InboxImporter.import(app)
                val res = Lang.wrap(app)
                Notifier.info(app, notif, res.getString(R.string.notif_tracking, name),
                    res.resources.getQuantityString(R.plurals.snd_imported, n, n, name))
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_TRACK = "com.moneymanager.app.TRACK_SENDER"
        const val EXTRA_SENDER = "sender"
        const val EXTRA_NAME = "name"
        const val EXTRA_NOTIF = "notif"
    }
}
