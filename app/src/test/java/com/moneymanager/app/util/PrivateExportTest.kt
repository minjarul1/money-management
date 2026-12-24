package com.moneymanager.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateExportTest {

    @Test fun onlyTheSadaqahTableTransactionsStayHome() {
        val linked = setOf(7L)
        assertFalse(PrivateExport.keepTxn(7, linked))   // made by a sadaqah entry: private
        assertTrue(PrivateExport.keepTxn(8, linked))    // an SMS payment the person tagged "sadaqah": still synced
    }

    @Test fun sadaqahCategoryIsNotNamedOutside() {
        assertEquals("other", PrivateExport.publicCategory("sadaqah"))
        assertEquals("food", PrivateExport.publicCategory("food"))
        assertEquals(null, PrivateExport.publicCategory(null))
    }

    @Test fun sadaqahRulesStayHome() {
        assertFalse(PrivateExport.keepRule("sadaqah"))
        assertTrue(PrivateExport.keepRule("transfer"))
    }
}
