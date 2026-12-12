package com.moneymanager.app.data

import android.content.Context
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.tk

object Prefs {
    const val DEFAULT_TEMPLATE =
        "Assalamu Alaikum {name}, a friendly reminder: Tk {due_amount} is due on {due_date}. " +
            "You can send it by bKash to {my_bkash}. Thank you. - {my_name}"

    private fun sp(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun myName(ctx: Context): String = sp(ctx).getString("my_name", "") ?: ""
    fun myBkash(ctx: Context): String = sp(ctx).getString("my_bkash", "") ?: ""
    fun template(ctx: Context): String = sp(ctx).getString("template", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_TEMPLATE

    fun save(ctx: Context, name: String, bkash: String, template: String) {
        sp(ctx).edit()
            .putString("my_name", name.trim())
            .putString("my_bkash", bkash.trim())
            .putString("template", template.trim())
            .apply()
    }

    fun imported(ctx: Context): Boolean = sp(ctx).getBoolean("inbox_imported", false)
    fun setImported(ctx: Context) = sp(ctx).edit().putBoolean("inbox_imported", true).apply()

    fun reminderText(ctx: Context, loan: Loan): String = fillTemplate(
        template(ctx),
        name = loan.name,
        dueAmount = loan.remaining.tk(),
        total = loan.amount.tk(),
        dueDate = dayString(loan.dueDay),
        myBkash = myBkash(ctx).ifBlank { "me" },
        myName = myName(ctx),
    )

    fun fillTemplate(
        template: String, name: String, dueAmount: String, total: String,
        dueDate: String, myBkash: String, myName: String,
    ): String = template
        .replace("{name}", name)
        .replace("{due_amount}", dueAmount)
        .replace("{total}", total)
        .replace("{due_date}", dueDate)
        .replace("{my_bkash}", myBkash)
        .replace("{my_name}", myName)
        .trim()
        .removeSuffix("-")
        .trim()
}
