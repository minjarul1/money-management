package com.moneymanager.app.util

import com.moneymanager.app.data.Loan

/**
 * Which loans get what (pure, unit-tested). Money *lent* gets SMS reminders and "mark repayment" when
 * the person sends money; money *borrowed* never sends anything to the lender: it is matched only when
 * I send money to them.
 */
object LoanRules {

    /** Loans that may get an automatic SMS reminder: lent, open, reminders on, a phone number. */
    fun smsTargets(loans: List<Loan>): List<Loan> =
        loans.filter { it.kind == Loan.LENT && it.remindersOn && !it.isPaid && it.phone.isNotBlank() }

    /** Money received from [phone]: an open loan I lent to them, earliest due first. */
    fun incomingMatch(loans: List<Loan>, phone: String): Loan? = firstOpen(loans, phone, Loan.LENT)

    /** Money sent to [phone]: an open debt I borrowed from them, earliest due first. */
    fun outgoingMatch(loans: List<Loan>, phone: String): Loan? = firstOpen(loans, phone, Loan.BORROWED)

    private fun firstOpen(loans: List<Loan>, phone: String, kind: String): Loan? =
        loans.filter { it.kind == kind && !it.isPaid && it.phone.isNotBlank() && it.phone == phone }.minByOrNull { it.dueDay }
}
