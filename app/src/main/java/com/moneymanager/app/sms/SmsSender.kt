package com.moneymanager.app.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager

/** Sends SMS from the phone's default SIM. */
object SmsSender {
    fun send(ctx: Context, phone: String, text: String): Boolean {
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return false
        if (phone.isBlank() || text.isBlank()) return false
        return try {
            val sm: SmsManager = if (Build.VERSION.SDK_INT >= 31) {
                ctx.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = sm.divideMessage(text)
            if (parts.size > 1) {
                sm.sendMultipartTextMessage(phone, null, parts, null, null)
            } else {
                sm.sendTextMessage(phone, null, text, null, null)
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
