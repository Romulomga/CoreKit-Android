package io.github.romulomga.corekit.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class ReminderTestApplication :
    Application(),
    ReminderConfiguration.Provider {
    override val reminderConfiguration = ReminderConfiguration(
        channels = listOf(
            ReminderChannel("maintenance", android.R.string.ok),
            ReminderChannel("documents", android.R.string.cancel, importance = NotificationManager.IMPORTANCE_LOW)
        ),
        smallIcon = android.R.drawable.ic_dialog_info
    )
}

/** No Android mínimo e num recente: o alarme, os canais e a permissão mudaram entre os dois. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], application = ReminderTestApplication::class)
class ReminderSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val clock = MutableClock(LocalDateTime.of(2026, 12, 26, 10, 0), ZoneId.of("America/Sao_Paulo"))

    private var isAppInForeground = false
    private val scheduler = ReminderScheduler(context, clock, Dispatchers.Unconfined) { isAppInForeground }

    // O que fica armado

    @Test
    fun `only the next one is armed, and ringing arms the one after it`() {
        replaceAll(reminder("a", march(31)), reminder("b", march(21)))

        assertEquals(listOf(instant(march(21))), armed())

        clock.now = march(21)
        deliverDue()

        assertEquals(listOf("b"), shown().map { it.tag })
        assertEquals(listOf(instant(march(31))), armed())

        clock.now = march(31).plusMinutes(12)
        deliverDue()

        assertEquals(setOf("a", "b"), shown().map { it.tag }.toSet())
        assertEquals(emptyList<Long>(), armed())
    }

    @Test
    fun `what is past or right now is not scheduled`() {
        replaceAll(reminder("yesterday", clock.now.minusDays(1)), reminder("now", clock.now), reminder("soon", clock.now.plusMinutes(1)))

        assertEquals(listOf(instant(clock.now.plusMinutes(1))), armed())

        clock.now = clock.now.plusMinutes(1)
        deliverDue()

        assertEquals(listOf("soon"), shown().map { it.tag })
    }

    @Test
    fun `replacing leaves nothing of the old list`() {
        replaceAll(reminder("old", march(1)))
        replaceAll(reminder("new", march(31)))

        assertEquals(listOf(instant(march(31))), armed())

        replaceAll()
        clock.now = march(31)
        deliverDue()

        assertEquals(emptyList<Long>(), armed())
        assertEquals(emptyList<String>(), shown().map { it.tag })
    }

    @Test
    fun `the same id twice is one reminder, the last`() {
        replaceAll(reminder("a", march(1)), reminder("a", march(31)))

        assertEquals(listOf(instant(march(31))), armed())
    }

    /** O sistema reserva o alarme exato a despertador e agenda, e a Play recusa quem o pede sem ser um. */
    @Test
    fun `the alarm is not exact and asks for no special permission`() {
        replaceAll(reminder("a", march(31)))

        val alarm = shadowOf(alarms).scheduledAlarms.single()
        val requested = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        ).requestedPermissions.orEmpty()

        assertTrue(alarm.isAllowWhileIdle)
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.getType())
        assertTrue(alarm.windowLengthMs != 0L)
        assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in requested)
        assertFalse(requested.any { "EXACT_ALARM" in it })
    }

    // Quando o sistema perde o alarme ou muda a hora

    @Test
    fun `what fell due with the phone off comes out at once, and the rest waits`() {
        replaceAll(reminder("a", march(1)), reminder("b", march(2)), reminder("c", march(31)))

        clock.now = march(3)
        deliverDue()

        assertEquals(setOf("a", "b"), shown().map { it.tag }.toSet())
        assertEquals(listOf(instant(march(31))), armed())
    }

    /** 9h é 9h de onde a pessoa está. */
    @Test
    fun `in another time zone it rings at the same time on the wall`() {
        replaceAll(reminder("a", march(31)))

        clock.zoneId = ZoneId.of("Europe/Madrid")
        deliverDue()

        assertEquals(listOf(march(31).atZone(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()), armed())
    }

    /** Pelo caminho de verdade: o broadcast do sistema, o receptor do manifesto e o relógio do aparelho. */
    @Test
    fun `every event that loses the alarm, and the alarm itself, wake the receiver`() {
        val events = ReminderReceiver.SYSTEM_ACTIONS.map(::Intent) +
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_DUE)

        events.forEach { event ->
            clock.now = LocalDateTime.of(2020, 1, 1, 8, 0)
            replaceAll(reminder("due", LocalDateTime.of(2020, 1, 1, 9, 0)))
            notifications.cancelAll()

            context.sendBroadcast(event)

            waitUntil("${event.action}") { shown().map { it.tag } == listOf("due") }
        }
    }

    @Test
    fun `no other app can wake the receiver`() {
        val receiver = context.packageManager.getReceiverInfo(ComponentName(context, ReminderReceiver::class.java), 0)

        assertFalse(receiver.exported)
    }

    // O que a pessoa vê

    @Test
    fun `the notification has the text and goes through its channel`() {
        replaceAll(reminder("oil", march(31), category = "documents"))
        clock.now = march(31)
        deliverDue()

        val notification = shown().single().notification

        assertEquals("Title oil", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Body oil", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("documents", notification.channelId)
        assertEquals(android.R.drawable.ic_dialog_info, notification.smallIcon.resId)
        assertEquals(context.getString(android.R.string.ok), notifications.getNotificationChannel("maintenance").name)
        assertEquals(NotificationManager.IMPORTANCE_LOW, notifications.getNotificationChannel("documents").importance)
    }

    /** Como no iOS: quem está olhando para o app já vê o que o lembrete diria. */
    @Test
    fun `with the app on the screen a reminder is used up without showing`() {
        replaceAll(reminder("a", march(21)), reminder("b", march(31)))

        isAppInForeground = true
        clock.now = march(21)
        deliverDue()
        isAppInForeground = false
        deliverDue()

        assertEquals(emptyList<String>(), shown().map { it.tag })
        assertEquals(listOf(instant(march(31))), armed())
    }

    @Test
    fun `a tap opens the app at the link, each reminder at its own`() {
        val entry = ComponentName(context, "com.acme.MainActivity")

        shadowOf(context.packageManager).run {
            addActivityIfNotPresent(entry)
            addIntentFilterForActivity(entry, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }

        replaceAll(
            reminder("oil", march(31), link = "acme://vehicle/1"),
            reminder("tires", march(31), link = "acme://vehicle/2"),
            reminder("plain", march(31)),
            reminder("plain too", march(31))
        )
        clock.now = march(31)
        deliverDue()

        val opened = shown().associate { it.tag to shadowOf(it.notification.contentIntent).savedIntent }

        assertEquals(Uri.parse("acme://vehicle/1"), opened.getValue("oil").data)
        assertEquals(Uri.parse("acme://vehicle/2"), opened.getValue("tires").data)
        assertEquals(entry, opened.getValue("oil").component)
        assertEquals(opened.keys, opened.values.map { ReminderTap.of(it)?.id }.toSet())
        assertEquals(ReminderTap("oil", "maintenance", "acme://vehicle/1"), ReminderTap.of(opened.getValue("oil")))
        assertNull(ReminderTap.of(Intent(Intent.ACTION_MAIN)))
        assertNull(ReminderTap.of(null))
    }

    /** O Android descarta calado a notificação de um canal que não existe. */
    @Test
    fun `a category without a channel fails at once`() {
        assertThrows(IllegalArgumentException::class.java) { replaceAll(reminder("a", march(31), category = "typo")) }
    }

    // Permissão

    @Test
    fun `without permission nothing stays scheduled`() {
        replaceAll(reminder("old", march(1)))
        shadowOf(notifications).setNotificationsEnabled(false)
        replaceAll(reminder("new", march(31)))

        assertEquals(emptyList<Long>(), armed())

        shadowOf(notifications).setNotificationsEnabled(true)
        clock.now = march(31)
        deliverDue()

        assertEquals(emptyList<String>(), shown().map { it.tag })
    }

    @Test
    @Config(sdk = [26])
    fun `before Android 13 there is no question, so off means the person turned it off`() {
        assertEquals(ReminderPermission.ALLOWED, permission())

        shadowOf(notifications).setNotificationsEnabled(false)

        assertEquals(ReminderPermission.DENIED, permission())
    }

    /** Fechar o pedido com Voltar volta "negado" igual a uma recusa; só o `rationale` separa os dois. */
    @Test
    @Config(sdk = [33, 35])
    fun `closing the system's question with Back is not a no`() = runBlocking {
        shadowOf(notifications).setNotificationsEnabled(false)

        assertEquals(ReminderPermission.NOT_ASKED, permission())

        scheduler.permissionAnswered(granted = false, rationaleBefore = false, rationaleAfter = false)
        assertEquals(ReminderPermission.NOT_ASKED, permission())

        scheduler.permissionAnswered(granted = false, rationaleBefore = false, rationaleAfter = true)
        assertEquals(ReminderPermission.DENIED, permission())

        replaceAll()
        assertEquals(ReminderPermission.DENIED, permission())
    }

    // O arquivo

    @Test
    fun `the list stays out of the system backup, and an unreadable one is an empty one`() {
        replaceAll(reminder("a", march(31)))

        val file = File(context.noBackupFilesDir, "corekit-reminders.json")
        assertTrue(file.exists())

        val noDate = """{"reminders":[{"id":"a","category":"maintenance","title":"","body":"","fireAt":"tomorrow"}]}"""

        listOf("{\"reminders\":[{", "[]", "", noDate).forEach { damaged ->
            file.writeText(damaged)
            deliverDue()

            assertEquals(emptyList<Long>(), armed())
        }
    }

    // O dublê

    @Test
    fun `the double keeps every list and answers like the system`() = runBlocking {
        val double = RecordingReminderScheduler(ReminderPermission.NOT_ASKED)

        double.replaceAll(listOf(reminder("a", march(1))))
        double.replaceAll(listOf(reminder("b", march(1))))

        assertEquals(listOf(listOf("a"), listOf("b")), double.replacements.map { list -> list.map(Reminder::id) })
        assertEquals(listOf("b"), double.scheduled.map(Reminder::id))

        double.permissionAnswered(granted = false, rationaleBefore = false, rationaleAfter = false)
        assertEquals(ReminderPermission.NOT_ASKED, double.permission())

        double.permissionAnswered(granted = false, rationaleBefore = false, rationaleAfter = true)
        assertEquals(ReminderPermission.DENIED, double.permission())

        double.permissionAnswered(granted = true, rationaleBefore = true, rationaleAfter = false)
        assertEquals(ReminderPermission.ALLOWED, double.permission())
    }

    // Ajuda

    private fun replaceAll(vararg reminders: Reminder) = runBlocking { scheduler.replaceAll(reminders.toList()) }

    private fun deliverDue() = runBlocking { scheduler.deliverDue() }

    private fun permission(): ReminderPermission = runBlocking { scheduler.permission() }

    private fun reminder(id: String, fireAt: LocalDateTime, category: String = "maintenance", link: String? = null) =
        Reminder(id, category, "Title $id", "Body $id", fireAt, link)

    private fun march(day: Int): LocalDateTime = LocalDateTime.of(2027, 3, day, 9, 0)

    private fun instant(time: LocalDateTime): Long = time.atZone(clock.zoneId).toInstant().toEpochMilli()

    private fun armed(): List<Long> = shadowOf(alarms).scheduledAlarms.map { it.triggerAtMs }

    private fun shown(): List<StatusBarNotification> = notifications.activeNotifications.toList()

    /** O receptor trabalha noutra thread: espera pela condição, e falha dizendo qual, em vez de dormir um tempo fixo. */
    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000

        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.nanoTime() < deadline) { "never happened: $what" }
            Thread.yield()
        }
    }

    private class MutableClock(var now: LocalDateTime, var zoneId: ZoneId) : Clock() {
        override fun getZone(): ZoneId = zoneId

        override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)

        override fun instant(): Instant = now.atZone(zoneId).toInstant()
    }
}
