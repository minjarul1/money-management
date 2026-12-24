package com.moneymanager.app.util

/**
 * "Can I pay back what I borrowed?" (pure, unit-tested). Only accounts marked "Use for paying back
 * debts" count, minus the amount the person keeps for themselves (the cushion).
 */
object DebtCheck {

    data class Fund(val balance: Double, val forDebts: Boolean, val hidden: Boolean)

    data class Debt(
        val id: Long, val remaining: Double, val dueDay: Long,
        val snoozeUntil: Long?, val lastNoticeDay: Long?, val selfRemind: Boolean,
    )

    /** Money free for debts: chosen, visible accounts minus [cushion]; never below zero. */
    fun available(funds: List<Fund>, cushion: Double): Double =
        (funds.filter { it.forDebts && !it.hidden }.sumOf { it.balance } - cushion).coerceAtLeast(0.0)

    /**
     * Debts that [available] can pay now, soonest due first. Money given to one is not promised to the
     * next. Skips debts with reminders off, snoozed ("Later") until after [now], already noticed [today],
     * or already paid.
     */
    fun affordable(debts: List<Debt>, available: Double, today: Long, now: Long): List<Long> {
        var left = available
        val out = mutableListOf<Long>()
        for (d in debts.sortedBy { it.dueDay }) {
            if (!d.selfRemind || d.remaining < 0.01) continue
            if (d.snoozeUntil != null && d.snoozeUntil > now) continue
            if (d.lastNoticeDay == today) continue
            if (d.remaining <= left + 0.005) {
                out += d.id
                left -= d.remaining
            }
        }
        return out
    }
}
