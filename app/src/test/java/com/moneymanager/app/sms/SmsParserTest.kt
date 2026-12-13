package com.moneymanager.app.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Samples are anonymised; keep them in sync with docs/sms-formats.md. */
class SmsParserTest {

    private fun parse(sender: String, body: String) = SmsParser.parse(sender, body)

    @Test fun bkashReceived() {
        val t = parse("bKash", "You have received Tk 500.00 from 01711000000. Fee Tk 0.00. Balance Tk 1,250.50. TrxID BLC1AB2CD3 at 12/12/2026 10:15")!!
        assertEquals("bKash", t.source)
        assertEquals(TxnType.RECEIVED, t.type)
        assertEquals(500.0, t.amount, 0.001)
        assertEquals(0.0, t.fee, 0.001)
        assertEquals(1250.50, t.balance!!, 0.001)
        assertEquals("01711000000", t.counterparty)
        assertEquals("BLC1AB2CD3", t.trxId)
    }

    @Test fun bkashSendMoney() {
        val t = parse("bKash", "Send Money Tk 300.00 to 01811000000 successful. Ref 1. Fee Tk 5.00. Balance Tk 945.50. TrxID BLC2EF3GH4 at 12/12/2026 11:00")!!
        assertEquals(TxnType.SEND, t.type)
        assertEquals(300.0, t.amount, 0.001)
        assertEquals(5.0, t.fee, 0.001)
        assertEquals(945.50, t.balance!!, 0.001)
    }

    @Test fun bkashCashOutWithThousands() {
        val t = parse("bKash", "Cash Out Tk 1,000.00 to 01911000000 successful. Fee Tk 18.50. Balance Tk 2,000.00. TrxID BLC3IJ4KL5 at 12/12/2026 12:00")!!
        assertEquals(TxnType.CASH_OUT, t.type)
        assertEquals(1000.0, t.amount, 0.001)
        assertEquals(18.5, t.fee, 0.001)
    }

    @Test fun bkashPaymentAndCashIn() {
        assertEquals(TxnType.PAYMENT, parse("bKash", "Payment Tk 250.00 to 01611000000 successful. Balance Tk 750.00. TrxID BLC4MN5OP6 at 12/12/2026 13:00")!!.type)
        assertEquals(TxnType.CASH_IN, parse("bKash", "Cash In Tk 2,000.00 from 01511000000 successful. Fee Tk 0.00. Balance Tk 3,000.00. TrxID BLC5QR6ST7 at 12/12/2026 14:00")!!.type)
    }

    @Test fun recharge() {
        val t = parse("bKash", "Mobile Recharge Tk 50.00 to 01711000000 successful. Balance Tk 700.00. TrxID BLC6UV7WX8 at 12/12/2026 15:00")!!
        assertEquals(TxnType.RECHARGE, t.type)
        assertEquals(50.0, t.amount, 0.001)
        assertEquals(0.0, t.fee, 0.001)
    }

    @Test fun nagadReceived() {
        val t = parse("NAGAD", "Money Received. Amount: Tk 700.00 Sender: 01711000000 Ref: rent TxnID: 7A1B2C3D Balance: Tk 1,700.00 12/12/2026 10:00")!!
        assertEquals("Nagad", t.source)
        assertEquals(TxnType.RECEIVED, t.type)
        assertEquals(700.0, t.amount, 0.001)
        assertEquals(1700.0, t.balance!!, 0.001)
        assertEquals("7A1B2C3D", t.trxId)
    }

    @Test fun bankDebitAndCredit() {
        val d = parse("DBBL", "Your A/C XXXX1234 has been debited by BDT 5,000.00 on 12-Dec-2026. Avl Bal BDT 20,000.00")!!
        assertEquals(TxnType.DEBIT, d.type)
        assertEquals(5000.0, d.amount, 0.001)
        assertEquals(20000.0, d.balance!!, 0.001)
        assertEquals("XXXX1234", d.counterparty)

        val c = parse("CityBank", "Your A/C XXXX1234 has been credited with BDT 10,000.00 on 12-Dec-2026. Avl Bal BDT 30,000.00")!!
        assertEquals(TxnType.CREDIT, c.type)
        assertEquals(10000.0, c.amount, 0.001)
    }

    @Test fun unknownAlphaSenderWithBankWording() {
        val t = parse("XYZFIN", "A/C *5678 debited Tk 1,200.00 for POS purchase. Balance Tk 8,800.00")!!
        assertEquals(TxnType.DEBIT, t.type)
        assertEquals(1200.0, t.amount, 0.001)
    }

    @Test fun ignoresOtpFailedAndSpoofs() {
        assertNull(parse("bKash", "Your bKash verification code is 123456. Never share it. Tk 0"))
        assertNull(parse("bKash", "Send Money Tk 300.00 to 01811000000 failed. Insufficient balance."))
        // Same text from an ordinary phone number must not be trusted.
        assertNull(parse("+8801711000000", "You have received Tk 5,000.00 from 01911000000. TrxID FAKE12345"))
        assertNull(parse("Grameenphone", "Get 10GB at Tk 199 only!"))
    }

    @Test fun normalizePhone() {
        assertEquals("01711000000", SmsParser.normalizePhone("+880 1711-000000"))
        assertEquals("01711000000", SmsParser.normalizePhone("01711000000"))
        assertEquals("16216", SmsParser.normalizePhone("16216"))
    }

    @Test fun reviewHelpersFindAmountAndPhone() {
        val body = "Tk 1,250.00 transferred to 01711000000. Fee Tk 5.00. Balance Tk 300.00"
        assertEquals(1250.0, SmsParser.firstAmount(body)!!, 0.001)
        assertEquals("01711000000", SmsParser.firstPhone(body))
        assertEquals(null, SmsParser.firstPhone("no number here"))
    }

    // ---- More banks (anonymised, based on common Bangladeshi formats; check against real messages) ----

    @Test fun islamiBankCredit() {
        val t = parse("IBBL", "Dear Customer, Your A/C No. 2050****1234 has been credited by BDT 5,000.00 on 13-12-2026 10:15. Avl Bal: BDT 12,345.67. Islami Bank")!!
        assertEquals(TxnType.CREDIT, t.type)
        assertEquals(5000.0, t.amount, 0.001)
        assertEquals(12345.67, t.balance!!, 0.001)
    }

    @Test fun cellFinReceived() {
        val t = parse("CellFin", "You have received Tk 1,200.00 from 01711000000 in your CellFin account. Balance Tk 3,450.50. TrxID CF12AB34CD")!!
        assertEquals("CellFin", t.source)
        assertEquals(TxnType.RECEIVED, t.type)
        assertEquals("01711000000", t.counterparty)
        assertEquals(3450.5, t.balance!!, 0.001)
    }

    @Test fun amountWrittenBeforeCurrency() {
        val t = parse("SonaliBank", "5,000.00 BDT deposited to A/C ***5678 on 12/12/2026. Current Balance 9,000.00 BDT")!!
        assertEquals(TxnType.CREDIT, t.type)
        assertEquals(5000.0, t.amount, 0.001)
    }

    @Test fun shortBalanceWord() {
        val t = parse("DBBL", "A/C ***1111 debited BDT 700.00 for POS purchase. Bal BDT 2,300.00")!!
        assertEquals(TxnType.DEBIT, t.type)
        assertEquals(2300.0, t.balance!!, 0.001)
    }

    @Test fun numberSenderOnlyWhenTracked() {
        val body = "Tk 500.00 credited to your A/C ***1111. Bal Tk 1,500.00"
        assertNull(SmsParser.parse("16259", body))
        val t = SmsParser.parse("16259", body, trusted = mapOf("16259" to "Islami Bank"))!!
        assertEquals("Islami Bank", t.source)
        assertEquals(TxnType.CREDIT, t.type)
    }

    @Test fun promotionsIgnoredButReceiptWithAdKept() {
        assertNull(parse("IBBL", "Get 10% cashback up to Tk 500 on CellFin payments. Offer valid till 31 Dec"))
        val t = parse("bKash", "You have received Tk 500.00 from 01711000000. Fee Tk 0.00. Balance Tk 1,500.00. TrxID ABC123XYZ9 at 12/12/2026 10:00. Get exciting offers on the bKash app")
        assertEquals(500.0, t!!.amount, 0.001)
    }

    @Test fun bankList() {
        assertEquals("Islami Bank Bangladesh", Banks.find("IBBL")!!.name)
        assertEquals("First Security Islami Bank", Banks.find("FSIBL")!!.name)
        assertEquals("BRAC Bank", Banks.find("BRAC BANK")!!.name)
        assertEquals("CellFin", Banks.find("CellFin")!!.name)
        assertNull(Banks.find("WEBLINK"))   // "EBL" inside another word is not Eastern Bank
        assertEquals(true, Banks.isMobileNumber("+8801711000000"))
        assertEquals(false, Banks.isMobileNumber("16259"))
    }

    @Test fun bankThatSendsFromPhoneNumber() {
        // Some banks send from ordinary numbers: ignored unless the person tracks that number.
        val body = "Dear Customer ATM Tk 200 has been credited to A/C123**00011111 Balance Tk.201.87 Islami Bank Help:01711000000"
        assertNull(SmsParser.parse("+8801711000000", body))
        val trusted = mapOf(Banks.key("01711000000") to "Islami Bank Bangladesh")
        val t = SmsParser.parse("+8801711000000", body, trusted)!!
        assertEquals("Islami Bank Bangladesh", t.source)
        assertEquals(TxnType.CREDIT, t.type)
        assertEquals(200.0, t.amount, 0.001)
        assertEquals(201.87, t.balance!!, 0.001)
        assertEquals("Islami Bank Bangladesh", Banks.findInText(body)!!.name)
        assertEquals(true, Banks.isTelco("Teletalk"))
    }

    @Test fun cellFinFromBankNumber() {
        // Real layout (numbers made up): the bank's number also sends CellFin wallet messages.
        val body = "CellFin\nReceived: 50.00\nFrom: 20501234500011111\nTo CellFin: 01711000000\nTrxId: 9626121400001111 @14/12/2026 12:46 AM"
        assertNull(SmsParser.parse("8801711000001", body))
        val trusted = mapOf(Banks.key("8801711000001") to "Islami Bank Bangladesh")
        val t = SmsParser.parse("8801711000001", body, trusted)!!
        assertEquals("CellFin", t.source)
        assertEquals(TxnType.RECEIVED, t.type)
        assertEquals(50.0, t.amount, 0.001)
        assertEquals("9626121400001111", t.trxId)
        assertEquals("20501234500011111", t.counterparty)   // the bank account, not your own CellFin number
        assertEquals(true, SmsParser.hasAmount(body))
        assertEquals("CellFin", SmsParser.walletHeader(body))
    }

    @Test fun oneBankNumberTwoAccounts() {
        // The Islami Bank number sends CellFin receipts and ATM/account credits: two accounts, whichever
        // name the number was tracked under (numbers made up).
        val sender = "8801711000001"
        val cellFin = "CellFin\nReceived: 50.00\nFrom: 20501234500011111\nTo CellFin: 01711000000\nTrxId: 9626121400001111 @14/12/2026 12:46 AM"
        val atm = "Dear Customer ATM Tk 200 has been credited to A/C123**00011111 Balance Tk.201.87 Islami Bank Help:01711000000"
        for (name in listOf("Islami Bank Bangladesh", "CellFin")) {
            val trusted = mapOf(Banks.key(sender) to name)
            assertEquals(name, "CellFin", SmsParser.parse(sender, cellFin, trusted)!!.source)
            assertEquals(name, "Islami Bank Bangladesh", SmsParser.parse(sender, atm, trusted)!!.source)
        }
        // A name the person typed themselves is kept for the bank's own messages.
        val mine = mapOf(Banks.key(sender) to "My IBBL")
        assertEquals("My IBBL", SmsParser.parse(sender, atm, mine)!!.source)
        assertEquals("CellFin", SmsParser.parse(sender, cellFin, mine)!!.source)
    }
}
