package io.github.romulomga.corekit.mixpanel

import androidx.test.core.app.ApplicationProvider
import com.mixpanel.android.sessionreplay.sensitive_views.AutoMaskedView
import io.github.romulomga.corekit.analytics.NoopAnalyticsSink
import io.github.romulomga.corekit.analytics.NoopSessionRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A gravação atrás da política, da chave do usuário e da identidade do destino. */
@RunWith(RobolectricTestRunner::class)
class MixpanelSessionReplayTest {
    private class FakeEngine : ReplayEngine {
        val calls = mutableListOf<String>()

        override fun start() {
            calls += "start"
        }

        override fun stop() {
            calls += "stop"
        }

        override fun identify(distinctId: String) {
            calls += "identify:$distinctId"
        }
    }

    @Test
    fun withoutATokenOrWithCollectionOffNothingRecords() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val noToken = MixpanelMonitoring.startWithReplay(context, token = null, collect = true)
        val noCollection = MixpanelMonitoring.startWithReplay(context, token = "token", collect = false)

        assertSame(NoopSessionRecorder, noToken.recorder)
        assertSame(NoopAnalyticsSink, noToken.analytics)
        assertSame(NoopSessionRecorder, noCollection.recorder)
    }

    @Test
    fun theRecordingStartsOnlyWhenTheAppAsks() {
        val engine = FakeEngine()
        val recorder = GatedSessionRecorder(engine, enabled = true)

        assertEquals(emptyList<String>(), engine.calls)

        recorder.start()
        recorder.stop()

        assertEquals(listOf("start", "stop"), engine.calls)
    }

    @Test
    fun withTheUserSwitchOffStartRecordsNothingAndTurningItOffMidwayStops() {
        val engine = FakeEngine()
        val off = GatedSessionRecorder(engine, enabled = false)

        off.start()

        assertEquals(emptyList<String>(), engine.calls)

        val on = GatedSessionRecorder(engine, enabled = true)

        on.start()
        on.setEnabled(false)
        on.start()

        assertEquals(listOf("start", "stop"), engine.calls)
    }

    @Test
    fun turningTheSwitchBackOnLetsStartRecordAgain() {
        val engine = FakeEngine()
        val recorder = GatedSessionRecorder(engine, enabled = false)

        recorder.setEnabled(true)

        assertEquals("religar não grava sozinho", listOf<String>(), engine.calls)

        recorder.start()

        assertEquals(listOf("start"), engine.calls)
    }

    @Test
    fun theSdkMaskCoversAllTextByDefaultAndOnlyImagesAndWebViewsWhenTheAppMasksThePersonsData() {
        assertEquals(setOf(AutoMaskedView.Text, AutoMaskedView.Image, AutoMaskedView.Web), autoMaskedViews(maskAllText = true))
        assertEquals(setOf(AutoMaskedView.Image, AutoMaskedView.Web), autoMaskedViews(maskAllText = false))
    }

    @Test
    fun signingInAndOutHandsTheNewDistinctIdToTheRecording() {
        val calls = mutableListOf<String>()
        var distinctId = "anon-1"
        val apply = { id: String? ->
            applyUserId(
                id,
                identify = {
                    calls += "identify:$it"
                    distinctId = it
                },
                reset = {
                    calls += "reset"
                    distinctId = "anon-2"
                },
                distinctId = { distinctId },
                onIdentityChange = { calls += "recording:$it" }
            )
        }

        apply("42")
        apply(null)

        assertEquals(listOf("identify:42", "recording:42", "reset", "recording:anon-2"), calls)
    }
}
