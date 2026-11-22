package io.github.romulomga.corekit.mixpanel

import androidx.test.core.app.ApplicationProvider
import com.mixpanel.android.mpmetrics.MixpanelAPI
import io.github.romulomga.corekit.analytics.AnalyticsValue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** As propriedades tipadas chegam ao Mixpanel com o tipo, igual ao motor do iOS. */
@RunWith(RobolectricTestRunner::class)
class MixpanelTypedPropertiesTest {
    private val typed = mapOf(
        "is_notification_enabled" to AnalyticsValue.Flag(true),
        "visits" to AnalyticsValue.Integer(3),
        "ratio" to AnalyticsValue.Decimal(0.5),
        "app_open_method" to AnalyticsValue.Text("push")
    )

    @Test
    fun `each value keeps its type`() {
        assertEquals(
            mapOf<String, Any>("is_notification_enabled" to true, "visits" to 3L, "ratio" to 0.5, "app_open_method" to "push"),
            mixpanelValues(typed)
        )
    }

    /** O SDK de verdade: a super property booleana fica booleana, não `"true"`. */
    @Test
    fun `typed super properties stay typed in the SDK`() {
        val mixpanel = MixpanelAPI.getInstance(ApplicationProvider.getApplicationContext(), "test-token", false, false)

        MixpanelAnalyticsSink(mixpanel).setUserProperties(typed)

        val registered = mixpanel.superProperties

        assertEquals(true, registered.get("is_notification_enabled"))
        assertEquals(3L, (registered.get("visits") as Number).toLong())
        assertEquals(0.5, (registered.get("ratio") as Number).toDouble(), 0.0)
        assertEquals("push", registered.get("app_open_method"))
    }
}
