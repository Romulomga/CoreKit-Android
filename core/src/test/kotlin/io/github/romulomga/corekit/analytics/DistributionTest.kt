package io.github.romulomga.corekit.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

class DistributionTest {
    @Test
    fun `the Play Store installer is the store`() {
        assertEquals(Distribution.PLAY_STORE, Distribution.fromInstaller("com.android.vending"))
    }

    @Test
    fun `an install with no store is a sideload`() {
        assertEquals(Distribution.SIDELOAD, Distribution.fromInstaller(null))
        assertEquals(Distribution.SIDELOAD, Distribution.fromInstaller("com.android.shell"))
        assertEquals(Distribution.SIDELOAD, Distribution.fromInstaller("com.android.packageinstaller"))
        assertEquals(Distribution.SIDELOAD, Distribution.fromInstaller("com.google.android.packageinstaller"))
    }

    @Test
    fun `another store is told apart from the Play Store`() {
        assertEquals(Distribution.OTHER_STORE, Distribution.fromInstaller("com.sec.android.app.samsungapps"))
    }

    @Test
    fun `the values are the ones the reports filter on`() {
        assertEquals(listOf("play_store", "other_store", "sideload"), Distribution.entries.map { it.value })
        assertEquals("distribution", Distribution.DEFAULT_PROPERTY)
    }
}
