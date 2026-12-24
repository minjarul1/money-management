package com.moneymanager.app.util

import com.moneymanager.app.sms.TxnType

/**
 * Spending/income categories. Stored in the DB by key; shown with the labels in
 * `R.array.category_labels` (same order as [KEYS]). Pure Kotlin, unit-tested.
 */
object Categories {
    val KEYS = listOf(
        "food", "shopping", "bills", "recharge", "transport", "family",
        "salary", "loan", "cash", "transfer", "health", "education", "sadaqah", "other",
    )

    /** Best guess from the transaction type and the SMS text, used until the person picks one. */
    fun guess(type: TxnType, body: String = ""): String {
        val lower = body.lowercase()
        return when {
            "salary" in lower -> "salary"
            type == TxnType.RECHARGE -> "recharge"
            type == TxnType.BILL -> "bills"
            type == TxnType.CASH_OUT || type == TxnType.CASH_IN -> "cash"
            type == TxnType.SEND || type == TxnType.RECEIVED || type == TxnType.ADD_MONEY -> "transfer"
            type == TxnType.PAYMENT -> "shopping"
            else -> "other"
        }
    }

    fun indexOf(key: String?): Int = KEYS.indexOf(key).takeIf { it >= 0 } ?: KEYS.lastIndex
}
