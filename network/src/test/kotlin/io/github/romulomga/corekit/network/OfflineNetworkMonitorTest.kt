package io.github.romulomga.corekit.network

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OfflineNetworkMonitorTest {
    private val server = MockWebServer()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    @Test
    fun nothingLeavesThroughTheOfflineMonitor() {
        server.enqueue(MockResponse.Builder().code(200).build())

        val client = OkHttpClient.Builder().addInterceptor(ConnectivityInterceptor(OfflineNetworkMonitor)).build()

        try {
            client.newCall(Request.Builder().url(server.url("/banks")).build()).execute().close()
            fail("devia lançar")
        } catch (_: OfflineException) {
        }

        assertFalse(OfflineNetworkMonitor.isOnline())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun theOfflineUpdatesSayFalseAndNeverEnd() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<Boolean>()
        val following = launch { OfflineNetworkMonitor.isOnlineUpdates.toList(seen) }

        assertEquals(listOf(false), seen)
        assertTrue("o fluxo terminou: quem espera a rede voltar falharia", following.isActive)

        following.cancel()
    }

    @Test
    fun aFlagReadAfterTheMonitorWasBuiltStillTurnsTheNetworkOff() = runTest {
        val device = DeviceMonitor(online = true)
        var offline = false
        val monitor = device.offlineWhen { offline }

        assertTrue(monitor.isOnline())

        offline = true

        assertFalse(monitor.isOnline())
        assertEquals(false, monitor.isOnlineUpdates.first())
    }

    @Test
    fun withTheFlagOffTheDeviceDecides() = runTest {
        val device = DeviceMonitor(online = false)
        val monitor = device.offlineWhen { false }

        assertFalse(monitor.isOnline())
        assertEquals(false, monitor.isOnlineUpdates.first())

        device.updates.value = true

        assertTrue(monitor.isOnline())
        assertEquals(true, monitor.isOnlineUpdates.first())
    }

    private class DeviceMonitor(online: Boolean) : NetworkMonitor {
        val updates = MutableStateFlow(online)

        override fun isOnline(): Boolean = updates.value

        override val isOnlineUpdates: Flow<Boolean> = updates
    }
}
