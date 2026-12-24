package com.moneymanager.app.util

/** When the auto-backup file is rewritten (pure, unit-tested). */
object AutoBackupRule {
    private const val HOUR = 3_600_000L

    /**
     * After a change ([changedTs] newer than the last backup) at most every 6 hours; and from the daily
     * alarm ([daily]) once about every day even without a change.
     */
    fun due(lastBackupTs: Long, changedTs: Long, now: Long, daily: Boolean): Boolean {
        val since = now - lastBackupTs
        return (changedTs > lastBackupTs && since >= 6 * HOUR) || (daily && since >= 20 * HOUR)
    }
}
