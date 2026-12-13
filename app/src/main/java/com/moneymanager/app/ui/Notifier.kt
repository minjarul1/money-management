package com.moneymanager.app.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import com.moneymanager.app.R
import com.moneymanager.app.data.Loan
import com.moneymanager.app.reminder.LoanActionReceiver
import com.moneymanager.app.util.Lang

object Notifier {
    private const val CH_TXN = "txn"
    private const val CH_REMINDER = "reminders"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val res = Lang.wrap(ctx)
        nm.createNotificationChannel(NotificationChannel(CH_TXN, res.getString(R.string.ch_money), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_REMINDER, res.getString(R.string.ch_reminders), NotificationManager.IMPORTANCE_LOW))
    }

    private fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    /** "Received Tk X from <borrower> — mark as repayment?" */
    fun repaymentSuggestion(ctx: Context, loan: Loan, amount: Double, txnId: Long) {
        if (!canNotify(ctx)) return
        createChannels(ctx)
        val notifId = 10_000 + (txnId % 1_000_000).toInt()
        val action = Intent(ctx, LoanActionReceiver::class.java)
            .setAction(LoanActionReceiver.ACTION_REPAY)
            .putExtra(LoanActionReceiver.EXTRA_LOAN, loan.id)
            .putExtra(LoanActionReceiver.EXTRA_AMOUNT, amount)
            .putExtra(LoanActionReceiver.EXTRA_TXN, txnId)
            .putExtra(LoanActionReceiver.EXTRA_NOTIF, notifId)
        val repay = PendingIntent.getBroadcast(
            ctx, notifId, action, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val res = Lang.wrap(ctx)
        val n = Notification.Builder(ctx, CH_TXN)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ctx.getColor(R.color.brand))
            .setContentTitle(res.getString(R.string.notif_repay_title, Ui.money(amount), loan.name))
            .setContentText(res.getString(R.string.notif_repay_text, Ui.money(loan.remaining)))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null as Icon?, res.getString(R.string.notif_repay_action), repay).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(notifId, n)
    }

    /** "Islami Bank SMS from +8801… isn't read yet" with a Track button. Once per sender. */
    fun askTrack(ctx: Context, sender: String, bankName: String) {
        val key = com.moneymanager.app.sms.Banks.key(sender)
        if (!canNotify(ctx) || com.moneymanager.app.data.Prefs.trackAsked(ctx, key)) return
        com.moneymanager.app.data.Prefs.setTrackAsked(ctx, key)
        createChannels(ctx)
        val id = TRACK_ID_BASE + (key.hashCode() and 0xFFFF)
        val track = PendingIntent.getBroadcast(
            ctx, id,
            Intent(ctx, com.moneymanager.app.sms.SenderActionReceiver::class.java)
                .setAction(com.moneymanager.app.sms.SenderActionReceiver.ACTION_TRACK)
                .putExtra(com.moneymanager.app.sms.SenderActionReceiver.EXTRA_SENDER, sender)
                .putExtra(com.moneymanager.app.sms.SenderActionReceiver.EXTRA_NAME, bankName)
                .putExtra(com.moneymanager.app.sms.SenderActionReceiver.EXTRA_NOTIF, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, SendersActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val res = Lang.wrap(ctx)
        val n = Notification.Builder(ctx, CH_TXN)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ctx.getColor(R.color.brand))
            .setContentTitle(res.getString(R.string.notif_track_title, bankName))
            .setContentText(res.getString(R.string.notif_track_text, sender))
            .setStyle(Notification.BigTextStyle().bigText(res.getString(R.string.notif_track_text, sender)))
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null as Icon?, res.getString(R.string.snd_track), track).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(id, n)
    }

    /**
     * Asks for background permission when the phone may block new SMS: right away if SMS were missed
     * ([missed] > 0, at most daily), otherwise every 3 days until the person confirms it is done.
     */
    fun maybeAskBackground(ctx: Context, missed: Int) {
        val prefs = com.moneymanager.app.data.Prefs
        val restricted = com.moneymanager.app.util.Background.batteryRestricted(ctx)
        val done = prefs.backgroundDone(ctx)
        if (done && !restricted && missed == 0) return
        val since = System.currentTimeMillis() - prefs.lastBackgroundAsk(ctx)
        val wait = when { missed > 0 && done -> 7 * DAY; missed > 0 -> DAY; else -> 3 * DAY }
        if (since < wait || !canNotify(ctx)) return
        prefs.setLastBackgroundAsk(ctx, System.currentTimeMillis())
        createChannels(ctx)
        val res = Lang.wrap(ctx)
        val text = if (missed > 0) res.resources.getQuantityString(R.plurals.notif_bg_missed, missed, missed)
            else res.getString(R.string.notif_bg_text)
        val open = PendingIntent.getActivity(
            ctx, BACKGROUND_ID,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_BACKGROUND, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(ctx, CH_TXN)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ctx.getColor(R.color.brand))
            .setContentTitle(res.getString(R.string.notif_bg_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null as Icon?, res.getString(R.string.bg_allow), open).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(BACKGROUND_ID, n)
    }

    fun cancel(ctx: Context, id: Int) = ctx.getSystemService(NotificationManager::class.java)?.cancel(id)

    const val BACKGROUND_ID = 900
    private const val TRACK_ID_BASE = 20_000
    private const val DAY = 86_400_000L

    fun info(ctx: Context, id: Int, title: String, text: String) {
        if (!canNotify(ctx)) return
        createChannels(ctx)
        val n = Notification.Builder(ctx, CH_REMINDER)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ctx.getColor(R.color.brand))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(id, n)
    }
}
