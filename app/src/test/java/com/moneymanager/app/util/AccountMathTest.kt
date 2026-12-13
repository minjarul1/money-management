package com.moneymanager.app.util

import com.moneymanager.app.util.AccountMath.Matchable
import com.moneymanager.app.util.AccountMath.Move
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountMathTest {

    @Test fun openingPlusMovesAfterIt() {
        val moves = listOf(
            Move(ts = 50, direction = 1, amount = 999.0, fee = 0.0, smsBalance = null), // before the opening: ignored
            Move(ts = 200, direction = 1, amount = 500.0, fee = 0.0, smsBalance = null),
            Move(ts = 300, direction = -1, amount = 100.0, fee = 5.0, smsBalance = null),
        )
        assertEquals(1395.0, AccountMath.balance(opening = 1000.0, openingTs = 100, moves = moves), 0.001)
    }

    @Test fun newestSmsBalanceWins() {
        val moves = listOf(
            Move(200, -1, 100.0, 0.0, null),
            Move(300, -1, 300.0, 5.0, 4000.0), // bank says 4000 after this one
            Move(400, -1, 50.0, 0.0, null),    // hand-entered cash after it
        )
        assertEquals(3950.0, AccountMath.balance(1000.0, 100, moves), 0.001)
    }

    @Test fun typedBalanceNewerThanSmsWins() {
        val moves = listOf(Move(200, -1, 300.0, 0.0, 4000.0), Move(600, 1, 20.0, 0.0, null))
        assertEquals(2520.0, AccountMath.balance(2500.0, 500, moves), 0.001)
    }

    @Test fun noMovesIsOpening() = assertEquals(750.0, AccountMath.balance(750.0, 0, emptyList()), 0.001)

    @Test fun matchesBySourceThenLastDigits() {
        val accounts = listOf(
            Matchable(1, "DBBL", "1101234567890"),
            Matchable(2, "DBBL", "***9876"),
            Matchable(3, "bKash", ""),
        )
        assertEquals(2L, AccountMath.match("DBBL", "Your A/C ***9876 debited BDT 500", accounts))
        assertEquals(1L, AccountMath.match("DBBL", "A/C 1101****7890 credited BDT 900", accounts))
        assertEquals(1L, AccountMath.match("DBBL", "Card purchase BDT 90", accounts)) // no number: first one
        assertEquals(3L, AccountMath.match("BKASH", "You have received Tk 500", accounts))
        assertNull(AccountMath.match("Nagad", "Money received", accounts))
    }

    @Test fun kinds() {
        assertEquals("bkash", AccountMath.kindOf("bKash"))
        assertEquals("bank", AccountMath.kindOf("BRAC BANK"))
    }

    @Test fun sameBankWithDifferentSenderName() {
        val accounts = listOf(Matchable(7, "IBBL", "2050001234"))
        assertEquals(7L, AccountMath.match("IslamiBank", "A/C ***1234 credited BDT 900", accounts))
    }
}
