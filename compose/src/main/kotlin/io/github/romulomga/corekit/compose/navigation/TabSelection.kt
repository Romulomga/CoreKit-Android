package io.github.romulomga.corekit.compose.navigation

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey

/**
 * O toque da pessoa numa aba: outra aba aparece como estava, e a que já está aberta volta à raiz, como no iPhone.
 *
 * Antes de voltar à raiz, a tela de cima diz se pode sair, e diz do jeito que já sabe: pelo voltar do sistema. É ali que um
 * formulário com algo digitado pergunta se é para descartar, e o [Navigator.popToRoot] direto o levava calado, com tudo o
 * que tinha. Nada a mudar nas telas: a que não ouve o voltar sai, e a que ouve decide.
 *
 * ```
 * val selectTab = rememberTabSelection(navigator)
 *
 * DSNavigationScaffold(items, selection, onSelectionChange = { selectTab(it.key) }) { … }
 * ```
 *
 * Só do Android: no iPhone um formulário é uma folha, que cobre as abas.
 */
@Composable
public fun rememberTabSelection(navigator: Navigator): (NavKey) -> Unit {
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    return remember(navigator, back) {
        { tab -> if (tab == navigator.state.topLevelKey) navigator.askToGoToRoot(back) else navigator.navigateToTopLevel(tab) }
    }
}

private fun Navigator.askToGoToRoot(back: OnBackPressedDispatcher?) {
    val stack = state.currentStack
    val size = stack.size

    if (size < 2) return

    // Sem ninguém ouvindo, o voltar do sistema fecharia o app.
    if (back?.hasEnabledCallbacks() == true) {
        back.onBackPressed()

        // A tela de cima ficou: perguntou antes, fechou algo dela ou ainda está descendo.
        if (stack.size == size) return
    }

    popToRoot()
}
