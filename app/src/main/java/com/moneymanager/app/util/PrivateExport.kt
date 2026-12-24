package com.moneymanager.app.util

/**
 * What a non-private export (Online sync, auto-backup) leaves out so sadaqah stays on the phone
 * (pure, unit-tested). Only the transactions made by sadaqah entries are dropped; an ordinary SMS
 * transaction the person tagged "sadaqah" is still kept (so nothing is lost on restore), but the
 * category is written as "other", and learned "→ sadaqah" rules are not sent.
 */
object PrivateExport {
    const val CATEGORY = "sadaqah"

    fun keepTxn(id: Long, sadaqahTxnIds: Set<Long>): Boolean = id !in sadaqahTxnIds

    fun publicCategory(category: String?): String? = if (category == CATEGORY) "other" else category

    fun keepRule(category: String): Boolean = category != CATEGORY
}
