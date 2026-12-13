package com.moneymanager.app.util

import kotlin.math.abs

/** One transaction as the balance check sees it. */
data class BalPoint(
    val id: Long,
    val source: String,
    val direction: Int,
    val amount: Double,
    val fee: Double,
    val balance: Double?,
    val ts: Long,
)

/** Between [afterId] and [beforeId] the balance did not add up: an SMS is probably missing. */
data class BalanceGap(
    val source: String,
    val afterId: Long,
    val beforeId: Long,
    val expected: Double,
    val actual: Double,
    val ts: Long,
) {
    val difference: Double get() = actual - expected
}

/**
 * Compares the balance printed in each SMS with the balance expected from the previous SMS
 * of the same wallet/bank. Pure Kotlin, unit-tested.
 */
object BalanceCheck {
    fun findGaps(points: List<BalPoint>, tolerance: Double = 1.0): List<BalanceGap> {
        val gaps = mutableListOf<BalanceGap>()
        for ((source, list) in points.groupBy { it.source }) {
            var running: Double? = null
            var lastId = -1L
            for (p in list.sortedWith(compareBy({ it.ts }, { it.id }))) {
                running = running?.let {
                    if (p.direction > 0) it + p.amount else it - p.amount - p.fee
                }
                val bal = p.balance ?: continue
                val expected = running
                if (expected != null && abs(expected - bal) > tolerance) {
                    gaps += BalanceGap(source, lastId, p.id, expected, bal, p.ts)
                }
                running = bal
                lastId = p.id
            }
        }
        return gaps.sortedByDescending { it.ts }
    }
}
