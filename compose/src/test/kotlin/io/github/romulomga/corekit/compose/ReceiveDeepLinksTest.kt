package io.github.romulomga.corekit.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.navigation3.runtime.NavKey
import io.github.romulomga.corekit.compose.navigation.NavigableKey
import io.github.romulomga.corekit.compose.navigation.Navigator
import io.github.romulomga.corekit.compose.navigation.ReceiveDeepLinks
import io.github.romulomga.corekit.compose.navigation.rememberNavigationState
import io.github.romulomga.corekit.navigation.DeepLinkInbox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Serializable
internal data object LinkHome : NavKey

@Serializable
internal data object LinkItems : NavKey

@Serializable
internal data class LinkItem(val id: String) : NavigableKey {
    override val tab: NavKey get() = LinkItems
}

@RunWith(RobolectricTestRunner::class)
class ReceiveDeepLinksTest {
    @get:Rule
    val compose = createComposeRule()

    private val inbox = DeepLinkInbox { url -> url.removePrefix("app://item/").takeIf { url.startsWith("app://item/") }?.let(::LinkItem) }

    private val landed = mutableListOf<LinkItem>()

    private lateinit var navigator: Navigator

    @Test
    fun aLinkFromTheIntentOpensOnItsTabOnceEvenAfterRecreation() {
        val tester = StateRestorationTester(compose)

        inbox.open("app://item/1")

        tester.setContent { Shell() }
        compose.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(listOf(LinkItem("1")), landed)
        compose.runOnIdle { assertEquals(listOf(LinkItems, LinkItem("1")), navigator.state.currentStack.toList()) }
    }

    @Test
    fun aHeldLinkOpensWhenTheAppSaysItMay() {
        val session = MutableStateFlow(false)

        inbox.holdLinks(until = session)
        compose.setContent { Shell() }
        inbox.open("app://item/2")
        compose.waitForIdle()

        assertEquals(emptyList<LinkItem>(), landed)

        session.value = true
        compose.waitForIdle()

        assertEquals(listOf(LinkItem("2")), landed)
    }

    @Test
    fun aLinkWaitsWhileTheAppIsInTheBackground() {
        val lifecycle = TestLifecycleOwner(Lifecycle.State.CREATED)

        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycle) { Shell() }
        }
        inbox.open("app://item/3")
        compose.waitForIdle()

        assertEquals(emptyList<LinkItem>(), landed)

        compose.runOnIdle { lifecycle.currentState = Lifecycle.State.STARTED }
        compose.waitForIdle()

        assertEquals(listOf(LinkItem("3")), landed)
    }

    @Composable
    private fun Shell() {
        val state = rememberNavigationState(startKey = LinkHome, topLevelKeys = listOf(LinkHome, LinkItems))
        val shell = remember(state) { Navigator(state) }

        navigator = shell

        ReceiveDeepLinks(inbox) { item ->
            landed += item
            shell.open(item)
        }
    }
}
