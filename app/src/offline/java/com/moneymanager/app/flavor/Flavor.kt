package com.moneymanager.app.flavor

import android.app.Activity
import android.content.Intent
import android.widget.LinearLayout
import com.moneymanager.app.ui.BaseActivity
import com.moneymanager.app.ui.MainActivity

/** Offline version: no account and no network. Every hook does nothing. */
object Flavor {
    const val ONLINE = false

    /** Where the opening animation leads. */
    fun afterIntro(a: Activity): Intent = Intent(a, MainActivity::class.java)

    /** False if this screen needs a signed-in account first (it then opens the sign-in screen). */
    fun gate(a: Activity): Boolean = true

    fun onMainResume(a: BaseActivity, onDataChanged: () -> Unit) = Unit

    fun settings(a: BaseActivity, host: LinearLayout) = Unit
}
