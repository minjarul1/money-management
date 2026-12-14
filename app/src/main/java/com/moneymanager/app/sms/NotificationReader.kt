package com.moneymanager.app.sms

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.Executors

/**
 * Reads the notifications of payment apps (bKash, CellFin, ...) that do not always send an SMS, and saves
 * them like SMS. Works only after the person turns on notification access for the app (Settings ›
 * Bank SMS › Read payment app notifications). Every other app's notifications are skipped at once by
 * package name, before anything in them is read. Nothing is logged and nothing leaves the phone.
 */
class NotificationReader : NotificationListenerService() {

    override fun onListenerConnected() {
        // Catch up on payment notifications still in the shade (posted while the app was stopped).
        val now = try { activeNotifications } catch (e: RuntimeException) { null } ?: return
        now.forEach { take(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        take(sbn)
    }

    private fun take(sbn: StatusBarNotification) {
        val sender = AppNotices.senderFor(sbn.packageName) ?: return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val x = n.extras ?: return
        val body = AppNotices.body(
            x.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            x.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            x.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() } ?: emptyList(),
        ) ?: return
        val ts = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis()
        val app = applicationContext
        WORK.execute {
            try {
                SmsIngest.ingest(app, sender, body, ts, notify = true, fromApp = true)
            } catch (e: RuntimeException) {
                // A bad notification must not stop the reader; nothing about it is logged (privacy).
            }
        }
    }

    companion object {
        /** One thread, so two copies of the same notification are saved one after the other. */
        private val WORK = Executors.newSingleThreadExecutor()

        private fun component(ctx: Context) = ComponentName(ctx, NotificationReader::class.java)

        /** True when the person has given the app notification access. */
        fun isEnabled(ctx: Context): Boolean {
            val on = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val me = component(ctx)
            return on.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Opens the system page where notification access is turned on or off. */
        fun openSettings(ctx: Context) {
            val detail = if (Build.VERSION.SDK_INT >= 30) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(ctx).flattenToString())
            } else null
            for (i in listOfNotNull(detail, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) {
                try {
                    ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
                } catch (e: RuntimeException) { /* try the next page */ }
            }
        }
    }
}
