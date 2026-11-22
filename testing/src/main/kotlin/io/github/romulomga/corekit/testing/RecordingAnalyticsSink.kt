package io.github.romulomga.corekit.testing

import io.github.romulomga.corekit.analytics.AnalyticsSink
import io.github.romulomga.corekit.analytics.AnalyticsValue
import io.github.romulomga.corekit.analytics.PurchaseRevenue

/**
 * Um [AnalyticsSink] que guarda o que recebe, para o teste do app conferir os eventos sem um gravador próprio em cada
 * repositório. Gêmeo do `RecordingAnalyticsClient` do CoreKitTesting do iOS:
 *
 * ```
 * val analytics = RecordingAnalyticsSink()
 * val viewModel = PaywallViewModel(analytics)
 * ...
 * assertEquals(listOf("purchase_complete"), analytics.eventNames)
 * ```
 *
 * Seguro entre threads: o código testado pode registrar fora da principal.
 */
public class RecordingAnalyticsSink : AnalyticsSink {
    public data class Event(val name: String, val parameters: Map<String, Any> = emptyMap())

    /** O erro como chegou (o `UserSwitchSink` já tira a mensagem antes) e onde aconteceu. */
    public data class RecordedError(val error: Throwable, val context: String?)

    private val lock = Any()
    private val recordedEvents = mutableListOf<Event>()
    private val recordedScreens = mutableListOf<String>()
    private val recordedUserProperties = mutableMapOf<String, String>()
    private val recordedTypedUserProperties = mutableMapOf<String, AnalyticsValue>()
    private val recordedProfiles = mutableListOf<Map<String, AnalyticsValue>>()
    private val recordedErrors = mutableListOf<RecordedError>()
    private val recordedPurchases = mutableListOf<PurchaseRevenue>()
    private val recordedCollectionChanges = mutableListOf<Boolean>()
    private val recordedUserIds = mutableListOf<String?>()
    private val recordedCrashKeys = mutableMapOf<String, String>()
    private val recordedBreadcrumbs = mutableListOf<String>()

    public val events: List<Event> get() = synchronized(lock) { recordedEvents.toList() }

    public val eventNames: List<String> get() = events.map { it.name }

    public val screens: List<String> get() = synchronized(lock) { recordedScreens.toList() }

    /** O valor atual de cada propriedade em texto ([setUserProperty]); a que recebeu `null` some. */
    public val userProperties: Map<String, String> get() = synchronized(lock) { recordedUserProperties.toMap() }

    /** O valor atual de cada propriedade dada com o tipo ([setUserProperties]). */
    public val typedUserProperties: Map<String, AnalyticsValue> get() = synchronized(lock) { recordedTypedUserProperties.toMap() }

    /** Cada [setUserProfile], em ordem. */
    public val profiles: List<Map<String, AnalyticsValue>> get() = synchronized(lock) { recordedProfiles.toList() }

    public val errors: List<RecordedError> get() = synchronized(lock) { recordedErrors.toList() }

    public val purchases: List<PurchaseRevenue> get() = synchronized(lock) { recordedPurchases.toList() }

    /** Cada virada da chave do usuário, em ordem. */
    public val collectionChanges: List<Boolean> get() = synchronized(lock) { recordedCollectionChanges.toList() }

    /** A última posição da chave; `null` se ela nunca virou. */
    public val collectionEnabled: Boolean? get() = collectionChanges.lastOrNull()

    /** Cada [setUserId], em ordem (`null` é o logout). */
    public val userIds: List<String?> get() = synchronized(lock) { recordedUserIds.toList() }

    public val crashKeys: Map<String, String> get() = synchronized(lock) { recordedCrashKeys.toMap() }

    public val breadcrumbs: List<String> get() = synchronized(lock) { recordedBreadcrumbs.toList() }

    override fun log(name: String, parameters: Map<String, Any>): Unit = synchronized(lock) {
        recordedEvents += Event(name, parameters)
    }

    override fun screen(name: String): Unit = synchronized(lock) {
        recordedScreens += name
    }

    override fun setUserProperty(name: String, value: String?): Unit = synchronized(lock) {
        if (value == null) recordedUserProperties.remove(name) else recordedUserProperties[name] = value
    }

    override fun setUserProperties(properties: Map<String, AnalyticsValue>): Unit = synchronized(lock) {
        recordedTypedUserProperties.putAll(properties)
    }

    override fun setUserProfile(properties: Map<String, AnalyticsValue>): Unit = synchronized(lock) {
        recordedProfiles += properties
    }

    override fun recordError(error: Throwable, context: String?): Unit = synchronized(lock) {
        recordedErrors += RecordedError(error, context)
    }

    override fun logPurchase(purchase: PurchaseRevenue): Unit = synchronized(lock) {
        recordedPurchases += purchase
    }

    override fun setCollectionEnabled(enabled: Boolean): Unit = synchronized(lock) {
        recordedCollectionChanges += enabled
    }

    override fun setUserId(id: String?): Unit = synchronized(lock) {
        recordedUserIds += id
    }

    override fun setCrashKey(key: String, value: String): Unit = synchronized(lock) {
        recordedCrashKeys[key] = value
    }

    override fun addBreadcrumb(message: String): Unit = synchronized(lock) {
        recordedBreadcrumbs += message
    }
}
