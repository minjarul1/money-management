package com.moneymanager.app.reminder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderEngineTest {
    private val due = 20_000L

    @Test fun threeDaysBeforeAndOnDueDay() {
        assertTrue(ReminderEngine.shouldRemind(due - 3, due, null))
        assertFalse(ReminderEngine.shouldRemind(due - 2, due, due - 3))
        assertTrue(ReminderEngine.shouldRemind(due, due, due - 3))
        assertFalse(ReminderEngine.shouldRemind(due - 10, due, null))
    }

    @Test fun neverTwiceADay() {
        assertFalse(ReminderEngine.shouldRemind(due, due, due))
    }

    @Test fun overdueWeekly() {
        assertFalse(ReminderEngine.shouldRemind(due + 1, due, due))
        assertFalse(ReminderEngine.shouldRemind(due + 6, due, due))
        assertTrue(ReminderEngine.shouldRemind(due + 7, due, due))
        assertTrue(ReminderEngine.shouldRemind(due + 14, due, due + 7))
    }

    @Test fun overdueCatchesUpIfDueDayWasMissed() {
        assertTrue(ReminderEngine.shouldRemind(due + 2, due, due - 3))
        assertTrue(ReminderEngine.shouldRemind(due + 2, due, null))
    }
}
