package com.moneymanager.app.util

import com.moneymanager.app.data.Sadaqah
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class SadaqahMathTest {
    private val zone: ZoneId = ZoneOffset.ofHours(6)

    private fun ts(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli() + 3_600_000

    private fun s(id: Long, amount: Double, status: String, at: Long, recipient: String = "Mosque", reason: String = "", kind: String = "sadaqah") =
        Sadaqah(id, amount, kind, recipient, reason, status, at, if (status == Sadaqah.GIVEN) at else null, null, null, at)

    @Test fun yearTotalCountsGivenOnly() {
        val items = listOf(
            s(1, 500.0, Sadaqah.GIVEN, ts(2026, 3, 1)),
            s(2, 300.0, Sadaqah.INTENDED, ts(2026, 4, 1)),
            s(3, 200.0, Sadaqah.GIVEN, ts(2025, 12, 31)),
        )
        assertEquals(500.0, SadaqahMath.yearTotal(items, 2026, zone), 0.001)
    }

    @Test fun csvEscapesCommasQuotesAndNewlines() {
        val csv = SadaqahMath.csv(listOf(s(1, 250.0, Sadaqah.GIVEN, ts(2026, 12, 20), reason = "Mosque, \"roof\"\nrepair")), { it.uppercase() }, "Anonymous", zone)
        val lines = csv.split("\r\n")
        assertEquals("Date,Type,To,Reason,Amount,Status", lines[0])
        assertEquals("2026-12-20,SADAQAH,Mosque,\"Mosque, \"\"roof\"\"\nrepair\",250,given", lines[1])
    }

    @Test fun anonymousRecipientExported() {
        val csv = SadaqahMath.csv(listOf(s(1, 10.5, Sadaqah.INTENDED, ts(2026, 1, 5), recipient = "")), { it }, "Anonymous", zone)
        assertEquals("2026-01-05,sadaqah,Anonymous,,10.5,intended", csv.split("\r\n")[1])
    }

    @Test fun csvNeutralisesFormulaCells() {
        val csv = SadaqahMath.csv(listOf(s(1, 1.0, Sadaqah.GIVEN, ts(2026, 1, 5), recipient = "=HYPERLINK(1)")), { it }, "Anonymous", zone)
        assertTrue(csv.split("\r\n")[1].contains(",'=HYPERLINK(1),"))
    }

    @Test fun remindsOnFridayOnlyOncePerWeek() {
        val fri = LocalDate.of(2026, 12, 25) // a Friday
        assertTrue(SadaqahMath.intentionReminderDue(fri, null, 1))
        assertFalse(SadaqahMath.intentionReminderDue(fri, fri.toEpochDay(), 1))
        assertTrue(SadaqahMath.intentionReminderDue(fri.plusDays(7), fri.toEpochDay(), 1))
        assertFalse(SadaqahMath.intentionReminderDue(fri.minusDays(1), null, 1))
        assertFalse(SadaqahMath.intentionReminderDue(fri, null, 0))
    }
}
