package com.moneymanager.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.moneymanager.app.sms.AppNotices
import com.moneymanager.app.sms.Banks
import com.moneymanager.app.sms.ParsedTxn
import com.moneymanager.app.sms.SmsParser
import com.moneymanager.app.sms.TxnType
import com.moneymanager.app.util.AccountMath
import com.moneymanager.app.util.BalPoint
import com.moneymanager.app.util.Categories
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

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
    val sender: String,
    val body: String,
    val ts: Long,
    val loanId: Long?,
    val category: String?,
    val note: String,
    /** The account (bKash, a bank account, cash…) this belongs to. */
    val accountId: Long? = null,
) {
    /** Entered by hand (not read from an SMS). */
    val isManual: Boolean get() = sender == Db.MANUAL_SENDER
}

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
    val createdTs: Long,
    /** Pay-back time on the due day (minutes after midnight), or null for "any time". */
    val dueMinutes: Int? = null,
    /** This loan's reminder plan. */
    val plan: ReminderPlan = ReminderPlan(),
    /** Late reminders already sent since the due date. */
    val overdueSent: Int = 0,
    /** Custom reminder text for this person; blank = use the messages from Settings. */
    val message: String = "",
    /** [LENT] = money owed to me (reminders by SMS to the person); [BORROWED] = money I owe (reminders to me only). */
    val kind: String = LENT,
    /** Borrowed only: remind me (notifications) about this debt. */
    val selfRemind: Boolean = true,
    /** Borrowed only: "Later" was tapped; no "you can pay back" notice before this time (epoch ms). */
    val snoozeUntil: Long? = null,
    /** Borrowed only: the day the last notice to me was shown. */
    val lastNoticeDay: Long? = null,
) {
    val remaining: Double get() = (amount - paid).coerceAtLeast(0.0)
    val isPaid: Boolean get() = remaining < 0.01
    val isBorrowed: Boolean get() = kind == BORROWED
    val hasDueDate: Boolean get() = dueDay != NO_DUE_DAY

    companion object {
        const val LENT = "lent"
        const val BORROWED = "borrowed"
        /** Due day stored for "No fixed date" (an epoch day far in the future, so sorting puts it last). */
        const val NO_DUE_DAY = 2_000_000L
    }
}

/**
 * Sadaqah given or intended. Private: never synced, never on the web dashboard (see Backup).
 * [kind]: sadaqah, zakat, jariyah, fitrah. [status]: intended or given. [txnId]: the manual
 * transaction made when it was paid from an account.
 */
data class Sadaqah(
    val id: Long,
    val amount: Double,
    val kind: String,
    val recipient: String,
    val reason: String,
    val status: String,
    val intendedTs: Long,
    val givenTs: Long?,
    val accountId: Long?,
    val txnId: Long?,
    val createdTs: Long,
) {
    val isGiven: Boolean get() = status == GIVEN

    companion object {
        const val INTENDED = "intended"
        const val GIVEN = "given"
        val KINDS = listOf("sadaqah", "zakat", "jariyah", "fitrah")
    }
}

/**
 * When to remind one borrower. [minutes] is the time of day (null = the default time from Settings),
 * [beforeDays] = days before the due date (0 = no early reminder), [everyDays] = how often once late
 * (0 = never after the due day), [maxLate] = stop after this many late reminders (0 = until paid).
 */
data class ReminderPlan(
    val minutes: Int? = null,
    val beforeDays: Int = 3,
    val everyDays: Int = 7,
    val maxLate: Int = 0,
)

/**
 * A wallet or bank account. [kind]: bkash, nagad, rocket, upay, bank, card, cash, other.
 * [source] is the SMS sender it matches (e.g. "bKash", "DBBL"); [number] the account/wallet number
 * (its last 4 digits tell two accounts at the same bank apart). [opening] is the balance typed in at
 * [openingTs]; see AccountMath for how the current balance is worked out.
 */
data class Account(
    val id: Long,
    val name: String,
    val kind: String,
    val number: String,
    val source: String,
    val opening: Double,
    val openingTs: Long,
    val note: String,
    val hidden: Boolean,
    val createdTs: Long,
    /** Counts toward "can I pay back what I borrowed" (off for savings). */
    val forDebts: Boolean = true,
)

/** An account with its figures: balance now, and money in/out this month. */
data class AccountSummary(val account: Account, val balance: Double, val monthIn: Double, val monthOut: Double, val count: Int)

/** An SMS sender the person chose to track (a bank not in the built-in list, or a number). */
data class TrustedSender(val key: String, val sender: String, val name: String)

data class Repayment(val id: Long, val loanId: Long, val amount: Double, val ts: Long, val fromSms: Boolean)

/** status: sending → sent → delivered, or failed. */
data class ReminderEntry(val id: Long, val loanId: Long, val ts: Long, val channel: String, val status: String, val message: String)

data class UnknownSms(val id: Long, val sender: String, val body: String, val ts: Long)

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "money.db", null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        // Version 1 schema, then every migration: fresh installs and upgrades end up identical.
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
        onUpgrade(db, 1, VERSION)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // One `if (oldVersion < N)` block per version. Never drop user data.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE txns ADD COLUMN category TEXT")
            db.execSQL("ALTER TABLE txns ADD COLUMN note TEXT NOT NULL DEFAULT ''")
            db.execSQL("CREATE TABLE category_rules(counterparty TEXT PRIMARY KEY, category TEXT NOT NULL)")
            db.execSQL("ALTER TABLE reminder_log ADD COLUMN status TEXT NOT NULL DEFAULT 'sent'")
            db.execSQL("UPDATE reminder_log SET status = 'failed' WHERE ok = 0")
            // Give existing transactions the same first guess new ones get (see Categories.guess).
            db.execSQL(
                """UPDATE txns SET category = CASE
                     WHEN loan_id IS NOT NULL THEN 'loan'
                     WHEN lower(body) LIKE '%salary%' THEN 'salary'
                     WHEN type = 'RECHARGE' THEN 'recharge'
                     WHEN type = 'BILL' THEN 'bills'
                     WHEN type IN ('CASH_OUT', 'CASH_IN') THEN 'cash'
                     WHEN type IN ('SEND', 'RECEIVED', 'ADD_MONEY') THEN 'transfer'
                     WHEN type = 'PAYMENT' THEN 'shopping'
                     ELSE 'other' END
                   WHERE category IS NULL"""
            )
        }
        if (oldVersion < 3) {
            // Pay-back time and a reminder plan per loan. Defaults = the old fixed schedule.
            db.execSQL("ALTER TABLE loans ADD COLUMN due_minutes INTEGER")
            db.execSQL("ALTER TABLE loans ADD COLUMN remind_minutes INTEGER")
            db.execSQL("ALTER TABLE loans ADD COLUMN before_days INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE loans ADD COLUMN every_days INTEGER NOT NULL DEFAULT 7")
            db.execSQL("ALTER TABLE loans ADD COLUMN max_late INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE loans ADD COLUMN overdue_sent INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE loans ADD COLUMN message TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 4) {
            // Accounts (wallets, bank accounts, cash). Every SMS source seen so far becomes an account.
            db.execSQL(
                """CREATE TABLE accounts(
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL, kind TEXT NOT NULL, number TEXT NOT NULL DEFAULT '',
                    source TEXT NOT NULL, opening REAL NOT NULL DEFAULT 0, opening_ts INTEGER NOT NULL DEFAULT 0,
                    note TEXT NOT NULL DEFAULT '', hidden INTEGER NOT NULL DEFAULT 0, created_ts INTEGER NOT NULL)"""
            )
            db.execSQL("ALTER TABLE txns ADD COLUMN account_id INTEGER")
            db.execSQL("CREATE INDEX idx_txn_account ON txns(account_id)")
            val now = System.currentTimeMillis()
            val sources = db.rawQuery("SELECT DISTINCT source FROM txns", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            for (src in sources) {
                val id = db.insert("accounts", null, ContentValues().apply {
                    put("name", AccountMath.displayName(src)); put("kind", AccountMath.kindOf(src)); put("source", src); put("created_ts", now)
                })
                db.execSQL("UPDATE txns SET account_id = ? WHERE source = ?", arrayOf<Any>(id, src))
            }
        }
        if (oldVersion < 5) {
            // Senders the person tracks by hand (key = sender upper-cased, letters and digits only).
            db.execSQL(
                """CREATE TABLE trusted_senders(
                    sender_key TEXT PRIMARY KEY, sender TEXT NOT NULL, name TEXT NOT NULL, created_ts INTEGER NOT NULL)"""
            )
        }
        if (oldVersion < 6) {
            // Money I borrowed (same table as lent, kind = 'borrowed'), accounts that count for paying it
            // back, and the private sadaqah record. Existing loans stay 'lent'.
            db.execSQL("ALTER TABLE loans ADD COLUMN kind TEXT NOT NULL DEFAULT 'lent'")
            db.execSQL("ALTER TABLE loans ADD COLUMN self_remind INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE loans ADD COLUMN snooze_until INTEGER")
            db.execSQL("ALTER TABLE loans ADD COLUMN last_notice_day INTEGER")
            db.execSQL("ALTER TABLE accounts ADD COLUMN for_debts INTEGER NOT NULL DEFAULT 1")
            db.execSQL(
                """CREATE TABLE sadaqah(
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    amount REAL NOT NULL, kind TEXT NOT NULL DEFAULT 'sadaqah',
                    recipient TEXT NOT NULL DEFAULT '', reason TEXT NOT NULL DEFAULT '',
                    status TEXT NOT NULL DEFAULT 'given', intended_ts INTEGER NOT NULL, given_ts INTEGER,
                    account_id INTEGER, txn_id INTEGER, created_ts INTEGER NOT NULL)"""
            )
        }
    }

    // ---------- transactions ----------

    /** Returns the new row id, or -1 if this SMS / TrxID was already saved. */
    fun insertTxn(p: ParsedTxn, sender: String, body: String, ts: Long): Long {
        val category = p.counterparty?.let { categoryRule(it) } ?: Categories.guess(p.type, body)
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
            put("category", category)
            put("account_id", accountFor(p.source, body))
        }
        val id = writableDatabase.insertWithOnConflict("txns", null, v, SQLiteDatabase.CONFLICT_IGNORE)
        // Read now (e.g. after a parser update): it no longer needs to wait in Review.
        if (id >= 0) writableDatabase.delete("unknown_sms", "msg_key = ?", arrayOf(msgKey(sender, body)))
        return id
    }

    /**
     * True if [p] is already saved from the other channel (SMS vs. app notification, [fromApp] tells which
     * this one is): same source, direction and amount within 10 minutes, and one of the two has no TrxID.
     * When both have TrxIDs the (source, TrxID) index decides.
     */
    fun hasTwin(p: ParsedTxn, ts: Long, fromApp: Boolean): Boolean {
        val appSender = "%" + AppNotices.SUFFIX
        val sql = "SELECT 1 FROM txns WHERE source = ? COLLATE NOCASE AND direction = ? AND ABS(amount - ?) < 0.005 " +
            "AND ABS(ts - ?) <= 600000 AND sender " + (if (fromApp) "NOT LIKE ?" else "LIKE ?") +
            (if (p.trxId == null) "" else " AND trx_id IS NULL") + " LIMIT 1"
        return readableDatabase.rawQuery(
            sql, arrayOf(p.source, p.type.direction.toString(), p.amount.toString(), ts.toString(), appSender),
        ).use { it.moveToFirst() }
    }

    /** The account an SMS belongs to; a new account is made the first time a sender is seen. */
    fun accountFor(source: String, body: String): Long {
        val all = listAccounts(includeHidden = true)
        AccountMath.match(source, body, all.map { AccountMath.Matchable(it.id, it.source, it.number) })?.let { return it }
        // A tracked sender's source is already the name the person gave it.
        val name = Banks.find(source)?.name ?: AccountMath.displayName(source)
        return addAccount(name, AccountMath.kindOf(source), "", source, 0.0, 0L, "")
    }

    // ---------- senders tracked by hand ----------

    /** Tracked senders: comparison key → the name their transactions are saved under. */
    fun trusted(): Map<String, String> =
        readableDatabase.rawQuery("SELECT sender_key, name FROM trusted_senders", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
        }

    fun listTrusted(): List<TrustedSender> =
        readableDatabase.rawQuery("SELECT sender_key, sender, name FROM trusted_senders ORDER BY name", null).use { c ->
            buildList { while (c.moveToNext()) add(TrustedSender(c.getString(0), c.getString(1), c.getString(2))) }
        }

    fun addTrusted(sender: String, name: String) {
        writableDatabase.insertWithOnConflict("trusted_senders", null, ContentValues().apply {
            put("sender_key", Banks.key(sender)); put("sender", sender.trim()); put("name", name.trim()); put("created_ts", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeTrusted(key: String) {
        writableDatabase.delete("trusted_senders", "sender_key = ?", arrayOf(key))
    }


    /**
     * A transaction typed in by hand, or one made from a Review SMS ([sender] + [body] given:
     * then the usual sender|body de-duplication applies).
     */
    fun insertManualTxn(
        source: String, type: TxnType, amount: Double, counterparty: String?, note: String,
        category: String, ts: Long, sender: String? = null, body: String? = null, accountId: Long? = null,
    ): Long {
        val v = ContentValues().apply {
            put("source", source)
            put("type", type.name)
            put("direction", type.direction)
            put("amount", amount)
            put("counterparty", counterparty?.takeIf { it.isNotBlank() })
            put("sender", sender ?: MANUAL_SENDER)
            put("body", body ?: "")
            put("ts", ts)
            put("msg_key", if (sender != null && body != null) msgKey(sender, body) else "$MANUAL_SENDER|${UUID.randomUUID()}")
            put("category", category)
            put("note", note)
            put("account_id", accountId ?: accountFor(source, body ?: ""))
        }
        return writableDatabase.insertWithOnConflict("txns", null, v, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** Hand-entered transactions can be fully edited. */
    fun updateManualTxn(id: Long, source: String, type: TxnType, amount: Double, counterparty: String?, note: String, category: String, ts: Long, accountId: Long? = null) {
        val v = ContentValues().apply {
            put("source", source); put("type", type.name); put("direction", type.direction); put("amount", amount)
            accountId?.let { put("account_id", it) }
            put("counterparty", counterparty?.takeIf { it.isNotBlank() }); put("note", note); put("category", category); put("ts", ts)
        }
        writableDatabase.update("txns", v, "id = ? AND sender = ?", arrayOf(id.toString(), MANUAL_SENDER))
    }

    fun listTxns(limit: Int = 1000): List<Txn> =
        readableDatabase.rawQuery("SELECT * FROM txns ORDER BY ts DESC, id DESC LIMIT $limit", null).use { c ->
            buildList { while (c.moveToNext()) add(c.toTxn()) }
        }

    fun listTxnsForAccount(accountId: Long, limit: Int = 1000): List<Txn> =
        readableDatabase.rawQuery("SELECT * FROM txns WHERE account_id = ? ORDER BY ts DESC, id DESC LIMIT $limit", arrayOf(accountId.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.toTxn()) }
        }

    /** Move one transaction to another account (e.g. two bKash numbers that SMS can't tell apart). */
    fun setTxnAccount(txnId: Long, accountId: Long) {
        writableDatabase.execSQL("UPDATE txns SET account_id = ? WHERE id = ?", arrayOf<Any>(accountId, txnId))
    }

    /**
     * Re-files SMS from tracked senders whose source the parser now reads differently (one bank number
     * sending both CellFin and ATM messages: each kind goes to its own account). A transaction moves to
     * the new source's account only if it was still in the account picked automatically for the old one,
     * so one the person moved by hand stays put. Returns how many changed.
     */
    fun refileTracked(trusted: Map<String, String> = trusted()): Int {
        if (trusted.isEmpty()) return 0
        data class Row(val id: Long, val source: String, val sender: String, val body: String, val accountId: Long?)
        val rows = readableDatabase.rawQuery(
            "SELECT id, source, sender, body, account_id FROM txns WHERE sender != ? AND body IS NOT NULL", arrayOf(MANUAL_SENDER),
        ).use { c ->
            buildList { while (c.moveToNext()) add(Row(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), if (c.isNull(4)) null else c.getLong(4))) }
        }
        var changed = 0
        for (r in rows) {
            val name = trusted[Banks.key(r.sender)] ?: continue
            val source = SmsParser.trustedSource(name, r.body)
            if (source == r.source) continue
            val auto = r.accountId == null || getAccount(r.accountId)?.source.equals(r.source, ignoreCase = true)
            writableDatabase.update("txns", ContentValues().apply {
                put("source", source)
                if (auto) put("account_id", accountFor(source, r.body))
            }, "id = ?", arrayOf(r.id.toString()))
            changed++
        }
        return changed
    }

    // ---------- accounts ----------

    /** Gives every transaction without an account one (after restoring an older backup). */
    fun assignUnassigned() {
        val rows = readableDatabase.rawQuery("SELECT id, source, body FROM txns WHERE account_id IS NULL", null).use { c ->
            buildList { while (c.moveToNext()) add(Triple(c.getLong(0), c.getString(1), c.getString(2))) }
        }
        for ((id, source, body) in rows) setTxnAccount(id, accountFor(source, body))
    }

    fun addAccount(name: String, kind: String, number: String, source: String, opening: Double, openingTs: Long, note: String): Long =
        writableDatabase.insert("accounts", null, ContentValues().apply {
            put("name", name.trim()); put("kind", kind); put("number", number.trim()); put("source", source.trim())
            put("opening", opening); put("opening_ts", openingTs); put("note", note.trim()); put("created_ts", System.currentTimeMillis())
        })

    fun updateAccount(id: Long, name: String, kind: String, number: String, source: String, note: String) {
        writableDatabase.update("accounts", ContentValues().apply {
            put("name", name.trim()); put("kind", kind); put("number", number.trim()); put("source", source.trim()); put("note", note.trim())
        }, "id = ?", arrayOf(id.toString()))
    }

    /** "My balance is X now": the newest anchor for the balance (see AccountMath). */
    fun setBalanceNow(id: Long, balance: Double) {
        writableDatabase.update("accounts", ContentValues().apply {
            put("opening", balance); put("opening_ts", System.currentTimeMillis())
        }, "id = ?", arrayOf(id.toString()))
    }

    fun setAccountForDebts(id: Long, on: Boolean) {
        writableDatabase.execSQL("UPDATE accounts SET for_debts = ? WHERE id = ?", arrayOf<Any>(if (on) 1 else 0, id))
    }

    fun setAccountHidden(id: Long, hidden: Boolean) {
        writableDatabase.execSQL("UPDATE accounts SET hidden = ? WHERE id = ?", arrayOf<Any>(if (hidden) 1 else 0, id))
    }

    /** Deletes an account. Its hand-entered transactions go with it; SMS ones move to [moveTo] (or stay unassigned). */
    fun deleteAccount(id: Long, moveTo: Long?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("txns", "account_id = ? AND sender = ?", arrayOf(id.toString(), MANUAL_SENDER))
            if (moveTo != null) db.execSQL("UPDATE txns SET account_id = ? WHERE account_id = ?", arrayOf<Any>(moveTo, id))
            else db.execSQL("UPDATE txns SET account_id = NULL WHERE account_id = ?", arrayOf<Any>(id))
            db.delete("accounts", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getAccount(id: Long): Account? =
        readableDatabase.rawQuery("SELECT * FROM accounts WHERE id = ?", arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.toAccount() else null }

    fun listAccounts(includeHidden: Boolean = false): List<Account> =
        readableDatabase.rawQuery(
            "SELECT * FROM accounts ${if (includeHidden) "" else "WHERE hidden = 0"} ORDER BY id", null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.toAccount()) } }

    fun accountSummary(a: Account): AccountSummary {
        val moves = readableDatabase.rawQuery(
            "SELECT ts, direction, amount, fee, CASE WHEN sender != ? THEN balance END FROM txns WHERE account_id = ?",
            arrayOf(MANUAL_SENDER, a.id.toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) add(AccountMath.Move(c.getLong(0), c.getInt(1), c.getDouble(2), c.getDouble(3), if (c.isNull(4)) null else c.getDouble(4))) }
        }
        val start = monthStart()
        val month = moves.filter { it.ts >= start }
        return AccountSummary(
            a, AccountMath.balance(a.opening, a.openingTs, moves),
            month.filter { it.direction > 0 }.sumOf { it.amount },
            month.filter { it.direction < 0 }.sumOf { it.amount + it.fee },
            moves.size,
        )
    }

    fun accountSummaries(includeHidden: Boolean = false): List<AccountSummary> = listAccounts(includeHidden).map { accountSummary(it) }

    fun getTxn(id: Long): Txn? =
        readableDatabase.rawQuery("SELECT * FROM txns WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) c.toTxn() else null }

    /** Only hand-entered transactions can be deleted (SMS ones would come back on the next import). */
    fun deleteManualTxn(id: Long) {
        writableDatabase.delete("txns", "id = ? AND sender = ?", arrayOf(id.toString(), MANUAL_SENDER))
    }

    fun updateNote(id: Long, note: String) {
        writableDatabase.execSQL("UPDATE txns SET note = ? WHERE id = ?", arrayOf<Any>(note.trim(), id))
    }

    /**
     * Sets a category and learns from it: future (and past) transactions with the same
     * counterparty get the same category.
     */
    fun setCategory(txnId: Long, category: String) {
        val db = writableDatabase
        val counterparty = getTxn(txnId)?.counterparty
        db.beginTransaction()
        try {
            db.execSQL("UPDATE txns SET category = ? WHERE id = ?", arrayOf<Any>(category, txnId))
            if (!counterparty.isNullOrBlank()) {
                db.execSQL(
                    "INSERT OR REPLACE INTO category_rules(counterparty, category) VALUES(?, ?)",
                    arrayOf<Any>(counterparty, category),
                )
                db.execSQL("UPDATE txns SET category = ? WHERE counterparty = ?", arrayOf<Any>(category, counterparty))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun categoryRule(counterparty: String): String? =
        readableDatabase.rawQuery("SELECT category FROM category_rules WHERE counterparty = ?", arrayOf(counterparty))
            .use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun monthStart(): Long =
        LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** (money in, money out incl. fees) since the 1st of this month. */
    fun monthTotals(): Pair<Double, Double> =
        readableDatabase.rawQuery(
            """SELECT COALESCE(SUM(CASE WHEN direction > 0 THEN amount END), 0),
                      COALESCE(SUM(CASE WHEN direction < 0 THEN amount + fee END), 0)
               FROM txns WHERE ts >= ?""",
            arrayOf(monthStart().toString()),
        ).use { c -> if (c.moveToFirst()) c.getDouble(0) to c.getDouble(1) else 0.0 to 0.0 }

    /** Money out this month by category key, biggest first. */
    fun monthSpendingByCategory(accountId: Long? = null): List<Pair<String, Double>> =
        readableDatabase.rawQuery(
            """SELECT COALESCE(category, 'other'), SUM(amount + fee) AS total FROM txns
               WHERE direction < 0 AND ts >= ? ${if (accountId != null) "AND account_id = $accountId" else ""}
               GROUP BY 1 ORDER BY total DESC""",
            arrayOf(monthStart().toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getDouble(1)) } }

    /** SMS transactions for the balance check (hand-entered ones have no balance). */
    fun balancePoints(): List<BalPoint> =
        readableDatabase.rawQuery(
            "SELECT id, source, direction, amount, fee, balance, ts FROM txns WHERE sender != ? ORDER BY ts",
            arrayOf(MANUAL_SENDER),
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    BalPoint(
                        c.getLong(0), c.getString(1), c.getInt(2), c.getDouble(3), c.getDouble(4),
                        if (c.isNull(5)) null else c.getDouble(5), c.getLong(6),
                    )
                )
            }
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

    fun countUnknown(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM unknown_sms", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun deleteUnknown(id: Long) {
        writableDatabase.delete("unknown_sms", "id = ?", arrayOf(id.toString()))
    }

    // ---------- loans ----------

    /**
     * A borrowed debt is saved with reminders_on = 0: SMS reminders are only for money lent, and an older
     * app version that syncs this row then still never texts the lender.
     */
    fun addLoan(name: String, phone: String, email: String, amount: Double, dueDay: Long, dueMinutes: Int?, note: String,
        kind: String = Loan.LENT,
    ): Long {
        val v = ContentValues().apply {
            put("name", name); put("phone", phone); put("email", email); put("amount", amount)
            put("due_day", dueDay); put("due_minutes", dueMinutes); put("note", note)
            put("created_ts", System.currentTimeMillis())
            put("kind", kind)
            if (kind == Loan.BORROWED) put("reminders_on", 0)
        }
        return writableDatabase.insert("loans", null, v)
    }

    fun setSnooze(loanId: Long, untilTs: Long) {
        writableDatabase.execSQL("UPDATE loans SET snooze_until = ? WHERE id = ?", arrayOf<Any>(untilTs, loanId))
    }

    fun markNoticed(loanId: Long, day: Long) {
        writableDatabase.execSQL("UPDATE loans SET last_notice_day = ? WHERE id = ?", arrayOf<Any>(day, loanId))
    }

    fun setSelfRemind(loanId: Long, on: Boolean) {
        writableDatabase.execSQL("UPDATE loans SET self_remind = ? WHERE id = ?", arrayOf<Any>(if (on) 1 else 0, loanId))
    }

    /** A new due date restarts the late-reminder count. */
    fun updateLoan(id: Long, name: String, phone: String, email: String, amount: Double, dueDay: Long, dueMinutes: Int?, note: String) {
        val old = getLoan(id)
        val v = ContentValues().apply {
            put("name", name); put("phone", phone); put("email", email); put("amount", amount)
            put("due_day", dueDay); put("due_minutes", dueMinutes); put("note", note)
            if (old != null && old.dueDay != dueDay) put("overdue_sent", 0)
        }
        writableDatabase.update("loans", v, "id = ?", arrayOf(id.toString()))
    }

    fun setPlan(id: Long, plan: ReminderPlan, message: String) {
        val v = ContentValues().apply {
            put("remind_minutes", plan.minutes); put("before_days", plan.beforeDays)
            put("every_days", plan.everyDays); put("max_late", plan.maxLate); put("message", message.trim())
        }
        writableDatabase.update("loans", v, "id = ?", arrayOf(id.toString()))
    }

    fun countLateReminder(loanId: Long) {
        writableDatabase.execSQL("UPDATE loans SET overdue_sent = overdue_sent + 1 WHERE id = ?", arrayOf<Any>(loanId))
    }

    fun getLoan(id: Long): Loan? =
        readableDatabase.rawQuery("SELECT * FROM loans WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) c.toLoan() else null }

    /** Open loans first (earliest due first), then paid ones. [kind] null = lent and borrowed. */
    fun listLoans(kind: String? = null): List<Loan> =
        readableDatabase.rawQuery(
            "SELECT * FROM loans ${if (kind == null) "" else "WHERE kind = ?"} ORDER BY (paid >= amount - 0.005), due_day",
            if (kind == null) null else arrayOf(kind),
        ).use { c -> buildList { while (c.moveToNext()) add(c.toLoan()) } }

    /** The open loan of [kind] with this phone number, earliest due first. */
    fun findOpenLoanByPhone(phone: String, kind: String = Loan.LENT): Loan? =
        readableDatabase.rawQuery(
            "SELECT * FROM loans WHERE phone = ? AND kind = ? AND paid < amount - 0.005 ORDER BY due_day LIMIT 1",
            arrayOf(phone, kind),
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
            if (txnId != null) {
                db.execSQL("UPDATE txns SET loan_id = ?, category = 'loan' WHERE id = ?", arrayOf<Any>(loanId, txnId))
            }
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun listRepayments(loanId: Long): List<Repayment> =
        readableDatabase.rawQuery("SELECT * FROM repayments WHERE loan_id = ? ORDER BY ts DESC", arrayOf(loanId.toString()))
            .use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        Repayment(c.long("id"), c.long("loan_id"), c.dbl("amount"), c.long("ts"), c.optLong("txn_id") != null)
                    )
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
        db.beginTransaction()
        try {
            db.delete("repayments", "loan_id = ?", arrayOf(loanId.toString()))
            db.delete("reminder_log", "loan_id = ?", arrayOf(loanId.toString()))
            db.execSQL("UPDATE txns SET loan_id = NULL WHERE loan_id = ?", arrayOf<Any>(loanId))
            db.delete("loans", "id = ?", arrayOf(loanId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------- sadaqah (private) ----------

    fun addSadaqah(amount: Double, kind: String, recipient: String, reason: String, status: String, ts: Long, accountId: Long?): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val v = ContentValues().apply {
                put("amount", amount); put("kind", kind); put("recipient", recipient.trim()); put("reason", reason.trim())
                put("status", status); put("intended_ts", ts); put("created_ts", System.currentTimeMillis())
                if (status == Sadaqah.GIVEN) { put("given_ts", ts); put("account_id", accountId) }
            }
            val id = db.insert("sadaqah", null, v)
            if (status == Sadaqah.GIVEN && accountId != null) linkSadaqahTxn(id, amount, ts, accountId)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    /** Edits an entry; its account transaction (if any) is replaced to match. */
    fun updateSadaqah(id: Long, amount: Double, kind: String, recipient: String, reason: String, status: String, ts: Long, accountId: Long?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            dropSadaqahTxn(id)
            val v = ContentValues().apply {
                put("amount", amount); put("kind", kind); put("recipient", recipient.trim()); put("reason", reason.trim())
                put("status", status)
                if (status == Sadaqah.GIVEN) { put("given_ts", ts); put("account_id", accountId) }
                else { put("intended_ts", ts); putNull("given_ts"); putNull("account_id") }
            }
            db.update("sadaqah", v, "id = ?", arrayOf(id.toString()))
            if (status == Sadaqah.GIVEN && accountId != null) linkSadaqahTxn(id, amount, ts, accountId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markSadaqahGiven(id: Long, ts: Long, accountId: Long?) {
        val s = getSadaqah(id) ?: return
        updateSadaqah(id, s.amount, s.kind, s.recipient, s.reason, Sadaqah.GIVEN, ts, accountId)
    }

    fun deleteSadaqah(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            dropSadaqahTxn(id)
            db.delete("sadaqah", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getSadaqah(id: Long): Sadaqah? =
        readableDatabase.rawQuery("SELECT * FROM sadaqah WHERE id = ?", arrayOf(id.toString()))
            .use { c -> if (c.moveToFirst()) c.toSadaqah() else null }

    /** Intended first (oldest first), then given (newest first). */
    fun listSadaqah(): List<Sadaqah> =
        readableDatabase.rawQuery(
            "SELECT * FROM sadaqah ORDER BY (status = 'given'), CASE WHEN status = 'given' THEN -given_ts ELSE intended_ts END", null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.toSadaqah()) } }

    /** The account's balance drops; the transaction only says "sadaqah" (no name, no reason). */
    private fun linkSadaqahTxn(sadaqahId: Long, amount: Double, ts: Long, accountId: Long) {
        val source = getAccount(accountId)?.source ?: return
        val txn = insertManualTxn(source, TxnType.PAYMENT, amount, null, "", "sadaqah", ts, accountId = accountId)
        writableDatabase.execSQL("UPDATE sadaqah SET txn_id = ? WHERE id = ?", arrayOf<Any>(txn, sadaqahId))
    }

    private fun dropSadaqahTxn(sadaqahId: Long) {
        val txn = getSadaqah(sadaqahId)?.txnId ?: return
        writableDatabase.delete("txns", "id = ? AND sender = ?", arrayOf(txn.toString(), MANUAL_SENDER))
        writableDatabase.execSQL("UPDATE sadaqah SET txn_id = NULL WHERE id = ?", arrayOf<Any>(sadaqahId))
    }

    // ---------- reminder log ----------

    /** Writes a reminder_log row and returns its id (used to record sent/delivered status later). */
    fun logReminder(loanId: Long, channel: String, status: String, message: String): Long {
        val v = ContentValues().apply {
            put("loan_id", loanId); put("ts", System.currentTimeMillis()); put("channel", channel)
            put("ok", if (status == STATUS_FAILED) 0 else 1); put("status", status); put("message", message)
        }
        return writableDatabase.insert("reminder_log", null, v)
    }

    /** Moves a reminder forward (sending → sent → delivered); failed always wins. */
    fun updateReminderStatus(id: Long, status: String) {
        writableDatabase.execSQL(
            """UPDATE reminder_log SET status = ?, ok = ? WHERE id = ? AND
               (CASE status WHEN 'sending' THEN 0 WHEN 'sent' THEN 1 WHEN 'delivered' THEN 2 ELSE 3 END) < ?""",
            arrayOf<Any>(status, if (status == STATUS_FAILED) 0 else 1, id, rank(status)),
        )
    }

    fun listReminderLog(loanId: Long): List<ReminderEntry> =
        readableDatabase.rawQuery("SELECT * FROM reminder_log WHERE loan_id = ? ORDER BY ts DESC", arrayOf(loanId.toString()))
            .use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        ReminderEntry(c.long("id"), c.long("loan_id"), c.long("ts"), c.str("channel"), c.str("status"), c.str("message"))
                    )
                }
            }

    // ---------- helpers ----------

    internal fun msgKey(sender: String, body: String) = sender.trim().uppercase() + "|" + body.trim()

    private fun Cursor.toTxn() = Txn(
        id = long("id"), source = str("source"), type = str("type"),
        direction = int("direction"), amount = dbl("amount"), fee = dbl("fee"),
        balance = optDbl("balance"), counterparty = optStr("counterparty"),
        trxId = optStr("trx_id"), sender = str("sender"), body = str("body"), ts = long("ts"),
        loanId = optLong("loan_id"), category = optStr("category"), note = str("note"),
        accountId = optLong("account_id"),
    )

    private fun Cursor.toAccount() = Account(
        id = long("id"), name = str("name"), kind = str("kind"), number = str("number"), source = str("source"),
        opening = dbl("opening"), openingTs = long("opening_ts"), note = str("note"),
        hidden = int("hidden") == 1, createdTs = long("created_ts"), forDebts = int("for_debts") == 1,
    )

    private fun Cursor.toSadaqah() = Sadaqah(
        id = long("id"), amount = dbl("amount"), kind = str("kind"), recipient = str("recipient"), reason = str("reason"),
        status = str("status"), intendedTs = long("intended_ts"), givenTs = optLong("given_ts"),
        accountId = optLong("account_id"), txnId = optLong("txn_id"), createdTs = long("created_ts"),
    )

    private fun Cursor.toLoan() = Loan(
        id = long("id"), name = str("name"), phone = str("phone"), email = str("email"),
        amount = dbl("amount"), paid = dbl("paid"), dueDay = long("due_day"), note = str("note"),
        remindersOn = int("reminders_on") == 1, lastReminderDay = optLong("last_reminder_day"),
        createdTs = long("created_ts"),
        dueMinutes = optLong("due_minutes")?.toInt(),
        plan = ReminderPlan(
            minutes = optLong("remind_minutes")?.toInt(), beforeDays = int("before_days"),
            everyDays = int("every_days"), maxLate = int("max_late"),
        ),
        overdueSent = int("overdue_sent"),
        message = str("message"),
        kind = str("kind").ifBlank { Loan.LENT },
        selfRemind = int("self_remind") == 1,
        snoozeUntil = optLong("snooze_until"),
        lastNoticeDay = optLong("last_notice_day"),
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
        private const val VERSION = 6
        const val MANUAL_SENDER = "manual"

        const val STATUS_SENDING = "sending"
        const val STATUS_SENT = "sent"
        const val STATUS_DELIVERED = "delivered"
        const val STATUS_FAILED = "failed"

        private fun rank(status: String) = when (status) {
            STATUS_SENDING -> 0; STATUS_SENT -> 1; STATUS_DELIVERED -> 2; else -> 3
        }

        @Volatile private var instance: Db? = null

        fun get(ctx: Context): Db =
            instance ?: synchronized(this) { instance ?: Db(ctx.applicationContext).also { instance = it } }
    }
}
