package com.moneymanager.app.util

import com.moneymanager.app.util.DebtCheck.Debt
import com.moneymanager.app.util.DebtCheck.Fund
import org.junit.Assert.assertEquals
import org.junit.Test

class DebtCheckTest {

    private fun debt(id: Long, remaining: Double, dueDay: Long = 100, snoozeUntil: Long? = null, lastNoticeDay: Long? = null, selfRemind: Boolean = true) =
        Debt(id, remaining, dueDay, snoozeUntil, lastNoticeDay, selfRemind)

    @Test fun countsOnlyChosenAccounts() {
        val funds = listOf(Fund(3000.0, forDebts = true, hidden = false), Fund(9000.0, forDebts = false, hidden = false), Fund(500.0, forDebts = true, hidden = true))
        assertEquals(3000.0, DebtCheck.available(funds, cushion = 0.0), 0.001)
    }

    @Test fun ignoresAccountsNotForDebts() {
        val funds = listOf(Fund(100.0, true, false), Fund(50_000.0, false, false))
        val avail = DebtCheck.available(funds, 0.0)
        assertEquals(emptyList<Long>(), DebtCheck.affordable(listOf(debt(1, 5000.0)), avail, today = 50, now = 0))
    }

    @Test fun cushionAboveBalanceMeansNothing() {
        val avail = DebtCheck.available(listOf(Fund(1000.0, true, false)), cushion = 2000.0)
        assertEquals(0.0, avail, 0.001)
        assertEquals(emptyList<Long>(), DebtCheck.affordable(listOf(debt(1, 10.0)), avail, 50, 0))
    }

    @Test fun negativeBalanceCountsAgainst() {
        val avail = DebtCheck.available(listOf(Fund(6000.0, true, false), Fund(-2000.0, true, false)), 0.0)
        assertEquals(4000.0, avail, 0.001)
    }

    @Test fun greedySoonestFirst() {
        val debts = listOf(debt(1, 5000.0, dueDay = 10), debt(2, 4000.0, dueDay = 5))
        assertEquals(listOf(2L), DebtCheck.affordable(debts, 7000.0, today = 1, now = 0))
    }

    @Test fun bothWhenEnough() {
        val debts = listOf(debt(1, 5000.0, dueDay = 10), debt(2, 4000.0, dueDay = 5))
        assertEquals(listOf(2L, 1L), DebtCheck.affordable(debts, 9000.0, 1, 0))
    }

    @Test fun snoozedAndNoticedTodaySkipped() {
        val debts = listOf(
            debt(1, 100.0, snoozeUntil = 5_000), // snoozed until later than now
            debt(2, 100.0, lastNoticeDay = 20),  // already told today
            debt(3, 100.0, selfRemind = false),
            debt(4, 0.0),                        // paid
            debt(5, 100.0, snoozeUntil = 500),   // snooze over
        )
        assertEquals(listOf(5L), DebtCheck.affordable(debts, 10_000.0, today = 20, now = 1_000))
    }

    @Test fun skippedDebtsDoNotUseMoney() {
        val debts = listOf(debt(1, 900.0, dueDay = 1, snoozeUntil = 9_999), debt(2, 900.0, dueDay = 2))
        assertEquals(listOf(2L), DebtCheck.affordable(debts, 1000.0, 20, 1_000))
    }

    @Test fun noDueDateGoesLast() {
        val debts = listOf(debt(1, 600.0, dueDay = com.moneymanager.app.data.Loan.NO_DUE_DAY), debt(2, 600.0, dueDay = 30))
        assertEquals(listOf(2L), DebtCheck.affordable(debts, 1000.0, 1, 0))
    }
}
