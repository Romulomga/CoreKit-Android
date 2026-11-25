package io.github.romulomga.corekit.navigation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * Onde um link de fora (esquema, App Link, push tocado) espera até poder abrir, e de onde ele sai uma vez só.
 *
 * O link chega na `Activity` (`onCreate`, `onNewIntent`) antes de as abas existirem: o banco ainda abre, a sessão
 * ainda é restaurada, a tela de atualização obrigatória está de pé. Guardado num estado da `Activity` ou num
 * `LaunchedEffect(link)`, ele abria de novo a cada recriação, ou se perdia, ou abria na conta seguinte. Aqui ele
 * espera no [heldLink], o app diz quando pode abrir ([holdLinks]) e quem leva às abas o tira com [deliver]: a retirada
 * é atômica, então duas coletas (a casca velha e a nova durante uma recriação) abrem o link uma vez.
 *
 * Uma por app, criada uma vez (no Hilt, um `@Provides @Singleton`). A gramática da URL é do app ([parse]): a lib só
 * recebe, segura e entrega. Gêmeo do `heldLink`/`holdLinks(until:)`/`open(_ url:)` do `Navigator` do CoreKit iOS;
 * aqui fica fora do `Navigator`, que no Android nasce com as abas e não existe quando o link chega.
 *
 * @param parse a rota de uma URL, ou `null` para o que não é rota do app (uma página web, nada).
 */
public class DeepLinkInbox<T : Any>(private val parse: (String) -> T?) {
    private val held = MutableStateFlow<T?>(null)

    private val readiness = MutableStateFlow<Flow<Boolean>>(flowOf(true))

    /** O link à espera. Um mais novo toma o lugar dele: o último toque é o que a pessoa quer ver. */
    public val heldLink: StateFlow<T?> = held.asStateFlow()

    /** Guarda a rota que [url] nomeia. Falso quando a URL não é rota do app, e nada muda (o app ainda pode tratá-la). */
    public fun open(url: String): Boolean {
        val link = parse(url) ?: return false

        openRoute(link)

        return true
    }

    /**
     * Guarda uma rota já montada (um push que traz a rota pronta). Outro nome, não outro `open`: com `T = String` as
     * duas assinaturas seriam a mesma.
     */
    public fun openRoute(link: T) {
        held.value = link
    }

    /**
     * Segura os links até [isReady] dizer `true` (há sessão, a tela de atualização saiu). Sem isto, saem assim que
     * alguém entrega. Chamar de novo troca a condição.
     */
    public fun holdLinks(until: Flow<Boolean>) {
        readiness.value = until
    }

    /** Larga o link à espera: a sessão para a qual ele chegou acabou, e ele nunca abre na conta seguinte. */
    public fun discardHeldLink() {
        held.value = null
    }

    /**
     * Entrega cada link a [land] quando ele pode abrir, e o tira da espera na mesma hora. Roda até ser cancelada; quem
     * leva às abas é a casca delas (`ReceiveDeepLinks`, no módulo `compose`).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    public suspend fun deliver(land: (T) -> Unit) {
        combine(held, readiness.flatMapLatest { it }) { link, ready -> link.takeIf { ready } }
            .collect { link -> if (link != null && held.compareAndSet(link, null)) land(link) }
    }
}
