package com.moneymanager.app.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Whether the phone lets the app wake up for new SMS while it is closed, and the settings pages that
 * change it. Battery optimisation can be checked; "auto-start" (Infinix, Tecno, Xiaomi, Oppo, Vivo…)
 * cannot, so the person confirms it themselves (Prefs.backgroundDone).
 */
object Background {

    fun batteryRestricted(ctx: Context): Boolean {
        val pm = ctx.getSystemService(PowerManager::class.java) ?: return false
        return !pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    /** Asks Android to stop optimising battery for this app (one system dialog). */
    fun openBattery(ctx: Context): Boolean {
        val pkg = Uri.parse("package:" + ctx.packageName)
        return start(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)) ||
            start(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) ||
            openAppInfo(ctx)
    }

    /** Phone makers' own "auto-start" screens; falls back to the app's info page. */
    private val AUTO_START = listOf(
        // Infinix, Tecno, itel (Transsion "Phone Master")
        "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity",
        "com.transsion.phonemaster" to "com.cyin.himgr.widget.activity.MainSettingGpActivity",
        // Xiaomi, Redmi, POCO
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        // Oppo, Realme, OnePlus
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
        "com.oplus.safecenter" to "com.oplus.safecenter.startupapp.StartupAppListActivity",
        // Vivo, iQOO
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
        // Huawei, Honor
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        // Asus
        "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
    )

    fun openAutoStart(ctx: Context): Boolean {
        for ((pkg, cls) in AUTO_START) {
            if (start(ctx, Intent().setComponent(ComponentName(pkg, cls)))) return true
        }
        return openAppInfo(ctx)
    }

    fun openAppInfo(ctx: Context): Boolean =
        start(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))

    private fun start(ctx: Context, i: Intent): Boolean = try {
        if (ctx !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    } catch (e: Exception) { // not on this phone, or not allowed
        false
    }
}
