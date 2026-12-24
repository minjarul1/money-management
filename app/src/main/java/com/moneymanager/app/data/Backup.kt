package com.moneymanager.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.moneymanager.app.util.PrivateExport
import org.json.JSONArray
import org.json.JSONObject

/**
 * Backup to / restore from a JSON file the person picks (Storage Access Framework).
 * Restore merges: nothing already on the phone is removed or overwritten.
 */
object Backup {
    private const val FORMAT = 1
    private val TABLES = listOf("accounts", "txns", "loans", "repayments", "reminder_log", "unknown_sms", "category_rules", "trusted_senders", "sadaqah")
    /** Private tables: only in the file the person saves, never synced or auto-backed-up. */
    private val PRIVATE = setOf("sadaqah")

    data class Result(val txns: Int, val loans: Int)

    /** Call from a background thread. */
    fun export(ctx: Context, uri: Uri) {
        val json = exportJson(ctx)
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            ?: error("Cannot write the file")
    }

    /**
     * Everything as one JSON document. Online sync and auto-backup pass [includePrivate] = false, so
     * sadaqah never leaves the phone except in the backup file the person saves. Background thread.
     */
    fun exportJson(ctx: Context, includePrivate: Boolean = true): String {
        val db = Db.get(ctx).readableDatabase
        val root = JSONObject().put("app", "money-manager").put("format", FORMAT).put("exported", System.currentTimeMillis())
        // Transactions made by sadaqah entries stay private too (see PrivateExport).
        val sadaqahTxns = if (includePrivate) emptySet() else db.rawQuery("SELECT txn_id FROM sadaqah WHERE txn_id IS NOT NULL", null)
            .use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
        for (table in TABLES) {
            if (!includePrivate && table in PRIVATE) continue
            val rows = dump(db, table)
            root.put(table, if (includePrivate) rows else publicRows(table, rows, sadaqahTxns))
        }
        return root.toString()
    }

    /** Call from a background thread. Throws on a file that is not a Money Manager backup. */
    fun import(ctx: Context, uri: Uri): Result {
        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("Cannot read the file")
        return importJson(ctx, text)
    }

    /**
     * Merges a backup (or the synced copy from the server, with [includePrivate] = false) into this phone.
     * Nothing is removed.
     */
    @Synchronized
    fun importJson(ctx: Context, text: String, includePrivate: Boolean = true): Result {
        val root = JSONObject(text)
        require(root.optString("app") == "money-manager") { "Not a Money Manager backup" }

        val db = Db.get(ctx).writableDatabase
        var newTxns = 0
        var newLoans = 0
        val cols = TABLES.associateWith { columnsOf(db, it) }
        db.beginTransaction()
        try {
            // Accounts: the same name and kind is the same account. Map old ids → ids on this phone.
            val accountIds = HashMap<Long, Long>()
            root.optJSONArray("accounts")?.forEachObject { o ->
                val existing = db.rawQuery(
                    "SELECT id FROM accounts WHERE name = ? AND kind = ?", arrayOf(o.optString("name"), o.optString("kind")),
                ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
                accountIds[o.getLong("id")] = if (existing >= 0) existing
                else db.insert("accounts", null, values(o, skip = setOf("id"), cols.getValue("accounts")))
            }

            // Transactions: de-duplicated by msg_key (sender|body). Map old ids → ids on this phone.
            val txnIds = HashMap<Long, Long>()
            root.optJSONArray("txns")?.forEachObject { o ->
                val v = values(o, skip = setOf("id", "loan_id", "account_id"), cols.getValue("txns"))
                if (!o.isNull("account_id")) accountIds[o.optLong("account_id")]?.let { v.put("account_id", it) }
                var id = db.insertWithOnConflict("txns", null, v, SQLiteDatabase.CONFLICT_IGNORE)
                if (id >= 0) newTxns++ else id = existingId(db, "txns", "msg_key", o.optString("msg_key"))
                if (id >= 0) txnIds[o.getLong("id")] = id
            }

            // Loans: a loan with the same name, amount and creation time is the same loan.
            val loanIds = HashMap<Long, Long>()
            root.optJSONArray("loans")?.forEachObject { o ->
                val existing = db.rawQuery(
                    "SELECT id FROM loans WHERE name = ? AND amount = ? AND created_ts = ?",
                    arrayOf(o.optString("name"), o.optDouble("amount").toString(), o.optLong("created_ts").toString()),
                ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
                if (existing < 0) {
                    loanIds[o.getLong("id")] = db.insert("loans", null, values(o, skip = setOf("id"), cols.getValue("loans")))
                    newLoans++
                }
            }

            // Repayments and reminder history only for loans that were just added.
            root.optJSONArray("repayments")?.forEachObject { o ->
                val loan = loanIds[o.optLong("loan_id")] ?: return@forEachObject
                val v = values(o, skip = setOf("id", "loan_id", "txn_id"), cols.getValue("repayments")).apply {
                    put("loan_id", loan)
                    if (!o.isNull("txn_id")) txnIds[o.optLong("txn_id")]?.let { put("txn_id", it) }
                }
                db.insertWithOnConflict("repayments", null, v, SQLiteDatabase.CONFLICT_IGNORE)
                if (v.containsKey("txn_id")) {
                    db.execSQL("UPDATE txns SET loan_id = ? WHERE id = ?", arrayOf<Any>(loan, v.getAsLong("txn_id")))
                }
            }
            root.optJSONArray("reminder_log")?.forEachObject { o ->
                val loan = loanIds[o.optLong("loan_id")] ?: return@forEachObject
                db.insert("reminder_log", null, values(o, skip = setOf("id", "loan_id"), cols.getValue("reminder_log")).apply { put("loan_id", loan) })
            }
            root.optJSONArray("unknown_sms")?.forEachObject { o ->
                db.insertWithOnConflict("unknown_sms", null, values(o, skip = setOf("id"), cols.getValue("unknown_sms")), SQLiteDatabase.CONFLICT_IGNORE)
            }
            root.optJSONArray("trusted_senders")?.forEachObject { o ->
                db.insertWithOnConflict("trusted_senders", null, values(o, skip = emptySet(), cols.getValue("trusted_senders")), SQLiteDatabase.CONFLICT_IGNORE)
            }
            root.optJSONArray("category_rules")?.forEachObject { o ->
                db.insertWithOnConflict("category_rules", null, values(o, skip = emptySet(), cols.getValue("category_rules")), SQLiteDatabase.CONFLICT_IGNORE)
            }
            // Sadaqah: the same amount and creation time is the same entry.
            if (includePrivate) root.optJSONArray("sadaqah")?.forEachObject { o ->
                val exists = db.rawQuery(
                    "SELECT 1 FROM sadaqah WHERE amount = ? AND created_ts = ?",
                    arrayOf(o.optDouble("amount").toString(), o.optLong("created_ts").toString()),
                ).use { it.moveToFirst() }
                if (exists) return@forEachObject
                val v = values(o, skip = setOf("id", "account_id", "txn_id"), cols.getValue("sadaqah"))
                if (!o.isNull("account_id")) accountIds[o.optLong("account_id")]?.let { v.put("account_id", it) }
                if (!o.isNull("txn_id")) txnIds[o.optLong("txn_id")]?.let { v.put("txn_id", it) }
                db.insert("sadaqah", null, v)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        Db.get(ctx).assignUnassigned()
        return Result(newTxns, newLoans)
    }

    /** Rows for sync / auto-backup: no sadaqah transactions, no "sadaqah" category name, no sadaqah rules. */
    private fun publicRows(table: String, rows: JSONArray, sadaqahTxns: Set<Long>): JSONArray {
        if (table != "txns" && table != "category_rules") return rows
        val out = JSONArray()
        for (i in 0 until rows.length()) {
            val o = rows.getJSONObject(i)
            if (table == "category_rules") {
                if (PrivateExport.keepRule(o.optString("category"))) out.put(o)
                continue
            }
            if (!PrivateExport.keepTxn(o.optLong("id"), sadaqahTxns)) continue
            if (!o.isNull("category")) o.put("category", PrivateExport.publicCategory(o.optString("category")))
            out.put(o)
        }
        return out
    }

    private fun dump(db: SQLiteDatabase, table: String): JSONArray {
        val arr = JSONArray()
        db.rawQuery("SELECT * FROM $table", null).use { c ->
            while (c.moveToNext()) {
                val o = JSONObject()
                for (i in 0 until c.columnCount) {
                    val name = c.getColumnName(i)
                    when (c.getType(i)) {
                        android.database.Cursor.FIELD_TYPE_NULL -> o.put(name, JSONObject.NULL)
                        android.database.Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                        android.database.Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                        else -> o.put(name, c.getString(i))
                    }
                }
                arr.put(o)
            }
        }
        return arr
    }

    /** Columns of [table] on this phone: a backup from a newer app version still restores. */
    private fun columnsOf(db: SQLiteDatabase, table: String): Set<String> =
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }

    private fun values(o: JSONObject, skip: Set<String>, columns: Set<String>): ContentValues {
        val v = ContentValues()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k in skip || k !in columns) continue
            when (val x = o.get(k)) {
                JSONObject.NULL -> v.putNull(k)
                is Int -> v.put(k, x.toLong())
                is Long -> v.put(k, x)
                is Double -> v.put(k, x)
                is Number -> v.put(k, x.toDouble())
                is Boolean -> v.put(k, if (x) 1 else 0)
                else -> v.put(k, x.toString())
            }
        }
        return v
    }

    private fun existingId(db: SQLiteDatabase, table: String, column: String, value: String): Long =
        db.rawQuery("SELECT id FROM $table WHERE $column = ?", arrayOf(value)).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }

    private inline fun JSONArray.forEachObject(action: (JSONObject) -> Unit) {
        for (i in 0 until length()) action(getJSONObject(i))
    }
}
