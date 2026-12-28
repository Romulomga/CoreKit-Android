package io.github.romulomga.corekit.compose.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey

/** Muda o [NavigationState]. Como cada destino aparece (tela, painel, diálogo) é metadado da entrada, não argumento daqui. */
public class Navigator(
    public val state: NavigationState,
    /** Roda antes de a chave sair da pilha e chama `then` quando pode sair: um painel aberto desce primeiro. */
    private val beforeRemove: (key: NavKey, then: () -> Unit) -> Unit = { _, then -> then() }
) {
    public val currentKey: NavKey get() = state.currentStack.last()

    /** Se a última mudança trocou de aba: a transição das abas é o fade-through, a das telas é o eixo X. */
    public var lastChangeWasTabSwitch: Boolean = false
        private set

    /**
     * Empilha [key] na aba aberta; uma chave de aba troca de aba. A chave igual à do topo é ignorada: dois toques
     * rápidos na mesma linha abriam a tela duas vezes (dois "voltar", duas cargas, chave repetida no estado salvo).
     */
    public fun navigate(key: NavKey) {
        when {
            key in state.backStacks -> navigateToTopLevel(key)

            state.currentStack.lastOrNull() == key -> Unit

            else -> {
                lastChangeWasTabSwitch = false
                state.currentStack.add(key)
            }
        }
    }

    public fun navigateToTopLevel(key: NavKey) {
        lastChangeWasTabSwitch = key != state.topLevelKey
        state.topLevelKey = key
    }

    /** O voltar do sistema: tira a tela de cima; na raiz de outra aba, volta para a aba de início. */
    public fun goBack() {
        val stack = state.currentStack

        when {
            stack.size > 1 -> {
                val top = stack.last()

                beforeRemove(top) {
                    if (stack.lastOrNull() == top) {
                        lastChangeWasTabSwitch = false
                        stack.removeAt(stack.lastIndex)
                    }
                }
            }

            state.topLevelKey != state.startKey -> navigateToTopLevel(state.startKey)
        }
    }

    /**
     * Fecha a tela de [key], e só ela, onde ela estiver. É o que a tela que gravou chama no fim: o [goBack] tira o que
     * estiver à frente, e quem salva e troca de aba antes de a gravação acabar perdia a tela da outra aba, e ficava com o
     * formulário já salvo aberto.
     *
     * À frente, fecha como no voltar (pelo `beforeRemove`). Em outra aba, ou embaixo de outra tela, sai calada. Se a mesma
     * chave está em dois lugares, a que a pessoa está vendo. A raiz de uma aba nunca sai, e uma tela que já fechou não faz
     * nada. Só do Android: no iPhone cada tela fecha a si mesma, pelo `dismiss` dela.
     */
    public fun close(key: NavKey) {
        val inFront = state.currentStack

        if (inFront.size > 1 && inFront.last() == key) return goBack()

        val stack = (listOf(inFront) + state.backStacks.values).firstOrNull { it.lastIndexOf(key) > 0 } ?: return

        stack.removeAt(stack.lastIndexOf(key))
    }

    /**
     * Volta para a raiz da aba aberta, sem perguntar nada a ninguém: para quando é o app que leva até lá (um atalho, um
     * fluxo que acabou). O toque da pessoa na aba já aberta é o [rememberTabSelection].
     */
    public fun popToRoot() {
        lastChangeWasTabSwitch = false

        val stack = state.currentStack

        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /**
     * Mostra [key] de qualquer lugar (um link, um push, um atalho), na pilha onde ela mora ([NavigableKey]): a aba
     * dona dela, a aba aberta ([NavigableKey.opensOnSelectedTab]) ou, sem nenhuma das duas, a aba de início. A aba é
     * selecionada e a pilha dela vai até a chave: uma chave de aba volta à raiz, a chave que já está no topo fica, a
     * que [NavigableKey.replacesStack] troca a pilha por raiz + ela, e o resto é empilhado.
     *
     * Um painel ou diálogo no topo daquela pilha ([NavigableKey.presentation]) fecha antes, pelo `beforeRemove` (o
     * painel desce animado), e a chave chega depois que ele saiu. Gêmeo do `Navigator.open(_:)` do CoreKit iOS.
     */
    public fun open(key: NavKey) {
        val linked = key as? NavigableKey
        val tab = when {
            key in state.backStacks -> key
            linked?.tab != null -> linked.tab
            linked?.opensOnSelectedTab == true -> state.topLevelKey
            else -> state.startKey
        }

        requireNotNull(tab)
        require(tab in state.backStacks) { "$tab não é um destino de nível superior" }

        val switchesTab = tab != state.topLevelKey

        state.topLevelKey = tab
        lastChangeWasTabSwitch = switchesTab

        val stack = state.currentStack

        closeOverlays(stack) {
            lastChangeWasTabSwitch = switchesTab

            when {
                key == tab -> while (stack.size > 1) stack.removeAt(stack.lastIndex)

                stack.last() == key -> Unit

                linked?.replacesStack == true -> {
                    stack.add(key)

                    while (stack.size > 2) stack.removeAt(1)
                }

                else -> stack.add(key)
            }
        }
    }

    private fun closeOverlays(stack: NavBackStack<NavKey>, then: () -> Unit) {
        val top = stack.last()
        val isOverlay = (top as? NavigableKey)?.presentation?.let { it != NavigationType.PUSH } ?: false

        if (stack.size < 2 || !isOverlay) return then()

        beforeRemove(top) {
            if (stack.lastOrNull() == top) stack.removeAt(stack.lastIndex)

            closeOverlays(stack, then)
        }
    }

    /** Troca a pilha de [topLevelKey] por raiz + [key]: voltar da tela nova leva à raiz, não ao fluxo que a criou. */
    public fun replaceStack(topLevelKey: NavKey, key: NavKey) {
        navigateToTopLevel(topLevelKey)
        lastChangeWasTabSwitch = false

        val stack = state.currentStack

        stack.add(key)

        while (stack.size > 2) stack.removeAt(1)
    }
}
