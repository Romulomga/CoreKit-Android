package io.github.romulomga.corekit.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserSwitchSinkTest {
    private val recorded = RecordingSink()
    private val switches = mutableListOf<Boolean>()

    @Test
    fun `switched off at launch nothing goes out`() {
        val sink = UserSwitchSink(recorded, enabled = false) { switches += it }

        sink.log("first_open")
        sink.screen("home")

        assertTrue(recorded.events.isEmpty())
        assertTrue(recorded.screens.isEmpty())
        assertTrue(switches.isEmpty())
    }

    @Test
    fun `switched off and back on the SDK is told each time and events resume`() {
        val sink = UserSwitchSink(recorded, enabled = true) { switches += it }

        sink.setCollectionEnabled(false)
        sink.log("while_off")
        sink.setCollectionEnabled(true)
        sink.log("back_on")

        assertEquals(listOf(false, true), switches)
        assertEquals(listOf("back_on"), recorded.events)
    }

    @Test
    fun `the same position twice tells the SDK once`() {
        val sink = UserSwitchSink(recorded, enabled = true) { switches += it }

        sink.setCollectionEnabled(true)
        sink.setCollectionEnabled(false)
        sink.setCollectionEnabled(false)

        assertEquals(listOf(false), switches)
        assertFalse(sink.isEnabled)
    }

    @Test
    fun `an error travels without its message`() {
        val sink = UserSwitchSink(recorded, enabled = true)

        sink.recordError(IllegalStateException("Maria da Silva, CPF 123"), context = "save")

        val error = recorded.errors.single()
        assertEquals("java.lang.IllegalStateException", error.message)
        assertTrue(error.stackTrace.isNotEmpty())
        assertEquals(null, error.cause)
    }

    @Test
    fun `the composite passes the switch to every sink`() {
        val other = RecordingSink()
        val composite = CompositeAnalyticsSink(listOf(UserSwitchSink(recorded, true) { switches += it }, other))

        composite.setCollectionEnabled(false)

        assertEquals(listOf(false), switches)
        assertEquals(listOf(false), other.switches)
    }

    @Test
    fun `the user and the crash trail go out while the switch is on`() {
        val sink = UserSwitchSink(recorded, enabled = true)

        sink.setUserId("user-7f3a")
        sink.setCrashKey("plan", "pro")
        sink.addBreadcrumb("abriu o editor")
        sink.setUserId(null)

        assertEquals(listOf("user-7f3a", null), recorded.userIds)
        assertEquals(mapOf("plan" to "pro"), recorded.crashKeys)
        assertEquals(listOf("abriu o editor"), recorded.breadcrumbs)
    }

    /** A sessão restaurada com a chave desligada: o id chega quando ela volta a ligar, e nada mais é reenviado. */
    @Test
    fun `an id given while switched off reaches the service when it comes back on`() {
        val sink = UserSwitchSink(recorded, enabled = false)

        sink.setUserId("user-9b21")
        sink.setCrashKey("plan", "free")

        assertTrue(recorded.userIds.isEmpty())

        sink.setCollectionEnabled(true)

        assertEquals(listOf<String?>("user-9b21"), recorded.userIds)
        assertTrue(recorded.crashKeys.isEmpty())
    }

    @Test
    fun `the composite hands the user to every sink`() {
        val other = RecordingSink()

        CompositeAnalyticsSink(listOf(recorded, other)).setUserId("user-7f3a")

        assertEquals(listOf<String?>("user-7f3a"), recorded.userIds)
        assertEquals(listOf<String?>("user-7f3a"), other.userIds)
    }

    @Test
    fun `typed properties and the profile reach the service with their types while the switch is on`() {
        val sink = UserSwitchSink(recorded, enabled = true)

        sink.setUserProperties(mapOf("is_notification_enabled" to AnalyticsValue.Flag(true), "visits" to AnalyticsValue.Integer(3)))
        sink.setUserProfile(mapOf("\$name" to AnalyticsValue.Text("Ana")))

        assertEquals(
            listOf(mapOf("is_notification_enabled" to AnalyticsValue.Flag(true), "visits" to AnalyticsValue.Integer(3))),
            recorded.typed
        )
        assertEquals(listOf(mapOf("\$name" to AnalyticsValue.Text("Ana"))), recorded.profiles)
    }

    /** Como o hub do iOS: só o id é reentregue quando a chave religa. */
    @Test
    fun `typed properties and the profile given while switched off never go out`() {
        val sink = UserSwitchSink(recorded, enabled = false)

        sink.setUserProperties(mapOf("is_pro" to AnalyticsValue.Flag(false)))
        sink.setUserProfile(mapOf("user_id" to AnalyticsValue.Text("user-7f3a")))
        sink.setCollectionEnabled(true)

        assertTrue(recorded.typed.isEmpty())
        assertTrue(recorded.profiles.isEmpty())
    }

    @Test
    fun `the composite hands typed properties and the profile to every sink`() {
        val other = RecordingSink()
        val composite = CompositeAnalyticsSink(listOf(recorded, other))

        composite.setUserProperties(mapOf("is_pro" to AnalyticsValue.Flag(true)))
        composite.setUserProfile(mapOf("user_id" to AnalyticsValue.Text("user-7f3a")))

        listOf(recorded, other).forEach {
            assertEquals(listOf(mapOf("is_pro" to AnalyticsValue.Flag(true))), it.typed)
            assertEquals(listOf(mapOf("user_id" to AnalyticsValue.Text("user-7f3a"))), it.profiles)
        }
    }

    /** O Firebase e todo destino que só aceita texto: cada uma como texto, em ordem de nome, como o padrão do iOS. */
    @Test
    fun `a text-only service gets each typed property as text in name order and no profile`() {
        val textOnly = TextOnlySink()

        UserSwitchSink(textOnly, enabled = true).setUserProperties(
            mapOf(
                "visits" to AnalyticsValue.Integer(3),
                "is_pro" to AnalyticsValue.Flag(true),
                "plan" to AnalyticsValue.Text("yearly"),
                "ratio" to AnalyticsValue.Decimal(0.5)
            )
        )
        textOnly.setUserProfile(mapOf("\$name" to AnalyticsValue.Text("Ana")))

        assertEquals(listOf("is_pro" to "true", "plan" to "yearly", "ratio" to "0.5", "visits" to "3"), textOnly.properties)
    }
}

/** Sobrescreve só o obrigatório, como um destino escrito antes das propriedades tipadas. */
private class TextOnlySink : AnalyticsSink {
    val properties = mutableListOf<Pair<String, String?>>()

    override fun log(name: String, parameters: Map<String, Any>): Unit = Unit

    override fun screen(name: String): Unit = Unit

    override fun setUserProperty(name: String, value: String?) {
        properties += name to value
    }

    override fun recordError(error: Throwable, context: String?): Unit = Unit

    override fun logPurchase(purchase: PurchaseRevenue): Unit = Unit
}

private class RecordingSink : AnalyticsSink {
    val events = mutableListOf<String>()
    val screens = mutableListOf<String>()
    val errors = mutableListOf<Throwable>()
    val switches = mutableListOf<Boolean>()

    override fun log(name: String, parameters: Map<String, Any>) {
        events += name
    }

    override fun screen(name: String) {
        screens += name
    }

    override fun setUserProperty(name: String, value: String?): Unit = Unit

    override fun recordError(error: Throwable, context: String?) {
        errors += error
    }

    override fun logPurchase(purchase: PurchaseRevenue): Unit = Unit

    override fun setCollectionEnabled(enabled: Boolean) {
        switches += enabled
    }

    val userIds = mutableListOf<String?>()
    val crashKeys = mutableMapOf<String, String>()
    val breadcrumbs = mutableListOf<String>()
    val typed = mutableListOf<Map<String, AnalyticsValue>>()
    val profiles = mutableListOf<Map<String, AnalyticsValue>>()

    override fun setUserProperties(properties: Map<String, AnalyticsValue>) {
        typed += properties
    }

    override fun setUserProfile(properties: Map<String, AnalyticsValue>) {
        profiles += properties
    }

    override fun setUserId(id: String?) {
        userIds += id
    }

    override fun setCrashKey(key: String, value: String) {
        crashKeys[key] = value
    }

    override fun addBreadcrumb(message: String) {
        breadcrumbs += message
    }
}
