package io.github.romulomga.corekit.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavKey
import io.github.romulomga.corekit.navigation.DeepLinkInbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Como um destino aparece, para o [Navigator.open] saber o que fechar antes. Gêmeo do `NavigationType` do iOS. */
public enum class NavigationType {
    PUSH,
    SHEET,
    FULL_SCREEN_COVER
}

/**
 * Uma chave que diz onde mora, para o [Navigator.open] levá-la de qualquer lugar (um link, um push, um atalho) à pilha
 * certa, trocando de aba se precisar. Tudo tem padrão: a chave implementa só o que muda. Gêmeo das propriedades de
 * mesmo nome do `NavigableDestination` do CoreKit iOS.
 */
public interface NavigableKey : NavKey {
    /**
     * A aba (destino de nível superior) em cuja pilha a chave mora. `null`, ela vai para a aba de início, que é a pilha
     * de baixo no Android (a "pilha de baixo" do iOS); ou para a aba aberta, com [opensOnSelectedTab].
     */
    public val tab: NavKey? get() = null

    /** Sem aba própria, abre na aba aberta: uma tela que toda aba alcança (perfil, ajustes). */
    public val opensOnSelectedTab: Boolean get() = false

    /**
     * Como a chave aparece. Desenhar continua sendo do metadado da entrada (o painel do DSKit, o diálogo do
     * Navigation 3); aqui o [Navigator.open] só fica sabendo que um painel ou diálogo no topo da pilha fecha antes de
     * o link chegar. As duas coisas precisam dizer o mesmo.
     */
    public val presentation: NavigationType get() = NavigationType.PUSH

    /**
     * Aberta por [Navigator.open], troca a pilha da aba por raiz + ela, em vez de empilhar: uma conversa aberta por
     * push, cujo voltar leva à lista e não ao que estava aberto.
     */
    public val replacesStack: Boolean get() = false
}

/**
 * Leva às abas os links que esperam no [inbox], um de cada vez, quando eles podem abrir e com a tela à vista. Vai uma
 * vez na casca das abas; [onLink] costuma ser `navigator::open`, ou um `when` do app para o que não mora em aba (um
 * editor que cobre as abas, uma página web).
 *
 * O link sai da espera na entrega: girar a tela recria a casca e não abre o mesmo link de novo.
 */
@Composable
public fun <T : Any> ReceiveDeepLinks(inbox: DeepLinkInbox<T>, onLink: (T) -> Unit) {
    val land by rememberUpdatedState(onLink)
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(inbox, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.Main.immediate) {
                inbox.deliver { land(it) }
            }
        }
    }
}
