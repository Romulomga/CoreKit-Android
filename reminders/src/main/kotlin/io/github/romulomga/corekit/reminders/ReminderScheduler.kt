package io.github.romulomga.corekit.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.romulomga.corekit.SystemZoneClock
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** O que uma tela ou um repositório pede aos lembretes; o teste entrega o [RecordingReminderScheduler]. */
public interface ReminderScheduling {
    public suspend fun permission(): ReminderPermission

    /**
     * Conta a resposta ao pedido do sistema (`RequestPermission` com `POST_NOTIFICATIONS`, Android 13+), que é da tela.
     *
     * Fechar o pedido com Voltar também volta "negado", mas não é resposta: o Android não guarda nada e pergunta de novo.
     * Contado como recusa, o app mandaria para os ajustes do sistema quem nunca disse não. Uma recusa de verdade deixa o
     * `shouldShowRequestPermissionRationale` verdadeiro (a primeira) ou já o encontra assim (a segunda).
     */
    public suspend fun permissionAnswered(granted: Boolean, rationaleBefore: Boolean, rationaleAfter: Boolean)

    /** Faz de [reminders] os únicos pendentes. */
    public suspend fun replaceAll(reminders: List<Reminder>)
}

/**
 * Notificações locais a partir de uma lista só: o app calcula todo lembrete que quer agora e entrega todos. Gêmeo do
 * `ReminderScheduler` do CoreKit iOS.
 *
 * Agendar um por um é o que dá errado: um registro muda, e em algum lugar um lembrete do valor antigo ainda espera para
 * tocar. Trocar tudo a cada mudança, e quando o app abre, não deixa nada para esquecer.
 *
 * - A lista fica num arquivo, com os textos, e só o próximo é armado, num alarme não exato: sem permissão especial, e o
 *   sistema pode atrasá-lo alguns minutos. Quando ele toca, arma o seguinte.
 * - O Android esquece o alarme quando reinicia; a hora de parede muda de instante com o fuso e com o relógio. Nos três casos,
 *   e na atualização do app, a lista é refeita sozinha, e o que venceu com o aparelho desligado sai na hora, como no iOS.
 * - Com o app aberto na tela, o lembrete é consumido sem aparecer, também como no iOS.
 * - Sem permissão nada fica agendado: ligada de novo nos ajustes do sistema, uma lista velha tocaria sozinha.
 *
 * O `Application` implementa [ReminderConfiguration.Provider].
 */
public class ReminderScheduler internal constructor(
    private val context: Context,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val isAppInForeground: () -> Boolean
) : ReminderScheduling {
    public constructor(context: Context, clock: Clock = SystemZoneClock, io: CoroutineDispatcher = Dispatchers.IO) : this(
        context.applicationContext,
        clock,
        io,
        { ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
    )

    private val configuration: ReminderConfiguration = checkNotNull(context.applicationContext as? ReminderConfiguration.Provider) {
        "the Application has to implement ReminderConfiguration.Provider"
    }.reminderConfiguration

    private val store = ReminderStore(context)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    override suspend fun permission(): ReminderPermission = exclusively { permission(store.read()) }

    override suspend fun permissionAnswered(granted: Boolean, rationaleBefore: Boolean, rationaleAfter: Boolean) {
        if (granted || rationaleBefore || rationaleAfter) exclusively { store.write(store.read().copy(isAnswered = true)) }
    }

    override suspend fun replaceAll(reminders: List<Reminder>) {
        val categories = configuration.channels.map(ReminderChannel::category)

        // Sem canal, o Android descarta a notificação calado.
        reminders.forEach { require(it.category in categories) { "no channel for the category ${it.category}" } }

        exclusively {
            val stored = store.read()
            val now = LocalDateTime.now(clock)
            val upcoming = if (permission(stored) == ReminderPermission.ALLOWED) {
                reminders.filter { it.fireAt > now }.associateBy(Reminder::id).values.sortedWith(compareBy(Reminder::fireAt, Reminder::id))
            } else {
                emptyList()
            }

            createChannels()
            keep(stored, upcoming)
        }
    }

    /** O alarme tocou, ou o sistema perdeu ou mudou a régua dele: mostra o que venceu e arma o próximo. */
    internal suspend fun deliverDue(): Unit = exclusively {
        val stored = store.read()
        val now = LocalDateTime.now(clock)
        val (due, upcoming) = stored.reminders.partition { it.fireAt <= now }

        if (!isAppInForeground()) due.forEach(::show)

        keep(stored, upcoming)
    }

    private fun permission(stored: StoredReminders): ReminderPermission = when {
        notifications.areNotificationsEnabled() -> ReminderPermission.ALLOWED

        // Até o 12L não há pedido: desligada, só pode ter sido a pessoa.
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !stored.isAnswered -> ReminderPermission.NOT_ASKED

        else -> ReminderPermission.DENIED
    }

    private fun keep(stored: StoredReminders, upcoming: List<Reminder>) {
        store.write(stored.copy(reminders = upcoming))

        val alarm = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_DUE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val next = upcoming.firstOrNull()

        if (next == null) {
            alarms.cancel(alarm)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.fireAt.atZone(clock.zone).toInstant().toEpochMilli(), alarm)
        }
    }

    /** Repetir é de propósito: é o que troca o nome dos canais quando o idioma do aparelho muda. */
    private fun createChannels() = notifications.createNotificationChannels(
        configuration.channels.map { channel ->
            NotificationChannel(channel.category, context.getString(channel.name), channel.importance).apply {
                description = channel.description?.let(context::getString)
            }
        }
    )

    private fun show(reminder: Reminder) {
        val notification = Notification.Builder(context, reminder.category)
            .setSmallIcon(configuration.smallIcon)
            .setContentTitle(reminder.title)
            .setContentText(reminder.body)
            .setStyle(Notification.BigTextStyle().bigText(reminder.body))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openIntent(reminder))

        configuration.color?.let(notification::setColor)
        notifications.notify(reminder.id, 0, notification.build())
    }

    private fun openIntent(reminder: Reminder): PendingIntent? = configuration.openIntent(context, reminder)?.let {
        PendingIntent.getActivity(
            context,
            0,
            ReminderTap.mark(it, reminder).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /** O app e o receptor têm cada um o seu objeto sobre o mesmo arquivo e o mesmo alarme: a trava é do processo. */
    private suspend fun <T> exclusively(block: () -> T): T = withContext(io) { lock.withLock { block() } }

    private companion object {
        val lock = Mutex()
    }
}
