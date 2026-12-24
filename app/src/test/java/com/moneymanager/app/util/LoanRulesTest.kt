package com.moneymanager.app.util

import com.moneymanager.app.data.Loan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoanRulesTest {

    private fun loan(
        id: Long, kind: String = Loan.LENT, phone: String = "01711000000", remindersOn: Boolean = true,
        amount: Double = 1000.0, paid: Double = 0.0,
    ) = Loan(
        id = id, name = "P$id", phone = phone, email = "", amount = amount, paid = paid, dueDay = 100, note = "",
        remindersOn = remindersOn, lastReminderDay = null, createdTs = 0, kind = kind,
    )

    @Test fun borrowedNeverGetsSms() {
        val lent = loan(1, kind = Loan.LENT, phone = "01711000000", remindersOn = true)
        val borrowed = loan(2, kind = Loan.BORROWED, phone = "01711000001", remindersOn = true)
        assertEquals(listOf(1L), LoanRules.smsTargets(listOf(lent, borrowed)).map { it.id })
    }

    @Test fun smsOnlyForOpenLentWithPhoneAndRemindersOn() {
        val off = loan(1, remindersOn = false)
        val noPhone = loan(2, phone = "")
        val paid = loan(3, paid = 1000.0)
        val ok = loan(4)
        assertEquals(listOf(4L), LoanRules.smsTargets(listOf(off, noPhone, paid, ok)).map { it.id })
    }

    @Test fun incomingMoneyMatchesOnlyLent() {
        val b = loan(2, kind = Loan.BORROWED, phone = "01711000001")
        assertNull(LoanRules.incomingMatch(listOf(b), "01711000001"))
        val l = loan(3, kind = Loan.LENT, phone = "01711000001")
        assertEquals(3L, LoanRules.incomingMatch(listOf(b, l), "01711000001")?.id)
    }

    @Test fun outgoingMoneyMatchesOnlyOpenBorrowed() {
        val b = loan(2, kind = Loan.BORROWED, phone = "01711000001")
        val paid = loan(3, kind = Loan.BORROWED, phone = "01711000002", paid = 500.0, amount = 500.0)
        val lent = loan(4, kind = Loan.LENT, phone = "01711000003")
        assertEquals(2L, LoanRules.outgoingMatch(listOf(b, paid, lent), "01711000001")?.id)
        assertNull(LoanRules.outgoingMatch(listOf(b, paid, lent), "01711000002"))
        assertNull(LoanRules.outgoingMatch(listOf(b, paid, lent), "01711000003"))
    }
}
