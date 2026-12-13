package com.moneymanager.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.Button
import android.widget.TextView
import com.moneymanager.app.R
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.util.Background

/**
 * "Keep reading SMS when the app is closed": two steps, each opening the right settings page.
 * Battery is checked live (the dialog updates when the person comes back); auto-start cannot be
 * checked, so "Done" records that they did it.
 */
object BackgroundSetup {

    fun show(a: Activity) {
        val v = a.layoutInflater.inflate(R.layout.dialog_background, null)
        val battery = v.findViewById<Button>(R.id.bgBattery)
        val batteryState = v.findViewById<TextView>(R.id.bgBatteryState)
        fun update() {
            val ok = !Background.batteryRestricted(a)
            batteryState.setText(if (ok) R.string.bg_battery_ok else R.string.bg_battery_off)
            batteryState.setTextColor(a.getColor(if (ok) R.color.money_in else R.color.due_text))
            battery.visibility = if (ok) View.GONE else View.VISIBLE
        }
        update()
        battery.setOnClickListener { Background.openBattery(a) }
        v.findViewById<Button>(R.id.bgAutoStart).setOnClickListener { Background.openAutoStart(a) }
        v.findViewById<Button>(R.id.bgAppInfo).setOnClickListener { Background.openAppInfo(a) }

        val d = AlertDialog.Builder(a)
            .setTitle(R.string.bg_title)
            .setView(v)
            .setPositiveButton(R.string.bg_done) { _, _ ->
                Prefs.setBackgroundDone(a, true)
                Notifier.cancel(a, Notifier.BACKGROUND_ID)
            }
            .setNegativeButton(R.string.bg_later, null)
            .show()
        // Coming back from a settings page: show the new battery state.
        d.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener { focused -> if (focused) update() }
    }
}
