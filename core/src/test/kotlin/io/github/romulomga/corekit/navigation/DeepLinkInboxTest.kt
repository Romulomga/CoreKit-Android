package io.github.romulomga.corekit.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkInboxTest {
    private val inbox = DeepLinkInbox { url -> url.removePrefix("app://item/").takeIf { url.startsWith("app://item/") } }

    private val landed = mutableListOf<String>()

    @Test
    fun aLinkThatArrivesBeforeTheTabsWaitsForThem() = runTest(UnconfinedTestDispatcher()) {
        assertTrue(inbox.open("app://item/1"))
        assertEquals("1", inbox.heldLink.value)

        val tabs = launch { inbox.deliver { landed += it } }

        assertEquals(listOf("1"), landed)
        assertNull(inbox.heldLink.value)

        tabs.cancel()
    }

    @Test
    fun aUrlThatIsNoRouteIsNotHeld() {
        assertFalse(inbox.open("https://example.com"))
        assertNull(inbox.heldLink.value)
    }

    @Test
    fun twoShellsCollectingAtOnceLandTheLinkOnce() = runTest(UnconfinedTestDispatcher()) {
        val ready = MutableStateFlow(false)

        inbox.holdLinks(until = ready)
        inbox.open("app://item/1")

        val old = launch { inbox.deliver { landed += "old:$it" } }
        val new = launch { inbox.deliver { landed += "new:$it" } }

        ready.value = true

        assertEquals(1, landed.size)

        old.cancel()
        new.cancel()
    }

    @Test
    fun aRecreatedShellDoesNotLandTheSameLinkAgain() = runTest(UnconfinedTestDispatcher()) {
        inbox.open("app://item/1")

        val first = launch { inbox.deliver { landed += it } }

        first.cancel()

        val recreated = launch { inbox.deliver { landed += it } }

        assertEquals(listOf("1"), landed)

        recreated.cancel()
    }

    @Test
    fun aHeldLinkWaitsUntilReadyThenOpens() = runTest(UnconfinedTestDispatcher()) {
        val loggedIn = MutableStateFlow(false)

        inbox.holdLinks(until = loggedIn)

        val tabs = launch { inbox.deliver { landed += it } }

        inbox.open("app://item/1")

        assertEquals(emptyList<String>(), landed)
        assertEquals("1", inbox.heldLink.value)

        loggedIn.value = true

        assertEquals(listOf("1"), landed)

        tabs.cancel()
    }

    @Test
    fun aNewerLinkReplacesTheHeldOne() = runTest(UnconfinedTestDispatcher()) {
        val ready = MutableStateFlow(false)

        inbox.holdLinks(until = ready)
        inbox.open("app://item/1")
        inbox.open("app://item/2")

        val tabs = launch { inbox.deliver { landed += it } }

        ready.value = true

        assertEquals(listOf("2"), landed)

        tabs.cancel()
    }

    @Test
    fun aDiscardedLinkNeverOpens() = runTest(UnconfinedTestDispatcher()) {
        val ready = MutableStateFlow(false)

        inbox.holdLinks(until = ready)
        inbox.open("app://item/1")
        inbox.discardHeldLink()

        val tabs = launch { inbox.deliver { landed += it } }

        ready.value = true

        assertEquals(emptyList<String>(), landed)

        tabs.cancel()
    }
}
