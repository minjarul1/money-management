package com.moneymanager.app.util

import com.moneymanager.app.sms.Banks

/**
 * Account rules, pure Kotlin so they are unit-tested (AccountMathTest).
 *
 * Balance: start from the newest "anchor" — either the balance you typed in (at the time you typed it)
 * or the balance printed in the newest SMS — then add every transaction after it. So a bank SMS that
 * says "Avl Bal 12,000" corrects any drift, and cash or hand-entered spending still moves the balance.
 */
object AccountMath {

    /** One transaction of an account, as far as the balance is concerned. */
    data class Move(val ts: Long, val direction: Int, val amount: Double, val fee: Double, val smsBalance: Double?)

    fun balance(opening: Double, openingTs: Long, moves: List<Move>): Double {
        var anchor = opening
        var anchorTs = openingTs
        var anchorIdx = -1
        val sorted = moves.sortedBy { it.ts }
        sorted.forEachIndexed { i, m ->
            if (m.smsBalance != null && m.ts >= anchorTs) { anchor = m.smsBalance; anchorTs = m.ts; anchorIdx = i }
        }
        var total = anchor
        sorted.forEachIndexed { i, m ->
            val after = if (anchorIdx >= 0) i > anchorIdx else m.ts >= anchorTs
            if (after) total += if (m.direction > 0) m.amount else -(m.amount + m.fee)
        }
        return total
    }

    /** An account as far as matching SMS is concerned. */
    data class Matchable(val id: Long, val source: String, val number: String)

    /**
     * Which account an SMS from [source] belongs to. Accounts with the same source are told apart by the
     * last 4 digits of their number appearing in the message (banks write "A/C ***1234").
     * Returns null when no account has this source (a new one is then created).
     */
    fun match(source: String, body: String, accounts: List<Matchable>): Long? {
        val bank = Banks.find(source)
        val same = accounts.filter {
            it.source.equals(source, ignoreCase = true) || (bank != null && !bank.wallet && Banks.find(it.source) == bank)
        }
        if (same.isEmpty()) return null
        val byNumber = same.firstOrNull { a -> lastDigits(a.number)?.let { it in body } == true }
        return (byNumber ?: same.firstOrNull { lastDigits(it.number) == null } ?: same.first()).id
    }

    fun lastDigits(number: String): String? = number.filter { it.isDigit() }.takeLast(4).takeIf { it.length == 4 }

    /** A friendly first name for an account made from an SMS sender ("BRACBANK" stays as it is). */
    fun displayName(source: String): String = if (source == "Bank") "Bank" else source

    /** Kind of account for an SMS source: bkash, nagad, rocket, upay, cash, or bank. */
    fun kindOf(source: String): String = when (source.lowercase()) {
        "bkash" -> "bkash"
        "nagad" -> "nagad"
        "rocket" -> "rocket"
        "upay" -> "upay"
        "cash" -> "cash"
        else -> "bank"
    }
}
