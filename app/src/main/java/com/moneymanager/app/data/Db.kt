package com.moneymanager.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.moneymanager.app.sms.ParsedTxn
import java.time.LocalDate
import java.time.ZoneId

data class Txn(
    val id: Long,
    val source: String,
    val type: String,
    val direction: Int,
    val amount: Double,
    val fee: Double,
    val balance: Double?,
    val counterparty: String?,
    val trxId: String?,
    val body: String,
    val ts: Long,
    val loanId: Long?,
)

data class Loan(
    val id: Long,
    val name: String,
    val phone: String,
    val email: String,
    val amount: Double,
    val paid: Double,
    val dueDay: Long,
    val note: String,
    val remindersOn: Boolean,
    val lastReminderDay: Long?,
) {
    val remaining: Double get() = (amount - paid).coerceAtLeast(0.0)
    val isPaid: Boolean get() = remaining < 0.01
}

data class UnknownSms(val id: Long, val sender: String, val body: String, val ts: Long)

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "money.db", null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE txns(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source TEXT NOT NULL, type TEXT NOT NULL, direction INTEGER NOT NULL,
                amount REAL NOT NULL, fee REAL NOT NULL DEFAULT 0, balance REAL,
                counterparty TEXT, trx_id TEXT, sender TEXT NOT NULL, body TEXT NOT NULL,
                ts INTEGER NOT NULL, msg_key TEXT NOT NULL UNIQUE, loan_id INTEGER)"""
        )
        db.execSQL("CREATE UNIQUE INDEX idx_txn_trx ON txns(source, trx_id) WHERE trx_id IS NOT NULL")
        db.execSQL("CREATE INDEX idx_txn_ts ON txns(ts)")
        db.execSQL(
            """CREATE TABLE loans(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL, phone TEXT NOT NULL DEFAULT '', email TEXT NOT NULL DEFAULT '',
                amount REAL NOT NULL, paid REAL NOT NULL DEFAULT 0, due_day INTEGER NOT NULL,
                note TEXT NOT NULL DEFAULT '', reminders_on INTEGER NOT NULL DEFAULT 1,
                last_reminder_day INTEGER, created_ts INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE repayments(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                loan_id INTEGER NOT NULL, amount REAL NOT NULL, ts INTEGER NOT NULL, txn_id INTEGER)"""
        )
        db.execSQL("CREATE UNIQUE INDEX idx_repay_txn ON repayments(txn_id) WHERE txn_id IS NOT NULL")
        db.execSQL(
            """CREATE TABLE reminder_log(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                loan_id INTEGER NOT NULL, ts INTEGER NOT NULL, channel TEXT NOT NULL,
                ok INTEGER NOT NULL, message TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE unknown_sms(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                sender TEXT NOT NULL, body TEXT NOT NULL, ts INTEGER NOT NULL, msg_key TEXT NOT NULL UNIQUE)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Add migrations here, one `if (oldVersion < N)` block per version. Never drop user data.
    }

    // ---------- transactions ----------

    /** Returns the new row id, or -1 if this SMS / TrxID was already saved. */
    fun insertTxn(p: ParsedTxn, sender: String, body: String, ts: Long): Long {
        val v = ContentValues().apply {
            put("source", p.source)
            put("type", p.type.name)
            put("direction", p.type.direction)
            put("amount", p.amount)
            put("fee", p.fee)
            put("balance", p.balance)
            put("counterparty", p.counterparty)
            put("trx_id", p.trxId)
            put("sender", sender)
            put("body", body)
            put("ts", ts)
            put("msg_key", msgKey(sender, body))
        }
        return writableDatabase.insertWithOnConflict("txns", null, v, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun listTxns(limit: Int = 500): List<Txn> =
        readableDatabase.rawQuery("SELECT * FROM txns ORDER BY ts DESC LIMIT $limit", null).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Txn(
                        id = c.long("id"), source = c.str("source"), type = c.str("type"),
                        direction = c.int("direction"), amount = c.dbl("amount"), fee = c.dbl("fee"),
                        balance = c.optDbl("balance"), counterparty = c.optStr("counterparty"),
                        trxId = c.optStr("trx_id"), body = c.str("body"), ts = c.long("ts"),
                        loanId = c.optLong("loan_id"),
                    )
                )
            }
        }

    /** (money in, money out incl. fees) since the 1st of this month. */
    fun monthTotals(): Pair<Double, Double> {
        val start = LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return readableDatabase.rawQuery(
            """SELECT COALESCE(SUM(CASE WHEN direction > 0 THEN amount END), 0),
                      COALESCE(SUM(CASE WHEN direction < 0 THEN amount + fee END), 0)
               FROM txns WHERE ts >= ?""",
            arrayOf(start.toString()),
        ).use { c -> if (c.moveToFirst()) c.getDouble(0) to c.getDouble(1) else 0.0 to 0.0 }
    }

    // ---------- review queue ----------

    fun insertUnknown(sender: String, body: String, ts: Long) {
        val v = ContentValues().apply {
            put("sender", sender); put("body", body); put("ts", ts); put("msg_key", msgKey(sender, body))
        }
        writableDatabase.insertWithOnConflict("unknown_sms", null, v, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun listUnknown(): List<UnknownSms> =
        readableDatabase.rawQuery("SELECT * FROM unknown_sms ORDER BY ts DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(UnknownSms(c.long("id"), c.str("sender"), c.str("body"), c.long("ts"))) }
        }

    fun deleteUnknown(id: Long) {
        writableDatabase.delete("unknown_sms", "id = ?", arrayOf(id.toString()))
    }

    // ---------- loans ----------

    fun addLoan(name: String, phone: String, email: String, amount: Double, dueDay: Long, note: String): Long {
        val v = ContentValues().apply {
            put("name", name); put("phone", phone); put("email", email); put("amount", amount)
            put("due_day", dueDay); put("note", note); put("created_ts", System.currentTimeMillis())
        }
        return writableDatabase.insert("loans", null, v)
    }

    /** Open loans first (earliest due first), then paid ones. */
    fun listLoans(): List<Loan> =
        readableDatabase.rawQuery(
            "SELECT * FROM loans ORDER BY (paid >= amount - 0.005), due_day", null
        ).use { c -> buildList { while (c.moveToNext()) add(c.toLoan()) } }

    fun findOpenLoanByPhone(phone: String): Loan? =
        readableDatabase.rawQuery(
            "SELECT * FROM loans WHERE phone = ? AND paid < amount - 0.005 ORDER BY due_day LIMIT 1",
            arrayOf(phone),
        ).use { c -> if (c.moveToFirst()) c.toLoan() else null }

    /** Records a repayment. Returns false if this transaction was already used for a repayment. */
    fun addRepayment(loanId: Long, amount: Double, txnId: Long?): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val v = ContentValues().apply {
                put("loan_id", loanId); put("amount", amount); put("ts", System.currentTimeMillis())
                if (txnId != null) put("txn_id", txnId)
            }
            if (db.insertWithOnConflict("repayments", null, v, SQLiteDatabase.CONFLICT_IGNORE) < 0) return false
            db.execSQL("UPDATE loans SET paid = paid + ? WHERE id = ?", arrayOf<Any>(amount, loanId))
            if (txnId != null) db.execSQL("UPDATE txns SET loan_id = ? WHERE id = ?", arrayOf<Any>(loanId, txnId))
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun setReminders(loanId: Long, on: Boolean) {
        writableDatabase.execSQL("UPDATE loans SET reminders_on = ? WHERE id = ?", arrayOf<Any>(if (on) 1 else 0, loanId))
    }

    fun markReminded(loanId: Long, day: Long) {
        writableDatabase.execSQL("UPDATE loans SET last_reminder_day = ? WHERE id = ?", arrayOf<Any>(day, loanId))
    }

    fun deleteLoan(loanId: Long) {
        val db = writableDatabase
        db.delete("repayments", "loan_id = ?", arrayOf(loanId.toString()))
        db.delete("reminder_log", "loan_id = ?", arrayOf(loanId.toString()))
        db.execSQL("UPDATE txns SET loan_id = NULL WHERE loan_id = ?", arrayOf<Any>(loanId))
        db.delete("loans", "id = ?", arrayOf(loanId.toString()))
    }

    fun logReminder(loanId: Long, channel: String, ok: Boolean, message: String) {
        val v = ContentValues().apply {
            put("loan_id", loanId); put("ts", System.currentTimeMillis()); put("channel", channel)
            put("ok", if (ok) 1 else 0); put("message", message)
        }
        writableDatabase.insert("reminder_log", null, v)
    }

    // ---------- helpers ----------

    private fun msgKey(sender: String, body: String) = sender.trim().uppercase() + "|" + body.trim()

    private fun Cursor.toLoan() = Loan(
        id = long("id"), name = str("name"), phone = str("phone"), email = str("email"),
        amount = dbl("amount"), paid = dbl("paid"), dueDay = long("due_day"), note = str("note"),
        remindersOn = int("reminders_on") == 1, lastReminderDay = optLong("last_reminder_day"),
    )

    private fun Cursor.col(n: String) = getColumnIndexOrThrow(n)
    private fun Cursor.str(n: String): String = getString(col(n)) ?: ""
    private fun Cursor.long(n: String) = getLong(col(n))
    private fun Cursor.int(n: String) = getInt(col(n))
    private fun Cursor.dbl(n: String) = getDouble(col(n))
    private fun Cursor.optStr(n: String): String? = col(n).let { if (isNull(it)) null else getString(it) }
    private fun Cursor.optLong(n: String): Long? = col(n).let { if (isNull(it)) null else getLong(it) }
    private fun Cursor.optDbl(n: String): Double? = col(n).let { if (isNull(it)) null else getDouble(it) }

    companion object {
        private const val VERSION = 1

        @Volatile private var instance: Db? = null

        fun get(ctx: Context): Db =
            instance ?: synchronized(this) { instance ?: Db(ctx.applicationContext).also { instance = it } }
    }
}
