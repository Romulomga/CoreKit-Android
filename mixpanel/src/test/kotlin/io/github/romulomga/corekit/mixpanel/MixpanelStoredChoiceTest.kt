package io.github.romulomga.corekit.mixpanel

import org.junit.Assert.assertEquals
import org.junit.Test

/** O `optInTracking()` do SDK manda `$opt_in`: só se chama quando a escolha salva difere do opt-out gravado. */
class MixpanelStoredChoiceTest {
    private fun calls(hasOptedOut: Boolean, userEnabled: Boolean): List<Boolean> {
        val calls = mutableListOf<Boolean>()

        syncStoredChoice(hasOptedOut, userEnabled) { calls += it }

        return calls
    }

    @Test
    fun anOpeningWithCollectionAlreadyOnSendsNoOptIn() {
        assertEquals(emptyList<Boolean>(), calls(hasOptedOut = false, userEnabled = true))
    }

    @Test
    fun anOpeningWithCollectionAlreadyOffChangesNothing() {
        assertEquals(emptyList<Boolean>(), calls(hasOptedOut = true, userEnabled = false))
    }

    @Test
    fun aChoiceThatDiffersFromTheStoredOptOutIsApplied() {
        assertEquals(listOf(true), calls(hasOptedOut = true, userEnabled = true))
        assertEquals(listOf(false), calls(hasOptedOut = false, userEnabled = false))
    }
}
