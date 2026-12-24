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

    /** Message for borrowers who are late (firmer, still polite). */
    fun lateTemplate(ctx: Context): String =
        sp(ctx).getString("late_template", null)?.takeIf { it.isNotBlank() } ?: defaultLateTemplate(ctx)

    fun defaultLateTemplate(ctx: Context): String = Lang.wrap(ctx).getString(R.string.default_late_template)

    fun saveLateTemplate(ctx: Context, text: String) =
        sp(ctx).edit().putString("late_template", text.trim().takeIf { it != defaultLateTemplate(ctx) } ?: "").apply()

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

    /** The privacy-policy version the person agreed to (0 = not yet; see SetupActivity.POLICY_VERSION). */
    /** Money I keep for myself before "you can pay back" is shown (taka). */
    fun debtCushion(ctx: Context): Double = sp(ctx).getFloat("debt_cushion", 0f).toDouble()
    fun setDebtCushion(ctx: Context, v: Double) = sp(ctx).edit().putFloat("debt_cushion", v.toFloat()).apply()

    /** The day the last Friday sadaqah-intention reminder was shown (epoch day), or null. */
    fun sadaqahRemindedDay(ctx: Context): Long? = sp(ctx).getLong("sadaqah_reminded_day", -1L).takeIf { it >= 0 }
    fun setSadaqahRemindedDay(ctx: Context, day: Long) = sp(ctx).edit().putLong("sadaqah_reminded_day", day).apply()

    /** Update check (contacts GitHub only); on unless the person turns it off. */
    fun updateCheck(ctx: Context): Boolean = sp(ctx).getBoolean("update_check", true)
    fun setUpdateCheck(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("update_check", on).apply()
    fun lastUpdateCheck(ctx: Context): Long = sp(ctx).getLong("update_check_ts", 0L)
    fun setLastUpdateCheck(ctx: Context, ts: Long) = sp(ctx).edit().putLong("update_check_ts", ts).apply()
    /** Newest release tag seen that is newer than this app ("" = none). */
    fun availableUpdate(ctx: Context): String = sp(ctx).getString("update_available", "") ?: ""
    fun setAvailableUpdate(ctx: Context, tag: String) = sp(ctx).edit().putString("update_available", tag).apply()
    fun notifiedVersion(ctx: Context): String = sp(ctx).getString("update_notified", "") ?: ""
    fun setNotifiedVersion(ctx: Context, tag: String) = sp(ctx).edit().putString("update_notified", tag).apply()

    /** Auto-backup file chosen by the person (content URI), "" = off. */
    fun autoBackupUri(ctx: Context): String = sp(ctx).getString("auto_backup_uri", "") ?: ""
    fun setAutoBackupUri(ctx: Context, uri: String) = sp(ctx).edit().putString("auto_backup_uri", uri).apply()
    fun lastAutoBackup(ctx: Context): Long = sp(ctx).getLong("auto_backup_ts", 0L)
    fun setLastAutoBackup(ctx: Context, ts: Long) = sp(ctx).edit().putLong("auto_backup_ts", ts).apply()
    /** Why the last auto-backup failed ("" = it did not); auto-backup waits until the file is chosen again. */
    fun autoBackupError(ctx: Context): String = sp(ctx).getString("auto_backup_error", "") ?: ""
    fun setAutoBackupError(ctx: Context, e: String) = sp(ctx).edit().putString("auto_backup_error", e).apply()
    fun autoBackupPrint(ctx: Context): String = sp(ctx).getString("auto_backup_print", "") ?: ""
    fun setAutoBackupPrint(ctx: Context, p: String) = sp(ctx).edit().putString("auto_backup_print", p).apply()

    fun policyVersion(ctx: Context): Int = sp(ctx).getInt("policy_version", 0)
    fun setPolicyVersion(ctx: Context, v: Int) = sp(ctx).edit().putInt("policy_version", v).apply()

    fun imported(ctx: Context): Boolean = sp(ctx).getBoolean("inbox_imported", false)
    fun setImported(ctx: Context) = sp(ctx).edit().putBoolean("inbox_imported", true).apply()

    /** When the inbox was last checked for SMS the app missed (see InboxImporter.catchUp). */
    fun lastCatchUp(ctx: Context): Long = sp(ctx).getLong("last_catch_up", 0L)
    fun setLastCatchUp(ctx: Context, ts: Long) = sp(ctx).edit().putLong("last_catch_up", ts).apply()
    /** The person confirmed background / auto-start is allowed (it cannot be checked on most phones). */
    fun backgroundDone(ctx: Context): Boolean = sp(ctx).getBoolean("background_done", false)
    fun setBackgroundDone(ctx: Context, done: Boolean) = sp(ctx).edit().putBoolean("background_done", done).apply()
    fun lastBackgroundAsk(ctx: Context): Long = sp(ctx).getLong("background_ask_ts", 0L)
    fun setLastBackgroundAsk(ctx: Context, ts: Long) = sp(ctx).edit().putLong("background_ask_ts", ts).apply()

    /** Senders already offered for tracking in a notification (asked once each). */
    fun trackAsked(ctx: Context, key: String): Boolean = key in (sp(ctx).getStringSet("track_asked", emptySet()) ?: emptySet())
    fun setTrackAsked(ctx: Context, key: String) {
        val set = HashSet(sp(ctx).getStringSet("track_asked", emptySet()) ?: emptySet()); set.add(key)
        sp(ctx).edit().putStringSet("track_asked", set).apply()
    }

    fun catchUpVersion(ctx: Context): Int = sp(ctx).getInt("catch_up_version", 0)
    fun setCatchUpVersion(ctx: Context, v: Int) = sp(ctx).edit().putInt("catch_up_version", v).apply()

    /**
     * The reminder text for [loan] right now: the person's own message if set, otherwise the
     * normal message before/on the due day and the late message after it.
     */
    fun reminderText(ctx: Context, loan: Loan): String {
        val late = (com.moneymanager.app.util.today() - loan.dueDay).coerceAtLeast(0)
        val template = loan.message.ifBlank { if (late > 0) lateTemplate(ctx) else template(ctx) }
        return fillTemplate(
            template,
            name = loan.name,
            dueAmount = loan.remaining.tk(),
            total = loan.amount.tk(),
            dueDate = dueText(loan.dueDay, loan.dueMinutes),
            myBkash = myBkash(ctx).ifBlank { Lang.wrap(ctx).getString(R.string.me) },
            myName = myName(ctx),
            daysLate = late.toString(),
        )
    }

    /** "15 Dec 2026" or "15 Dec 2026, 5:00 PM". */
    fun dueText(dueDay: Long, dueMinutes: Int?): String =
        dayString(dueDay) + (dueMinutes?.let { ", " + com.moneymanager.app.util.ReminderTime.label(it) } ?: "")

    fun fillTemplate(
        template: String, name: String, dueAmount: String, total: String,
        dueDate: String, myBkash: String, myName: String, daysLate: String = "0",
    ): String = template
        .replace("{days_late}", daysLate)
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
