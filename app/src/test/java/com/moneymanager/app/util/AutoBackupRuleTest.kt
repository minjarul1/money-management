package com.moneymanager.app.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupRuleTest {
    private val h = 3_600_000L
    private val t0 = 1_000_000_000_000L

    @Test fun notWithinSixHours() =
        assertFalse(AutoBackupRule.due(lastBackupTs = t0, changedTs = t0 + h, now = t0 + 5 * h, daily = false))

    @Test fun afterSixHoursIfChanged() =
        assertTrue(AutoBackupRule.due(t0, t0 + h, t0 + 6 * h, daily = false))

    @Test fun unchangedWaitsForDaily() {
        assertFalse(AutoBackupRule.due(t0, t0 - h, t0 + 10 * h, daily = false))
        assertFalse(AutoBackupRule.due(t0, t0 - h, t0 + 19 * h, daily = true))
    }

    @Test fun dailyEvenIfUnchanged() =
        assertTrue(AutoBackupRule.due(t0, t0 - h, t0 + 20 * h, daily = true))

    @Test fun neverBackedUpAndChanged() =
        assertTrue(AutoBackupRule.due(0, t0, t0, daily = false))
}
