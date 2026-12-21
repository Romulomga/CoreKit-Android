package io.github.romulomga.corekit.firebase

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import io.github.romulomga.corekit.analytics.Distribution
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class CollectionGuardsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a Test Lab device is recognised by the setting Firebase documents`() {
        assertFalse(FirebaseMonitoring.isTestLab(context))

        Settings.System.putString(context.contentResolver, "firebase.test.lab", "true")

        assertTrue(FirebaseMonitoring.isTestLab(context))
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun `up to Android 10 the installer comes from the old call, which has no InstallSourceInfo`() {
        @Suppress("DEPRECATION")
        context.packageManager.setInstallerPackageName(context.packageName, "com.android.vending")

        assertEquals("com.android.vending", FirebaseMonitoring.installer(context))
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.R])
    fun `from Android 11 the installer comes from InstallSourceInfo`() {
        shadowOf(context.packageManager).setInstallSourceInfo(context.packageName, "com.android.vending", "com.android.vending")

        assertEquals("com.android.vending", FirebaseMonitoring.installer(context))
    }

    @Test
    fun `turning collection on sets the distribution, every time it comes back`() {
        val properties = mutableListOf<Pair<String, String>>()
        val switches = mutableListOf<Boolean>()
        val switch = collectionSwitch("distribution" to Distribution.SIDELOAD, { name, value -> properties += name to value }) {
            switches += it
        }

        switch(false)

        assertTrue("off, the property would not stay", properties.isEmpty())

        switch(true)
        switch(false)
        switch(true)

        assertEquals(listOf(false, true, false, true), switches)
        assertEquals(listOf("distribution" to "sideload", "distribution" to "sideload"), properties)
    }

    @Test
    fun `no property name sends no distribution`() {
        val properties = mutableListOf<Pair<String, String>>()
        val switch = collectionSwitch(null, { name, value -> properties += name to value }) {}

        switch(true)

        assertTrue(properties.isEmpty())
    }

    @Test
    fun `the module turns Firebase's automatic screen reporting off`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val entry = Regex(
            """android:name="google_analytics_automatic_screen_reporting_enabled"\s+android:value="false""""
        )

        assertTrue("the automatic screen_view has no name: it reached the reports as (not set)", entry.containsMatchIn(manifest))
    }
}
