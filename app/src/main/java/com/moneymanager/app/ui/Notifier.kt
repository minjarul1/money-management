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
