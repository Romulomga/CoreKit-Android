package io.github.romulomga.corekit.analytics

/**
 * Para onde os eventos vão (Firebase, Mixpanel, Logcat). O app mantém os seus eventos tipados e só o adaptador conhece
 * o SDK: trocar de serviço, ou desligar a coleta em debug, não toca em tela nenhuma.
 */
public interface AnalyticsSink {
    public fun log(name: String, parameters: Map<String, Any> = emptyMap())

    public fun screen(name: String)

    public fun setUserProperty(name: String, value: String?)

    /**
     * Várias propriedades duráveis com o tipo guardado, para o destino que guarda tipos (as super properties do
     * Mixpanel: um booleano continua booleano, e o relatório antigo que filtra por ele segue funcionando). O destino
     * que só aceita texto recebe cada uma como texto (`Flag(true)` → `"true"`), em ordem de nome: é o padrão. Gêmeo do
     * `setUserProperties` do iOS.
     */
    public fun setUserProperties(properties: Map<String, AnalyticsValue>) {
        properties.toSortedMap().forEach { (name, value) -> setUserProperty(name, value.text) }
    }

    /**
     * O perfil da pessoa logada, no destino que tem um (o `people.set` do Mixpanel). O que vai nele é decisão do app, que
     * responde por ela: diferente do [setUserId], é aqui que um app cujos relatórios já leem um nome ou um contato
     * continua mandando. Quem não tem perfil ignora. Gêmeo do `setUserProfile` do iOS.
     */
    public fun setUserProfile(properties: Map<String, AnalyticsValue>): Unit = Unit

    public fun recordError(error: Throwable, context: String? = null)

    /** A venda com valor e moeda, para os relatórios de receita do serviço; separada dos eventos de funil. */
    public fun logPurchase(purchase: PurchaseRevenue)

    /**
     * A chave do usuário ("Enviar estatísticas" nos Ajustes). O `UserSwitchSink` para de repassar e desliga a coleta do
     * SDK; quem não coleta ignora. Gêmeo do `setCollectionEnabled` do CoreKit iOS.
     */
    public fun setCollectionEnabled(enabled: Boolean): Unit = Unit

    /**
     * Quem usa o app, num app com conta: os serviços ligam eventos e falhas a esse id (o user ID do Firebase e do
     * Crashlytics, o `identify` do Mixpanel); `null` no logout esquece (o `reset` do Mixpanel). Um id opaco do servidor
     * do app, nunca e-mail, nome ou telefone. Gêmeo do `setUserID` do iOS.
     */
    public fun setUserId(id: String?): Unit = Unit

    /** Um valor que vai em todo relatório de falha seguinte (o plano, uma flag). Nunca o que o usuário digitou. */
    public fun setCrashKey(key: String, value: String): Unit = Unit

    /** Uma linha na trilha que o próximo relatório de falha leva ("abriu o editor"). Nunca o que o usuário digitou. */
    public fun addBreadcrumb(message: String): Unit = Unit
}

/**
 * Um valor de propriedade com o tipo dele, gêmeo do `AnalyticsValue` do iOS. Cada destino decide como o tipo viaja: o
 * Mixpanel guarda o booleano como booleano (uma propriedade que muda de tipo parte os painéis: um filtro numérico deixa
 * de ver `"3"`), e quem só aceita texto recebe o [text]. Os casos não se chamam `String`/`Int` para não esconder os tipos
 * do Kotlin.
 */
public sealed interface AnalyticsValue {
    /** O valor como texto, para o destino que só aceita texto (`Flag(true)` → `"true"`). */
    public val text: String

    public data class Text(val value: String) : AnalyticsValue {
        override val text: String get() = value
    }

    public data class Integer(val value: Long) : AnalyticsValue {
        override val text: String get() = value.toString()
    }

    public data class Decimal(val value: Double) : AnalyticsValue {
        override val text: String get() = value.toString()
    }

    public data class Flag(val value: Boolean) : AnalyticsValue {
        override val text: String get() = value.toString()
    }
}

/**
 * Uma venda confirmada, gêmea da `PurchaseRevenue` do iOS. O valor vai em centavos: nada de ponto flutuante no caminho do
 * dinheiro. Prefira o preço COBRADO (`ProProduct.chargedAtPurchaseCents` no `billing`: zero quando a compra começa com
 * teste grátis) ao de lista, que conta como receita uma venda que ainda não cobrou nada.
 */
public data class PurchaseRevenue(
    val itemId: String,
    val valueCents: Long,
    val currency: String,
    val transactionId: String? = null,
    val category: String = "pro",
    val itemName: String = itemId
)

/** O destino de quem não coleta: debug, testes e builds sem a configuração do serviço. */
public object NoopAnalyticsSink : AnalyticsSink {
    override fun log(name: String, parameters: Map<String, Any>): Unit = Unit

    override fun screen(name: String): Unit = Unit

    override fun setUserProperty(name: String, value: String?): Unit = Unit

    override fun recordError(error: Throwable, context: String?): Unit = Unit

    override fun logPurchase(purchase: PurchaseRevenue): Unit = Unit
}

/** Repassa cada chamada a vários destinos (por exemplo Logcat + o serviço real num build de homologação). */
public class CompositeAnalyticsSink(private val sinks: List<AnalyticsSink>) : AnalyticsSink {
    override fun log(name: String, parameters: Map<String, Any>): Unit = sinks.forEach { it.log(name, parameters) }

    override fun screen(name: String): Unit = sinks.forEach { it.screen(name) }

    override fun setUserProperty(name: String, value: String?): Unit = sinks.forEach { it.setUserProperty(name, value) }

    override fun setUserProperties(properties: Map<String, AnalyticsValue>): Unit = sinks.forEach { it.setUserProperties(properties) }

    override fun setUserProfile(properties: Map<String, AnalyticsValue>): Unit = sinks.forEach { it.setUserProfile(properties) }

    override fun recordError(error: Throwable, context: String?): Unit = sinks.forEach { it.recordError(error, context) }

    override fun logPurchase(purchase: PurchaseRevenue): Unit = sinks.forEach { it.logPurchase(purchase) }

    override fun setCollectionEnabled(enabled: Boolean): Unit = sinks.forEach { it.setCollectionEnabled(enabled) }

    override fun setUserId(id: String?): Unit = sinks.forEach { it.setUserId(id) }

    override fun setCrashKey(key: String, value: String): Unit = sinks.forEach { it.setCrashKey(key, value) }

    override fun addBreadcrumb(message: String): Unit = sinks.forEach { it.addBreadcrumb(message) }
}

/**
 * A chave do usuário diante de um destino: repassa enquanto ela está ligada e nada enquanto está desligada, e avisa o
 * SDK a cada virada ([switchCollection]: a coleta do Firebase e do Crashlytics fica gravada no aparelho). Um erro vai
 * só com a classe e a pilha, nunca com a mensagem (que pode citar o que o usuário digitou). O `FirebaseMonitoring` já o
 * monta; um app com outro serviço envolve o destino dele. Gêmeo do hub do CoreKit iOS.
 */
public class UserSwitchSink(private val delegate: AnalyticsSink, enabled: Boolean, private val switchCollection: (Boolean) -> Unit = {}) :
    AnalyticsSink {
    @Volatile
    public var isEnabled: Boolean = enabled
        private set

    /** O último id dado, entregue ao destino quando a chave volta a ligar: o app pode restaurar a sessão com ela desligada. */
    @Volatile
    private var userId: String? = null

    override fun log(name: String, parameters: Map<String, Any>) {
        if (isEnabled) delegate.log(name, parameters)
    }

    override fun screen(name: String) {
        if (isEnabled) delegate.screen(name)
    }

    override fun setUserProperty(name: String, value: String?) {
        if (isEnabled) delegate.setUserProperty(name, value)
    }

    /** Dadas com a chave desligada, não são reentregues quando ela volta, igual ao hub do iOS: só o id é. */
    override fun setUserProperties(properties: Map<String, AnalyticsValue>) {
        if (isEnabled) delegate.setUserProperties(properties)
    }

    override fun setUserProfile(properties: Map<String, AnalyticsValue>) {
        if (isEnabled) delegate.setUserProfile(properties)
    }

    override fun recordError(error: Throwable, context: String?) {
        if (isEnabled) delegate.recordError(error.withoutMessage(), context)
    }

    override fun logPurchase(purchase: PurchaseRevenue) {
        if (isEnabled) delegate.logPurchase(purchase)
    }

    override fun setUserId(id: String?) {
        userId = id

        if (isEnabled) delegate.setUserId(id)
    }

    override fun setCrashKey(key: String, value: String) {
        if (isEnabled) delegate.setCrashKey(key, value)
    }

    override fun addBreadcrumb(message: String) {
        if (isEnabled) delegate.addBreadcrumb(message)
    }

    override fun setCollectionEnabled(enabled: Boolean) {
        if (enabled == isEnabled) return

        isEnabled = enabled
        switchCollection(enabled)

        if (enabled) userId?.let(delegate::setUserId)
    }
}

/**
 * O erro sem a mensagem: a classe vira o texto, a pilha fica (é por ela que o Crashlytics agrupa), a causa sai (a
 * mensagem dela também pode citar dados).
 */
public fun Throwable.withoutMessage(): Throwable {
    val bare = RuntimeException(javaClass.name)
    bare.stackTrace = stackTrace
    return bare
}

/**
 * Quem coleta: só o build de loja em uso real. Cada instalação de desenvolvimento ou rodada de teste automatizado
 * viraria um `first_open` e um funil falso nos dados de produção. Gêmeo do `CollectionPolicy` do CoreKit iOS.
 */
public object CollectionPolicy {
    /**
     * [debugOptIn] é o pedido explícito de quem desenvolve para um build de debug coletar, para conferir os eventos (o
     * `--analytics-debug` do iOS). Com o Firebase, passe `FirebaseMonitoring.isDebugViewEnabled`: os eventos vão só
     * para o DebugView e ficam fora dos relatórios. A rodada automatizada nunca coleta, nem com ele.
     *
     * [debugBuildsCollect] faz todo build de debug coletar sem pedido (um app cujos testadores usam debug), como o
     * `CollectionPolicy(debugBuildsCollect:)` do iOS.
     */
    public fun shouldCollect(
        isDebugBuild: Boolean,
        isAutomatedRun: Boolean = false,
        debugOptIn: Boolean = false,
        debugBuildsCollect: Boolean = false
    ): Boolean = when {
        isAutomatedRun -> false
        isDebugBuild -> debugBuildsCollect || debugOptIn
        else -> true
    }
}
