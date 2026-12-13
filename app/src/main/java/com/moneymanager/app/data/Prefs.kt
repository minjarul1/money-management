package com.moneymanager.app.data

import android.content.Context
import com.moneymanager.app.R
import com.moneymanager.app.util.Lang
import com.moneymanager.app.util.dayString
import com.moneymanager.app.util.tk

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun myName(ctx: Context): String = sp(ctx).getString("my_name", "") ?: ""
    fun myBkash(ctx: Context): String = sp(ctx).getString("my_bkash", "") ?: ""

    /** The saved reminder message, or the default in the app's language. */
    fun template(ctx: Context): String =
        sp(ctx).getString("template", null)?.takeIf { it.isNotBlank() } ?: defaultTemplate(ctx)

    fun defaultTemplate(ctx: Context): String = Lang.wrap(ctx).getString(R.string.default_template)

    fun save(ctx: Context, name: String, bkash: String, template: String) {
        sp(ctx).edit()
            .putString("my_name", name.trim())
            .putString("my_bkash", bkash.trim())
            .putString("template", template.trim().takeIf { it != defaultTemplate(ctx) } ?: "")
            .apply()
    }

    /** "" = follow the phone, "en", "bn". */
    fun lang(ctx: Context): String = sp(ctx).getString("lang", "") ?: ""
    fun setLang(ctx: Context, lang: String) = sp(ctx).edit().putString("lang", lang).apply()

    /**
     * SIM slot used to send SMS and reminders: 1 = SIM 1, 2 = SIM 2, 0 = the phone's default SMS SIM.
     * Stored by slot (not subscription id) so it survives swapping a card.
     */
    fun simSlot(ctx: Context): Int = sp(ctx).getInt("sim_slot", 0)
    fun setSimSlot(ctx: Context, slot: Int) = sp(ctx).edit().putInt("sim_slot", slot).apply()

    /** "" = follow the phone, "light", "dark". */
    fun theme(ctx: Context): String = sp(ctx).getString("theme", "") ?: ""
    fun setTheme(ctx: Context, theme: String) = sp(ctx).edit().putString("theme", theme).apply()

    /** Daily reminder time as minutes after midnight (default 10:00, kept inside daytime hours). */
    fun reminderMinutes(ctx: Context): Int =
        com.moneymanager.app.util.ReminderTime.clamp(sp(ctx).getInt("reminder_minutes", com.moneymanager.app.util.ReminderTime.DEFAULT))
    fun setReminderMinutes(ctx: Context, minutes: Int) =
        sp(ctx).edit().putInt("reminder_minutes", com.moneymanager.app.util.ReminderTime.clamp(minutes)).apply()

    fun imported(ctx: Context): Boolean = sp(ctx).getBoolean("inbox_imported", false)
    fun setImported(ctx: Context) = sp(ctx).edit().putBoolean("inbox_imported", true).apply()

    fun reminderText(ctx: Context, loan: Loan): String = fillTemplate(
        template(ctx),
        name = loan.name,
        dueAmount = loan.remaining.tk(),
        total = loan.amount.tk(),
        dueDate = dayString(loan.dueDay),
        myBkash = myBkash(ctx).ifBlank { Lang.wrap(ctx).getString(R.string.me) },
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
