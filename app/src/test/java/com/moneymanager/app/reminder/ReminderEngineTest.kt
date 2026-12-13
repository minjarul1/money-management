package com.moneymanager.app.reminder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.moneymanager.app.data.ReminderPlan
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

    @Test fun customPlanBeforeDays() {
        val plan = ReminderPlan(beforeDays = 1, everyDays = 7)
        assertTrue(ReminderEngine.shouldRemind(due - 1, due, null, plan))
        assertFalse(ReminderEngine.shouldRemind(due - 3, due, null, plan))
        val noEarly = ReminderPlan(beforeDays = 0)
        assertFalse(ReminderEngine.shouldRemind(due - 3, due, null, noEarly))
        assertTrue(ReminderEngine.shouldRemind(due, due, null, noEarly))
    }

    @Test fun dailyWhenLate() {
        val daily = ReminderPlan(everyDays = 1)
        assertTrue(ReminderEngine.shouldRemind(due + 1, due, due, daily))
        assertTrue(ReminderEngine.shouldRemind(due + 2, due, due + 1, daily))
        assertFalse(ReminderEngine.shouldRemind(due + 2, due, due + 2, daily))
    }

    @Test fun neverWhenLateAndStopAfterMax() {
        assertFalse(ReminderEngine.shouldRemind(due + 5, due, due, ReminderPlan(everyDays = 0)))
        val max3 = ReminderPlan(everyDays = 1, maxLate = 3)
        assertTrue(ReminderEngine.shouldRemind(due + 3, due, due + 2, max3, lateSent = 2))
        assertFalse(ReminderEngine.shouldRemind(due + 4, due, due + 3, max3, lateSent = 3))
    }
}
