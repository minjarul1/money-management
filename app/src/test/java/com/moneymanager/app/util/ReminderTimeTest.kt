package com.moneymanager.app.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderTimeTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 13, h, m, 0, 0, zone)

    @Test fun laterTodayOrTomorrow() {
        assertEquals(at(10, 0), ReminderTime.nextRun(at(9, 0), 600))
        assertEquals(at(10, 0).plusDays(1), ReminderTime.nextRun(at(10, 0), 600))
        assertEquals(at(18, 30), ReminderTime.nextRun(at(12, 0), 18 * 60 + 30))
    }

    @Test fun neverAtNight() {
        assertEquals(ReminderTime.LATEST, ReminderTime.clamp(23 * 60))
        assertEquals(ReminderTime.EARLIEST, ReminderTime.clamp(6 * 60))
        assertEquals(at(8, 0).plusDays(1), ReminderTime.nextRun(at(22, 0), 2 * 60))
    }

    @Test fun labels() {
        assertEquals("10:00 AM", ReminderTime.label(600))
        assertEquals("12:05 PM", ReminderTime.label(12 * 60 + 5))
        assertEquals("9:30 PM", ReminderTime.label(21 * 60 + 30))
    }

    @Test fun soonestOfSeveralTimes() {
        assertEquals(at(14, 0), ReminderTime.nextRunAny(at(11, 0), listOf(600, 840, 1200)))
        assertEquals(at(10, 0).plusDays(1), ReminderTime.nextRunAny(at(20, 30), listOf(600, 840, 1200)))
    }
}
