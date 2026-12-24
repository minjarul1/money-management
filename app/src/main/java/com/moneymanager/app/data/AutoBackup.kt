package com.moneymanager.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.moneymanager.app.util.AutoBackupRule

/**
 * Auto-backup to one file the person chose with the system picker (for example in Google Drive; the Drive
 * app uploads it, this app makes no network call). Same JSON as the backup file, but **without sadaqah**.
 * Restore is the normal Import.
 */
object AutoBackup {
    private const val RW = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun uri(ctx: Context): Uri? = Prefs.autoBackupUri(ctx).takeIf { it.isNotEmpty() }?.let(Uri::parse)

    /** The person chose [uri]: keep access to it and write it now. Background thread. */
    fun choose(ctx: Context, uri: Uri): Boolean {
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, RW) }
        Prefs.setAutoBackupUri(ctx, uri.toString())
        Prefs.setAutoBackupError(ctx, "")
        return write(ctx)
    }

    fun turnOff(ctx: Context) {
        uri(ctx)?.let { u -> runCatching { ctx.contentResolver.releasePersistableUriPermission(u, RW) } }
        Prefs.setAutoBackupUri(ctx, "")
        Prefs.setAutoBackupError(ctx, "")
    }

    /** Writes the file if [AutoBackupRule] says so. [daily] from the daily alarm. Background thread. */
    fun runIfDue(ctx: Context, daily: Boolean) {
        if (uri(ctx) == null || Prefs.autoBackupError(ctx).isNotEmpty()) return
        val changed = fingerprint(ctx) != Prefs.autoBackupPrint(ctx)
        val now = System.currentTimeMillis()
        if (AutoBackupRule.due(Prefs.lastAutoBackup(ctx), if (changed) now else 0L, now, daily)) write(ctx)
    }

    /** Writes the file now. On failure (file removed, Drive signed out) it stops until chosen again. */
    fun write(ctx: Context): Boolean {
        val u = uri(ctx) ?: return false
        return try {
            val json = Backup.exportJson(ctx, includePrivate = false)
            ctx.contentResolver.openOutputStream(u, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) } ?: error("no stream")
            Prefs.setLastAutoBackup(ctx, System.currentTimeMillis())
            Prefs.setAutoBackupPrint(ctx, fingerprint(ctx))
            Prefs.setAutoBackupError(ctx, "")
            true
        } catch (e: Exception) {
            Prefs.setAutoBackupError(ctx, e.javaClass.simpleName)
            false
        }
    }

    /** A cheap summary of the data: it changes whenever rows are added, removed or paid. */
    private fun fingerprint(ctx: Context): String {
        val db = Db.get(ctx).readableDatabase
        val parts = listOf(
            "SELECT count(*), max(id), total(amount) FROM txns WHERE category IS NOT 'sadaqah'",
            "SELECT count(*), max(id), total(paid) FROM loans",
            "SELECT count(*), max(id), total(opening) FROM accounts",
            "SELECT count(*), max(id), 0 FROM repayments",
            "SELECT count(*), 0, 0 FROM trusted_senders",
        ).map { sql -> db.rawQuery(sql, null).use { c -> if (c.moveToFirst()) "${c.getLong(0)}:${c.getLong(1)}:${c.getDouble(2)}" else "" } }
        return parts.joinToString("|")
    }
}
