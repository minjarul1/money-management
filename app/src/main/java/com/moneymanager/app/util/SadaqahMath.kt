package com.moneymanager.app.util

import com.moneymanager.app.data.Sadaqah
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Sadaqah totals, the CSV export and the Friday intention reminder (pure, unit-tested). */
object SadaqahMath {

    /** Sadaqah given in [year] (intentions are not counted). */
    fun yearTotal(items: List<Sadaqah>, year: Int, zone: ZoneId): Double =
        items.filter { it.isGiven && it.givenTs != null && Instant.ofEpochMilli(it.givenTs).atZone(zone).year == year }.sumOf { it.amount }

    /**
     * CSV with a header row and CRLF line ends (opens in Sheets and Excel). [kindLabel] names a type;
     * a blank recipient is written as [anonymous]. Cells that a spreadsheet would run as a formula get a
     * leading apostrophe.
     */
    fun csv(items: List<Sadaqah>, kindLabel: (String) -> String, anonymous: String, zone: ZoneId): String {
        val sb = StringBuilder("Date,Type,To,Reason,Amount,Status")
        for (s in items) {
            val day = Instant.ofEpochMilli(s.givenTs ?: s.intendedTs).atZone(zone).toLocalDate()
            sb.append("\r\n").append(
                listOf(
                    day.toString(), kindLabel(s.kind), s.recipient.ifBlank { anonymous }, s.reason,
                    s.amount.toBigDecimal().stripTrailingZeros().toPlainString(), s.status,
                ).joinToString(",") { cell(it) }
            )
        }
        return sb.toString()
    }

    private fun cell(raw: String): String {
        val v = if (raw.isNotEmpty() && raw[0] in "=+-@") "'$raw" else raw
        return if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    /** A gentle reminder about open intentions: on Fridays, at most once a week. */
    fun intentionReminderDue(today: LocalDate, lastRemindedDay: Long?, openIntentions: Int): Boolean =
        openIntentions > 0 && today.dayOfWeek == DayOfWeek.FRIDAY &&
            (lastRemindedDay == null || today.toEpochDay() - lastRemindedDay >= 7)
}
