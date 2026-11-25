package io.github.romulomga.corekit.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import java.util.UUID

/**
 * Para onde vai a tela à vista (troca de aba, tela empilhada, voltar, painel), para o rastro de um crash ou a
 * telemetria: o relatório de falha diz em que tela o app estava. O CoreKit só relata; o app decide o destino
 * ([observe] uma vez na abertura). Mais de um lugar pode ouvir (o analytics e o crash reporter): cada um a mais entra
 * com [addObserver] e sai com [removeObserver]. Quem relata é o [ReportVisibleRoute], na casca das abas.
 *
 * Gêmeo do `NavigationDiagnostics` do CoreKit iOS, com os mesmos nomes.
 */
public object NavigationDiagnostics {
    /** O que [addObserver] devolve, para tirar aquele ouvinte depois. */
    public class Token internal constructor()

    private var main: ((String) -> Unit)? = null

    private val extra = LinkedHashMap<Token, (String) -> Unit>()

    /** Troca o ouvinte principal (`null` o desliga); os de [addObserver] ficam. */
    @Synchronized
    public fun observe(handler: ((String) -> Unit)?) {
        main = handler
    }

    /** Mais um ouvinte, ao lado do principal. */
    @Synchronized
    public fun addObserver(handler: (String) -> Unit): Token = Token().also { extra[it] = handler }

    @Synchronized
    public fun removeObserver(token: Token) {
        extra.remove(token)
    }

    /** Entrega [route] a todos os ouvintes, fora da trava: um ouvinte que relata de novo não trava o app. */
    public fun report(route: String) {
        val current = synchronized(this) { listOfNotNull(main) + extra.values }

        current.forEach { it(route) }
    }
}

/**
 * Relata ao [NavigationDiagnostics] a tela no topo da aba aberta, cada vez que ela muda. Vai uma vez na casca das
 * abas, ao lado do `NavDisplay`; nenhuma tela se relata.
 *
 * Um `snapshotFlow { navigator.currentKey }` cru relatava de novo a cada recriação da Activity (girar, tema, fonte):
 * o efeito recomeça e o primeiro valor sai outra vez. Aqui a última posição relatada (aba, profundidade e chave) fica
 * no [owner] e a mesma posição não sai de novo. A comparação é pela posição, não pelo nome: `Detalhe(a)` e
 * `Detalhe(b)` têm o mesmo nome e são duas telas, e as duas saem. A marca vive na memória, como a do `LaunchedOnce`:
 * depois da morte do processo a tela restaurada é relatada de novo, porque a tag de tela do crash reporter é do
 * processo e o processo novo nasce sem ela. Cada ponto de chamada tem a sua marca, então duas pilhas (as abas e um
 * fluxo que as cobre com o próprio `Navigator`) podem relatar cada uma; quando a de cima sai, a de baixo não relata de
 * novo sozinha, porque a posição dela não mudou.
 *
 * @param owner onde fica a marca; o padrão é o da casca (a Activity).
 * @param routeName o nome fixo de cada chave, sem dado de ninguém (nunca o id de uma pessoa, um e-mail, um nome).
 * Explícito de propósito: o nome da classe vira outro no release (R8) e o `toString()` de uma chave leva os ids.
 */
@Composable
public fun ReportVisibleRoute(
    navigator: Navigator,
    owner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current) {
        "ReportVisibleRoute precisa de um LocalViewModelStoreOwner"
    },
    routeName: (NavKey) -> String
) {
    val name by rememberUpdatedState(routeName)
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val marks = viewModel(viewModelStoreOwner = owner, key = MARKS_KEY) { ReportedRouteMarks() }

    LaunchedEffect(navigator, marks, id) {
        snapshotFlow { VisiblePosition(navigator.state.topLevelKey, navigator.state.currentStack.size, navigator.currentKey) }
            .collect { position ->
                if (position != marks.last[id]) {
                    marks.last[id] = position
                    NavigationDiagnostics.report(name(position.key))
                }
            }
    }
}

private const val MARKS_KEY = "io.github.romulomga.corekit.compose.navigation.ReportVisibleRoute"

internal data class VisiblePosition(val tab: NavKey, val depth: Int, val key: NavKey)

/** A última posição de cada ponto de chamada: duas cascas no mesmo dono (as abas e um fluxo por cima) não dividem a marca. */
internal class ReportedRouteMarks : ViewModel() {
    val last: MutableMap<String, VisiblePosition> = mutableMapOf()
}
