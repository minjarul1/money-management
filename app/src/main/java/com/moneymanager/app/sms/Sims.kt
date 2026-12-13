package com.moneymanager.app.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

/** [slot] is 1 or 2; [carrier] e.g. "Teletalk" (may be empty). */
data class Sim(val subId: Int, val slot: Int, val carrier: String) {
    val label: String get() = "SIM $slot" + if (carrier.isNotBlank()) " ($carrier)" else ""
}

/**
 * SIM cards. The number of SIM slots needs no permission; which card sits in which slot
 * (and sending from a chosen slot) needs READ_PHONE_STATE.
 */
object Sims {
    fun canList(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    /** How many SIM slots the phone has (1 or 2, sometimes more). No permission needed. */
    fun slotCount(ctx: Context): Int {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return 1
        @Suppress("DEPRECATION")
        val n = if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else tm.phoneCount
        return n.coerceAtLeast(1)
    }

    fun list(ctx: Context): List<Sim> {
        if (!canList(ctx)) return emptyList()
        return try {
            val sm = ctx.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
            sm.activeSubscriptionInfoList.orEmpty().map { info ->
                val carrier = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: info.carrierName?.toString().orEmpty()
                Sim(info.subscriptionId, info.simSlotIndex + 1, carrier)
            }.sortedBy { it.slot }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /** The card in [slot] (1-based), or null if empty / unknown (no permission). */
    fun inSlot(ctx: Context, slot: Int): Sim? = if (slot < 1) null else list(ctx).firstOrNull { it.slot == slot }

    /** "SIM 1 (Teletalk)" for a chosen slot, or null for the phone's default SIM. */
    fun describe(ctx: Context, slot: Int): String? =
        if (slot < 1) null else inSlot(ctx, slot)?.label ?: "SIM $slot"
}
