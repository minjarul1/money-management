package com.moneymanager.app.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager

/** [slot] is 1 or 2; [carrier] e.g. "Grameenphone" (may be empty). */
data class Sim(val subId: Int, val slot: Int, val carrier: String) {
    val label: String get() = "SIM $slot" + if (carrier.isNotBlank()) " ($carrier)" else ""
}

/** Active SIM cards (needs READ_PHONE_STATE; empty list without it). */
object Sims {
    fun canList(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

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
}
