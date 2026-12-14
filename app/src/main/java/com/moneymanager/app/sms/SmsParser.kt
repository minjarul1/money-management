package com.moneymanager.app.sms

/**
 * Turns bKash / Nagad / Rocket / bank SMS into transactions.
 * Pure Kotlin (no Android imports) so it can be unit-tested. See docs/sms-formats.md.
 */
enum class TxnType(val direction: Int, val label: String) {
    RECEIVED(1, "Received"),
    CASH_IN(1, "Cash in"),
    ADD_MONEY(1, "Add money"),
    CREDIT(1, "Credit"),
    SEND(-1, "Send money"),
    CASH_OUT(-1, "Cash out"),
    PAYMENT(-1, "Payment"),
    RECHARGE(-1, "Recharge"),
    BILL(-1, "Bill"),
    DEBIT(-1, "Debit"),
}

data class ParsedTxn(
    val source: String,
    val type: TxnType,
    val amount: Double,
    val fee: Double,
    val balance: Double?,
    val counterparty: String?,
    val trxId: String?,
)

object SmsParser {
    private val IC = setOf(RegexOption.IGNORE_CASE)
    private const val NUM = """([0-9][0-9,]*(?:\.[0-9]+)?)"""

    private val AMOUNT = Regex("""(?:Tk\.?|BDT|Taka|৳)\s*$NUM""", IC)
    /** "5,000.00 BDT" (amount first), used when no amount follows a currency word. */
    private val AMOUNT_AFTER = Regex("""(?<![\d.,])$NUM\s*(?:Tk|BDT|Taka|৳)\b""", IC)
    /** "Amount: 500", or a labelled line like "Received: 50.00" (CellFin) - the colon is required there. */
    private val AMOUNT_LABEL = Regex(
        """(?:Amount\s*:?|(?:Received|Sent|Paid|Deposited|Credited|Debited|Withdrawn|Transferred)\s*:)\s*$NUM""", IC)
    /** "From: 20501234567890" - the other side of the transfer, when the message labels it. */
    private val FROM_LABEL = Regex("""\bFrom\s*:\s*\+?([0-9]{6,})""", IC)
    private val FEE = Regex("""\b(?:Fee|Charge)\s*:?\s*(?:Tk\.?|BDT|৳)?\s*$NUM""", IC)
    private val BALANCE = Regex(
        """(?:Balance|Avl\.?\s*Bal\.?|Available\s+Bal(?:ance)?|Current\s+Bal(?:ance)?|\bBal\.?)\s*(?:is)?\s*:?\s*(?:Tk\.?|BDT|৳)?\s*$NUM""",
        IC,
    )
    private val TRX = Regex("""(?:TrxID|TxnID|Trx\s*ID|Txn\s*ID|Transaction\s*ID)\s*:?\s*([A-Za-z0-9]{6,})""", IC)
    private val PHONE = Regex("""(?<!\d)(?:\+?88)?(01[3-9]\d{8})(?!\d)""")
    private val ACCOUNT = Regex("""A/?C\s*(?:No\.?)?\s*:?\s*([*Xx0-9]{4,})""", IC)
    private val BANK_WORDS = Regex("""\bA/?C\b[\s\S]*\b(debited|credited)\b|\b(debited|credited)\b[\s\S]*\bA/?C\b""", IC)

    /** Substrings of sender IDs that belong to banks (sender is upper-cased, letters/digits only). */
    private val BANK_SENDERS = listOf("BANK", "DBBL", "IBBL", "EBL", "MTB", "UCB", "SCB", "HSBC", "FSIBL", "SIBL", "NEXUSPAY", "CITYTOUCH")

    private val NOISE = listOf(
        "otp", "verification code", "one time password", "one-time password",
        "failed", "unsuccessful", "declined", "insufficient",
    )

    /** Promotions ("get cashback up to Tk 500"): ignored only when there is no balance or TrxID, since
     *  real receipts sometimes end with an ad line. */
    private val PROMO = listOf("cashback", "offer", "discount", "apply now", "eligible", "chance to win")

    /** Keyword → type. Order matters: the first match wins. */
    private val TYPE_RULES = listOf(
        "cash out" to TxnType.CASH_OUT, "cashout" to TxnType.CASH_OUT,
        "cash in" to TxnType.CASH_IN, "cashin" to TxnType.CASH_IN,
        "send money" to TxnType.SEND, "money sent" to TxnType.SEND, "sent tk" to TxnType.SEND, "sent bdt" to TxnType.SEND,
        "bill pay" to TxnType.BILL, "pay bill" to TxnType.BILL, "bill payment" to TxnType.BILL,
        "recharge" to TxnType.RECHARGE, "top-up" to TxnType.RECHARGE, "topup" to TxnType.RECHARGE,
        "received" to TxnType.RECEIVED,
        "payment" to TxnType.PAYMENT,
        "add money" to TxnType.ADD_MONEY, "added" to TxnType.ADD_MONEY,
        "debited" to TxnType.DEBIT, "withdraw" to TxnType.DEBIT, "purchase" to TxnType.DEBIT,
        "credited" to TxnType.CREDIT, "deposit" to TxnType.CREDIT,
        "remittance" to TxnType.CREDIT, "fund in" to TxnType.CREDIT,
        "withdrawn" to TxnType.DEBIT, "transferred to" to TxnType.DEBIT, "fund transfer" to TxnType.DEBIT,
        // last resort: the bare words
        "credit" to TxnType.CREDIT, "debit" to TxnType.DEBIT,
    )

    /**
     * Which wallet/bank sent this, or null if the sender is not trusted.
     * Ordinary phone numbers are never trusted (anti-spoofing).
     */
    fun sourceOf(rawSender: String, body: String, trusted: Map<String, String> = emptyMap()): String? {
        // A payment app's notification is saved as "bKash app": the app is the sender.
        val sender = AppNotices.plain(rawSender)
        // Senders the person chose to track (may be a number; they were warned about spoofing).
        // Saved under the name they gave, so a bank that uses several numbers stays one source.
        trusted[Banks.key(sender)]?.let { name -> return trustedSource(name, body) }
        val s = sender.uppercase().filter { it.isLetterOrDigit() }
        return when {
            "BKASH" in s -> "bKash"
            "NAGAD" in s -> "Nagad"
            "ROCKET" in s || s == "16216" -> "Rocket"
            "UPAY" in s -> "Upay"
            s.none { it.isDigit() } && (Banks.find(sender) != null || BANK_SENDERS.any { it in s }) -> sender.trim()
            s.isNotEmpty() && s.none { it.isDigit() } && BANK_WORDS.containsMatchIn(body) -> sender.trim()
            else -> null
        }
    }

    fun isNoise(body: String): Boolean {
        val lower = body.lowercase()
        if (NOISE.any { it in lower }) return true
        return PROMO.any { it in lower } && !BALANCE.containsMatchIn(body) && !TRX.containsMatchIn(body)
    }

    /** Has a TrxID, a balance or a money word: a receipt rather than an advert (used for app notifications). */
    fun looksLikeReceipt(body: String): Boolean {
        val lower = body.lowercase()
        return TRX.containsMatchIn(body) || BALANCE.containsMatchIn(body) || TYPE_RULES.any { it.first in lower }
    }

    fun hasAmount(body: String): Boolean =
        AMOUNT.containsMatchIn(body) || AMOUNT_LABEL.containsMatchIn(body) || AMOUNT_AFTER.containsMatchIn(body)

    fun parse(sender: String, body: String, trusted: Map<String, String> = emptyMap()): ParsedTxn? {
        val source = sourceOf(sender, body, trusted) ?: return null
        if (isNoise(body)) return null
        val lower = body.lowercase()
        val type = TYPE_RULES.firstOrNull { it.first in lower }?.second ?: return null
        val amount = mainAmount(body) ?: return null
        if (amount <= 0.0) return null
        val fee = FEE.find(body)?.let { num(it.groupValues[1]) } ?: 0.0
        val balance = BALANCE.find(body)?.let { num(it.groupValues[1]) }
        val trxId = TRX.find(body)?.groupValues?.get(1)?.uppercase()
        val counterparty = FROM_LABEL.find(body)?.groupValues?.get(1)?.let { PHONE.find(it)?.groupValues?.get(1) ?: it }
            ?: PHONE.find(body)?.groupValues?.get(1)
            ?: ACCOUNT.find(body)?.groupValues?.get(1)
        return ParsedTxn(source, type, amount, fee, balance, counterparty, trxId)
    }

    /**
     * The source for a message from a tracked sender saved as [name]. One bank number can send two kinds
     * of message (Islami Bank's sends CellFin wallet receipts and ATM/account credits), and each kind
     * belongs in its own account, whichever of the two names the number was tracked under:
     * a wallet header ("CellFin" alone on the first line) → the wallet; a number tracked as a wallet but
     * sending a message that names the wallet's bank ("... Islami Bank Help") → the bank.
     */
    fun trustedSource(name: String, body: String): String {
        walletHeader(body)?.let { return it }
        val tracked = Banks.find(name)
        if (tracked != null && tracked.wallet && tracked.owner != null &&
            !body.contains(tracked.name, ignoreCase = true) && Banks.findInText(body)?.name == tracked.owner
        ) return tracked.owner
        return name
    }

    /**
     * A wallet named alone on the first line ("CellFin\nReceived: 50.00"): one bank number can send both
     * its own messages and its wallet's, and the wallet's money belongs in the wallet's account.
     */
    fun walletHeader(body: String): String? {
        val first = body.trim().lineSequence().firstOrNull()?.trim() ?: return null
        if (first.length > 20) return null
        return Banks.find(first)?.takeIf { it.wallet }?.name
    }

    /** The main amount of any money SMS (used to prefill a Review item), or null. */
    fun firstAmount(body: String): Double? = mainAmount(body)

    /** First Bangladeshi mobile number in the text, as 01XXXXXXXXX. */
    fun firstPhone(text: String): String? = PHONE.find(text)?.groupValues?.get(1)

    /** First amount that is not a fee or a balance. */
    private fun mainAmount(body: String): Double? {
        for (m in AMOUNT.findAll(body)) {
            val before = body.substring(maxOf(0, m.range.first - 20), m.range.first).lowercase()
            if ("fee" in before || "bal" in before || "charge" in before && "recharge" !in before || "vat" in before) continue
            return num(m.groupValues[1])
        }
        return AMOUNT_LABEL.find(body)?.let { num(it.groupValues[1]) }
            ?: AMOUNT_AFTER.findAll(body).firstOrNull { m ->
                val before = body.substring(maxOf(0, m.range.first - 20), m.range.first).lowercase()
                "bal" !in before && "fee" !in before
            }?.let { num(it.groupValues[1]) }
    }

    private fun num(s: String): Double? = s.replace(",", "").trimEnd('.').toDoubleOrNull()

    /** 01XXXXXXXXX form, or the cleaned input if it is not a Bangladeshi mobile number. */
    fun normalizePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        val local = if (digits.startsWith("880")) digits.substring(2) else digits
        return if (local.length == 11 && local.startsWith("01")) local else raw.trim()
    }
}
