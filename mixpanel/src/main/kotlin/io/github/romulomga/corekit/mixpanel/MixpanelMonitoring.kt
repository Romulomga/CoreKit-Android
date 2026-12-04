package io.github.romulomga.corekit.mixpanel

import android.content.Context
import com.mixpanel.android.mpmetrics.MixpanelAPI
import io.github.romulomga.corekit.analytics.AnalyticsSink
import io.github.romulomga.corekit.analytics.AnalyticsValue
import io.github.romulomga.corekit.analytics.NoopAnalyticsSink
import io.github.romulomga.corekit.analytics.NoopSessionRecorder
import io.github.romulomga.corekit.analytics.PurchaseRevenue
import io.github.romulomga.corekit.analytics.SessionRecorder
import io.github.romulomga.corekit.analytics.UserSwitchSink
import org.json.JSONObject

/**
 * Liga o Mixpanel, gêmeo do `.mixpanel(token:)` do CoreKit iOS: com os eventos automáticos dele (primeira abertura,
 * atualização, sessões), atrás da chave do usuário. Para usar junto do Firebase, junte os dois destinos num
 * `CompositeAnalyticsSink`: cada um segue a chave.
 */
public object MixpanelMonitoring {
    /**
     * @param token o token do projeto; `null` ou vazio deixa o Mixpanel desligado, para um build sem o arquivo de
     *   segredos rodar.
     * @param collect a política do build (`CollectionPolicy.shouldCollect`); `false` não liga o SDK.
     * @param userEnabled a escolha salva do usuário. Desligada, nada sai, nem os eventos automáticos.
     * @param screenEvent como uma tela que a navegação registra chega ao Mixpanel: por padrão os nomes do Firebase
     *   (`screen_view` com `screen_name`); um app com relatórios em outro formato passa o dele.
     */
    public fun start(
        context: Context,
        token: String?,
        collect: Boolean,
        userEnabled: Boolean = true,
        screenEvent: MixpanelScreenEvent = MixpanelScreenEvent.STANDARD
    ): AnalyticsSink {
        if (!collect || token.isNullOrEmpty()) return NoopAnalyticsSink

        val mixpanel = MixpanelAPI.getInstance(context, token, !userEnabled, true)
        val switchCollection = { enabled: Boolean ->
            if (enabled) mixpanel.optInTracking() else mixpanel.optOutTracking()
        }

        // O opt-out fica gravado no aparelho: quem desligou e religou numa abertura anterior ficaria calado. Só se troca
        // o que difere do gravado: o SDK manda um evento `$opt_in` a cada `optInTracking()`, e chamá-lo em toda abertura
        // poria esse evento no projeto a cada uso (o gêmeo iOS faz o mesmo teste).
        syncStoredChoice(mixpanel.hasOptedOutTracking(), userEnabled, switchCollection)

        return UserSwitchSink(MixpanelAnalyticsSink(mixpanel, screenEvent), userEnabled, switchCollection)
    }

    /**
     * O [start] com a gravação de sessão do Mixpanel: o mesmo destino e o [SessionRecorder] que o app chama no trecho que
     * quer assistir. A gravação segue a mesma política e a mesma chave (desligada, nada grava; desligar no meio para) e a
     * mesma identidade (o `identify` e o `reset` do destino chegam a ela).
     *
     * @param replayOverMobileData `false` (o padrão do SDK) só envia no Wi-Fi; `true` envia também nos dados móveis.
     * @param maskAllText `true` (o padrão do SDK) cobre todo texto, e o vídeo só mostra o desenho da tela; `false` deixa o
     *   texto fixo legível, e todo dado da pessoa nas telas gravadas leva [sessionReplaySensitive]. Imagem e WebView
     *   ficam cobertas sempre.
     */
    public fun startWithReplay(
        context: Context,
        token: String?,
        collect: Boolean,
        userEnabled: Boolean = true,
        screenEvent: MixpanelScreenEvent = MixpanelScreenEvent.STANDARD,
        replayOverMobileData: Boolean = false,
        maskAllText: Boolean = true
    ): MixpanelSetup {
        if (!collect || token.isNullOrEmpty()) return MixpanelSetup(NoopAnalyticsSink, NoopSessionRecorder)

        val mixpanel = MixpanelAPI.getInstance(context, token, !userEnabled, true)
        val engine = MixpanelReplayEngine(context, token, mixpanel.distinctId, wifiOnly = !replayOverMobileData, maskAllText)
        val recorder = GatedSessionRecorder(engine, userEnabled)
        val switchCollection = { enabled: Boolean ->
            if (enabled) mixpanel.optInTracking() else mixpanel.optOutTracking()
            recorder.setEnabled(enabled)
        }

        syncStoredChoice(mixpanel.hasOptedOutTracking(), userEnabled, switchCollection)

        val sink = MixpanelAnalyticsSink(mixpanel, screenEvent, onIdentityChange = recorder::identify)

        return MixpanelSetup(UserSwitchSink(sink, userEnabled, switchCollection), recorder)
    }
}

/** O destino do Mixpanel e a gravação de sessão dele, montados juntos pelo [MixpanelMonitoring.startWithReplay]. */
public class MixpanelSetup(public val analytics: AnalyticsSink, public val recorder: SessionRecorder)

/**
 * Entra ou sai o usuário: [identify] ou [reset], e o `distinct_id` que fica depois vai a [onIdentityChange] (a gravação
 * de sessão não acompanha o Mixpanel sozinha).
 */
internal fun applyUserId(
    id: String?,
    identify: (String) -> Unit,
    reset: () -> Unit,
    distinctId: () -> String,
    onIdentityChange: (String) -> Unit
) {
    if (id == null) reset() else identify(id)

    onIdentityChange(distinctId())
}

/**
 * Leva a escolha salva do usuário ao opt-out gravado pelo SDK, chamando [switchCollection] só quando os dois diferem.
 */
internal fun syncStoredChoice(hasOptedOut: Boolean, userEnabled: Boolean, switchCollection: (Boolean) -> Unit) {
    if (hasOptedOut == userEnabled) switchCollection(userEnabled)
}

/** O único lugar que conhece o SDK do Mixpanel. */
public class MixpanelAnalyticsSink(
    private val mixpanel: MixpanelAPI,
    private val screenEvent: MixpanelScreenEvent = MixpanelScreenEvent.STANDARD,
    /** O `distinct_id` depois de cada [setUserId]: a gravação de sessão o recebe. */
    private val onIdentityChange: (String) -> Unit = {}
) : AnalyticsSink {
    override fun log(name: String, parameters: Map<String, Any>): Unit = mixpanel.track(name, JSONObject(mixpanelProperties(parameters)))

    /** O Mixpanel não tem evento de tela: o `screenEvent` do app diz qual. */
    override fun screen(name: String): Unit = mixpanel.track(screenEvent.event, JSONObject(screenEvent.properties(name)))

    /** Como super propriedade, que vai em todo evento seguinte: o par da propriedade de usuário do GA4. */
    override fun setUserProperty(name: String, value: String?) {
        if (value == null) mixpanel.unregisterSuperProperty(name) else mixpanel.registerSuperProperties(JSONObject(mapOf(name to value)))
    }

    /** Super propriedades com o tipo de cada uma: um booleano continua booleano. */
    override fun setUserProperties(properties: Map<String, AnalyticsValue>): Unit =
        mixpanel.registerSuperProperties(JSONObject(mixpanelValues(properties)))

    /** O perfil de pessoa do Mixpanel (`people.set`), no usuário identificado, com o tipo de cada valor. */
    override fun setUserProfile(properties: Map<String, AnalyticsValue>): Unit = mixpanel.people.set(JSONObject(mixpanelValues(properties)))

    /** O Mixpanel não é registro de falhas; os erros vão para o do app (Crashlytics). */
    override fun recordError(error: Throwable, context: String?): Unit = Unit

    /** A receita do Mixpanel mora no perfil de pessoa; nenhum app vende por ele ainda. Igual ao iOS. */
    override fun logPurchase(purchase: PurchaseRevenue): Unit = Unit

    /**
     * O `identify` junta os eventos anônimos deste aparelho ao usuário; o `reset` no logout começa um id anônimo novo,
     * para a próxima pessoa no aparelho não contar como a anterior.
     */
    override fun setUserId(id: String?) {
        applyUserId(id, mixpanel::identify, mixpanel::reset, { mixpanel.distinctId }, onIdentityChange)
    }
}

/**
 * O evento do Mixpanel em que uma tela vira: o nome dele e a propriedade que leva o nome da tela. O Mixpanel não tem
 * evento de tela, então o app escolhe o formato que os relatórios dele leem. Gêmeo do `MixpanelScreenEvent` do iOS.
 */
public data class MixpanelScreenEvent(val event: String, val nameKey: String) {
    /** O que vai com o evento da tela `name`. */
    public fun properties(name: String): Map<String, Any> = mapOf(nameKey to name)

    public companion object {
        /** Os nomes do Firebase (`screen_view` com `screen_name`), para uma tela se ler igual nos dois. */
        public val STANDARD: MixpanelScreenEvent = MixpanelScreenEvent("screen_view", "screen_name")
    }
}

/**
 * Os tipos ficam: uma propriedade que muda de tipo divide os relatórios do Mixpanel (um filtro numérico deixa de achar
 * o valor que virou texto). Diferente do Firebase, booleano vai como booleano. O que não for número, booleano ou texto
 * vira texto.
 */
internal fun mixpanelProperties(parameters: Map<String, Any>): Map<String, Any> = parameters.mapValues { (_, value) ->
    when (value) {
        is Number, is Boolean, is String -> value
        else -> value.toString()
    }
}

/** O valor com o tipo dele, como o Mixpanel o guarda. Igual ao `property(_:)` do motor do iOS. */
internal fun mixpanelValues(properties: Map<String, AnalyticsValue>): Map<String, Any> = properties.mapValues { (_, value) ->
    when (value) {
        is AnalyticsValue.Text -> value.value
        is AnalyticsValue.Integer -> value.value
        is AnalyticsValue.Decimal -> value.value
        is AnalyticsValue.Flag -> value.value
    }
}
