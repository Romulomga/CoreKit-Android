package io.github.romulomga.corekit.compose

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import io.github.romulomga.corekit.compose.navigation.Navigator
import io.github.romulomga.corekit.compose.navigation.rememberNavigationState
import io.github.romulomga.corekit.compose.navigation.rememberTabSelection
import io.github.romulomga.corekit.compose.navigation.toEntries
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Serializable
internal data object ListTab : NavKey

@Serializable
internal data object MoreTab : NavKey

@Serializable
internal data class PageKey(val id: String) : NavKey

@Serializable
internal data object FormKey : NavKey

/** Tocar numa aba, com o voltar do `NavDisplay` e um formulário que pergunta antes de descartar. */
@RunWith(RobolectricTestRunner::class)
class TabSelectionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navigator: Navigator

    private lateinit var selectTab: (NavKey) -> Unit

    /** O que foi digitado e não foi salvo. */
    private var hasChanges by mutableStateOf(false)

    /** Quantas vezes o formulário perguntou se é para descartar. */
    private var questions = 0

    @Test
    fun anotherTabComesUpAsItWas() {
        show(PageKey("a"))

        select(MoreTab)
        assertEquals(listOf(MoreTab), stack())

        select(ListTab)
        assertEquals(listOf(ListTab, PageKey("a")), stack())
    }

    @Test
    fun theOpenTabGoesBackToItsRoot() {
        show(PageKey("a"), PageKey("b"), PageKey("c"))

        select(ListTab)

        assertEquals(listOf(ListTab), stack())
    }

    /** O `popToRoot` direto levava o formulário calado, com o que foi digitado. */
    @Test
    fun aFormWithSomethingTypedAsksFirst() {
        show(PageKey("a"), FormKey)
        compose.runOnIdle { hasChanges = true }

        select(ListTab)

        assertEquals(listOf(ListTab, PageKey("a"), FormKey), stack())
        assertEquals(1, questions)
    }

    @Test
    fun aFormWithNothingTypedJustGoes() {
        show(PageKey("a"), FormKey)

        select(ListTab)

        assertEquals(listOf(ListTab), stack())
        assertEquals(0, questions)
    }

    /** Na raiz de outra aba, o voltar do sistema iria para a de início, e na de início fecharia o app. */
    @Test
    fun atTheRootNothingHappens() {
        show()

        select(ListTab)
        assertFalse(compose.activity.isFinishing)

        select(MoreTab)
        select(MoreTab)
        assertEquals(listOf(MoreTab), stack())
        assertFalse(compose.activity.isFinishing)
    }

    /** Quem desenha as telas não ouve o voltar (uma transição, outro contêiner): a aba volta à raiz, e o app não fecha. */
    @Test
    fun withNobodyListeningToBackItStillGoesToTheRoot() {
        compose.setContent { Shell(showsScreens = false) }
        compose.runOnIdle { navigator.navigate(PageKey("a")) }

        select(ListTab)

        assertEquals(listOf(ListTab), stack())
        assertFalse(compose.activity.isFinishing)
    }

    private fun show(vararg keys: NavKey) {
        compose.setContent { Shell() }
        compose.runOnIdle { keys.forEach(navigator::navigate) }
        compose.waitForIdle()
    }

    private fun select(tab: NavKey) {
        compose.runOnIdle { selectTab(tab) }
        compose.waitForIdle()
    }

    private fun stack(): List<NavKey> = compose.runOnIdle { navigator.state.currentStack.toList() }

    @Composable
    private fun Shell(showsScreens: Boolean = true) {
        val state = rememberNavigationState(startKey = ListTab, topLevelKeys = listOf(ListTab, MoreTab))
        navigator = remember(state) { Navigator(state) }
        selectTab = rememberTabSelection(navigator)

        if (!showsScreens) return

        val entries = entryProvider<NavKey> {
            entry<ListTab> {}
            entry<MoreTab> {}
            entry<PageKey> {}
            entry<FormKey> { BackHandler(enabled = hasChanges) { questions++ } }
        }

        NavDisplay(entries = state.toEntries(entries), onBack = navigator::goBack)
    }
}
