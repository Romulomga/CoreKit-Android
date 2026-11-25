package io.github.romulomga.corekit.compose

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.NavKey
import io.github.romulomga.corekit.compose.navigation.NavigationDiagnostics
import io.github.romulomga.corekit.compose.navigation.Navigator
import io.github.romulomga.corekit.compose.navigation.ReportVisibleRoute
import io.github.romulomga.corekit.compose.navigation.rememberNavigationState
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Serializable
internal data object DiagnosticsHome : NavKey

@Serializable
internal data object DiagnosticsSettings : NavKey

@Serializable
internal data class DiagnosticsDetail(val id: String) : NavKey

@RunWith(RobolectricTestRunner::class)
class NavigationDiagnosticsTest {
    @get:Rule
    val compose = createComposeRule()

    private val reported = mutableListOf<String>()

    private lateinit var navigator: Navigator

    private fun name(key: NavKey): String = when (key) {
        DiagnosticsHome -> "home"
        DiagnosticsSettings -> "settings"
        is DiagnosticsDetail -> "detail"
        else -> "unnamed"
    }

    @Before
    fun listen() = NavigationDiagnostics.observe { reported += it }

    @After
    fun stopListening() = NavigationDiagnostics.observe(null)

    @Test
    fun everyChangeOfTheVisibleScreenIsReported() {
        compose.setContent { Shell() }
        compose.waitForIdle()

        compose.runOnIdle { navigator.navigate(DiagnosticsDetail("a")) }
        compose.runOnIdle { navigator.goBack() }
        compose.runOnIdle { navigator.navigate(DiagnosticsSettings) }
        compose.waitForIdle()

        assertEquals(listOf("home", "detail", "home", "settings"), reported)
    }

    @Test
    fun twoScreensWithTheSameNameAreBothReported() {
        compose.setContent { Shell() }
        compose.waitForIdle()

        compose.runOnIdle { navigator.navigate(DiagnosticsDetail("a")) }
        compose.runOnIdle { navigator.navigate(DiagnosticsDetail("b")) }
        compose.waitForIdle()

        assertEquals(listOf("home", "detail", "detail"), reported)
    }

    @Test
    fun recreatingTheActivityDoesNotReportAgain() {
        val tester = StateRestorationTester(compose)

        tester.setContent { Shell() }
        compose.runOnIdle { navigator.navigate(DiagnosticsDetail("a")) }
        compose.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(listOf("home", "detail"), reported)
    }

    @Test
    fun aNewProcessReportsTheRestoredScreenAgain() {
        val tester = StateRestorationTester(compose)
        var owner by mutableStateOf(StoreOwner())

        tester.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { Shell() }
        }
        compose.runOnIdle { navigator.navigate(DiagnosticsDetail("a")) }
        compose.waitForIdle()

        owner.viewModelStore.clear()
        owner = StoreOwner()
        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(listOf("home", "detail", "detail"), reported)
    }

    @Test
    fun twoShellsInOneOwnerDoNotReportAgainAfterRecreation() {
        val tester = StateRestorationTester(compose)
        lateinit var cover: Navigator

        tester.setContent {
            Shell()

            val state = rememberNavigationState(startKey = DiagnosticsSettings, topLevelKeys = listOf(DiagnosticsSettings))
            val flow = remember(state) { Navigator(state) }

            cover = flow

            ReportVisibleRoute(flow) { name(it) }
        }
        compose.runOnIdle { cover.navigate(DiagnosticsDetail("c")) }
        compose.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(listOf("home", "settings", "detail"), reported)
    }

    @Test
    fun theMainObserverAndTheAddedOnesAllHear() {
        val crashes = mutableListOf<String>()
        val token = NavigationDiagnostics.addObserver { crashes += it }

        NavigationDiagnostics.report("home")
        NavigationDiagnostics.removeObserver(token)
        NavigationDiagnostics.report("detail")
        NavigationDiagnostics.observe(null)
        NavigationDiagnostics.report("ignored")

        assertEquals(listOf("home", "detail"), reported)
        assertEquals(listOf("home"), crashes)
    }

    @androidx.compose.runtime.Composable
    private fun Shell() {
        val state = rememberNavigationState(startKey = DiagnosticsHome, topLevelKeys = listOf(DiagnosticsHome, DiagnosticsSettings))
        val shell = remember(state) { Navigator(state) }

        navigator = shell

        ReportVisibleRoute(shell) { name(it) }
    }

    private class StoreOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }
}
