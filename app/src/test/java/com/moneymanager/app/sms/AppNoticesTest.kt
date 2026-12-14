package com.moneymanager.app.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Payment-app notifications (bKash, CellFin). Samples are anonymised; see docs/sms-formats.md. */
class AppNoticesTest {

    @Test fun onlyPaymentAppsAreRead() {
        assertEquals("bKash", AppNotices.senderFor("com.bKash.customerapp"))
        assertEquals("CellFin", AppNotices.senderFor("com.ibbl.cellfin"))
        assertNull(AppNotices.senderFor("com.whatsapp"))
        assertNull(AppNotices.senderFor("com.google.android.apps.messaging"))
    }

    @Test fun savedSenderReadsAsTheApp() {
        assertEquals("bKash", AppNotices.plain("bKash app"))
        assertEquals("CellFin", AppNotices.plain("CellFin app"))
        assertEquals("Some app", AppNotices.plain("Some app"))
        assertTrue(AppNotices.isApp("CellFin app"))
        assertFalse(AppNotices.isApp("CellFin"))
        assertEquals("CellFin", SmsParser.sourceOf("CellFin app", "Received: 50.00"))
    }

    @Test fun bodyJoinsTitleAndLongestText() {
        assertEquals("CellFin\nReceived: 50.00\nTrxId: 9626121400001111",
            AppNotices.body("CellFin", "Received: 50.00", "Received: 50.00\nTrxId: 9626121400001111"))
        // A title the text already starts with is not repeated.
        assertEquals("Cash In Tk 100.00", AppNotices.body("Cash In", "Cash In Tk 100.00", null))
        assertNull(AppNotices.body(null, " ", null))
    }

    @Test fun bkashAppNotification() {
        val body = AppNotices.body("Money Received",
            "You have received Tk 500.00 from 01711000000. Fee Tk 0.00. Balance Tk 1,250.50. TrxID BLC1AB2CD3", null)!!
        val t = SmsParser.parse("bKash", body)!!
        assertEquals("bKash", t.source)
        assertEquals(TxnType.RECEIVED, t.type)
        assertEquals(500.0, t.amount, 0.001)
        assertEquals("BLC1AB2CD3", t.trxId)
    }

    @Test fun cellFinAppNotification() {
        val body = AppNotices.body("CellFin", "Fund Transfer", "Received: 50.00\nFrom: 20501234500011111\nTrxId: 9626121400001111")!!
        val t = SmsParser.parse("CellFin", body)!!
        assertEquals("CellFin", t.source)
        assertEquals(50.0, t.amount, 0.001)
        assertEquals("9626121400001111", t.trxId)
    }

    @Test fun realCellFinDebitNotification() {
        val body = AppNotices.body("CellFin to Bank Acc",
            "Tk 55.75 has been debited from your CellFin ****1234 on 15 Dec 2026 at 12:03:00 AM", null)!!
        val t = SmsParser.parse("CellFin", body)!!
        assertEquals("CellFin", t.source)
        assertEquals(TxnType.DEBIT, t.type)
        assertEquals(55.75, t.amount, 0.001)
    }

    @Test fun bkashNotificationWithoutAmountIsSkipped() {
        val body = AppNotices.body("Send Money", "11:57pm 14/12/2026", null)!!
        assertNull(SmsParser.parse("bKash", body))
        assertFalse(SmsParser.hasAmount(body))
    }

    @Test fun advertIsNotAReceipt() {
        val ad = "Get 10% cashback up to Tk 500 on CellFin payments. Offer valid till 31 Dec"
        assertNull(SmsParser.parse("CellFin", ad))
        assertTrue(SmsParser.isNoise(ad))
    }
}
