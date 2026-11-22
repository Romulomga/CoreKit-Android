package io.github.romulomga.corekit.testing

import io.github.romulomga.corekit.analytics.AnalyticsSink
import io.github.romulomga.corekit.analytics.AnalyticsValue
import io.github.romulomga.corekit.analytics.UserSwitchSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingAnalyticsSinkTest {
    private val analytics = RecordingAnalyticsSink()

    @Test
    fun `typed properties keep their type and the latest value wins`() {
        analytics.setUserProperties(mapOf("is_pro" to AnalyticsValue.Flag(false), "visits" to AnalyticsValue.Integer(1)))
        analytics.setUserProperties(mapOf("is_pro" to AnalyticsValue.Flag(true)))

        assertEquals(mapOf("is_pro" to AnalyticsValue.Flag(true), "visits" to AnalyticsValue.Integer(1)), analytics.typedUserProperties)
        assertTrue(analytics.userProperties.isEmpty())
    }

    @Test
    fun `every profile is kept in order`() {
        analytics.setUserProfile(mapOf("user_id" to AnalyticsValue.Text("user-7f3a")))
        analytics.setUserProfile(mapOf("user_id" to AnalyticsValue.Text("user-9b21")))

        assertEquals(
            listOf(mapOf("user_id" to AnalyticsValue.Text("user-7f3a")), mapOf("user_id" to AnalyticsValue.Text("user-9b21"))),
            analytics.profiles
        )
    }

    @Test
    fun `behind the user's switch it records what the service would receive`() {
        val sink: AnalyticsSink = UserSwitchSink(analytics, enabled = true)

        sink.log("posted", mapOf("photo_count" to 3))
        sink.screen("home")
        sink.setUserProperty("plan", "pro")
        sink.setUserProperty("plan", null)
        sink.setUserId("user-7f3a")
        sink.setCrashKey("plan", "pro")
        sink.addBreadcrumb("abriu o editor")
        sink.recordError(IllegalStateException("Maria"), context = "save")

        assertEquals(listOf(RecordingAnalyticsSink.Event("posted", mapOf("photo_count" to 3))), analytics.events)
        assertEquals(listOf("posted"), analytics.eventNames)
        assertEquals(listOf("home"), analytics.screens)
        assertTrue(analytics.userProperties.isEmpty())
        assertEquals(listOf<String?>("user-7f3a"), analytics.userIds)
        assertEquals(mapOf("plan" to "pro"), analytics.crashKeys)
        assertEquals(listOf("abriu o editor"), analytics.breadcrumbs)
        assertEquals("save", analytics.errors.single().context)
    }

    @Test
    fun `each turn of the switch is kept`() {
        analytics.setCollectionEnabled(false)
        analytics.setCollectionEnabled(true)

        assertEquals(listOf(false, true), analytics.collectionChanges)
        assertEquals(true, analytics.collectionEnabled)
    }
}
