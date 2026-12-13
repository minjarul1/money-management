package com.moneymanager.app.util

import com.moneymanager.app.sms.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UtilTest {

    private fun p(id: Long, dir: Int, amount: Double, fee: Double, bal: Double?, source: String = "bKash") =
        BalPoint(id, source, dir, amount, fee, bal, ts = id * 1000)

    @Test fun balancesThatAddUpHaveNoGaps() {
        val pts = listOf(
            p(1, 1, 500.0, 0.0, 1250.50),
            p(2, -1, 300.0, 5.0, 945.50),
            p(3, -1, 100.0, 0.0, null),
            p(4, 1, 54.50, 0.0, 900.0),
        )
        assertTrue(BalanceCheck.findGaps(pts).isEmpty())
    }

    @Test fun missingSmsIsFlagged() {
        val pts = listOf(p(1, 1, 500.0, 0.0, 1000.0), p(2, -1, 100.0, 0.0, 400.0))
        val gaps = BalanceCheck.findGaps(pts)
        assertEquals(1, gaps.size)
        assertEquals(900.0, gaps[0].expected, 0.001)
        assertEquals(-500.0, gaps[0].difference, 0.001)
        assertEquals(1L, gaps[0].afterId)
    }

    @Test fun sourcesAreCheckedSeparately() {
        val pts = listOf(p(1, 1, 500.0, 0.0, 1000.0), p(2, 1, 50.0, 0.0, 50.0, source = "Nagad"))
        assertTrue(BalanceCheck.findGaps(pts).isEmpty())
    }

    @Test fun categoryGuesses() {
        assertEquals("recharge", Categories.guess(TxnType.RECHARGE))
        assertEquals("cash", Categories.guess(TxnType.CASH_OUT))
        assertEquals("salary", Categories.guess(TxnType.CREDIT, "Your A/C credited with salary"))
        assertEquals(Categories.KEYS.lastIndex, Categories.indexOf("nope"))
    }

    @Test fun formatting() {
        assertEquals("12,450", 12450.0.tkShort())
        assertEquals("12.50", 12.5.tkShort())
        assertEquals("RU", initials("rahim uddin khan"))
    }
}
