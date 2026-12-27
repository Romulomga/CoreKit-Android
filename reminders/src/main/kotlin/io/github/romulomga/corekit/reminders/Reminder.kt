package io.github.romulomga.corekit.reminders

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.LocalDateTime

/**
 * Uma notificação que o app quer mostrar numa hora dada. Gêmeo do `Reminder` do CoreKit iOS.
 *
 * O texto é definitivo: a pessoa lê o que foi escrito ao agendar, no idioma daquele momento.
 */
public data class Reminder(
    /** Único entre os lembretes do app. Agendar o mesmo id troca o anterior. */
    val id: String,
    /** De que tipo é (`maintenance`, `documents`): o canal que a pessoa pode silenciar, um [ReminderChannel.category]. */
    val category: String,
    val title: String,
    val body: String,
    /** Hora de parede, sem fuso: um lembrete das 9h toca às 9h de onde a pessoa estiver. */
    val fireAt: LocalDateTime,
    /** O que abrir no toque, em geral um link do próprio app. */
    val link: String? = null
)

/** Se o app pode mostrar notificações. */
public enum class ReminderPermission {
    /** Android 13+ e a pessoa ainda não respondeu: o app ainda pode explicar antes de o sistema perguntar. */
    NOT_ASKED,

    /** Recusada, ou desligada depois: só os ajustes do sistema trazem de volta. */
    DENIED,

    ALLOWED
}

/** Um canal do sistema, com o nome no idioma do aparelho. */
public data class ReminderChannel(
    /** O [Reminder.category] que sai por ele. Não mude depois de publicado: vira outro canal, e quem silenciou volta a ouvir. */
    val category: String,
    /** O recurso de texto do nome que a pessoa vê nos ajustes do sistema. */
    val name: Int,
    val description: Int? = null,
    val importance: Int = NotificationManager.IMPORTANCE_DEFAULT
)

/** O que é do app em cada lembrete. */
public class ReminderConfiguration(
    public val channels: List<ReminderChannel>,
    /** O desenho da barra de status: branco sobre transparente. */
    public val smallIcon: Int,
    public val color: Int? = null,
    /** O que o toque abre. O padrão é a tela de entrada do app, com o [Reminder.link] em `intent.data`. */
    public val openIntent: (Context, Reminder) -> Intent? = { context, reminder ->
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.setData(reminder.link?.let(Uri::parse))
    }
) {
    /**
     * Implemente no `Application`: um lembrete vence, ou o aparelho reinicia, com o app fechado, e o sistema acorda o
     * processo sem passar por tela nenhuma.
     */
    public interface Provider {
        public val reminderConfiguration: ReminderConfiguration
    }
}

/** O lembrete que a pessoa tocou, lido de volta da intent que abriu o app. */
public data class ReminderTap(val id: String, val category: String, val link: String?) {
    public companion object {
        /** `null` quando a intent não veio de um lembrete. */
        public fun of(intent: Intent?): ReminderTap? {
            val id = intent?.getStringExtra(EXTRA_ID) ?: return null
            val category = intent.getStringExtra(EXTRA_CATEGORY) ?: return null

            return ReminderTap(id, category, intent.getStringExtra(EXTRA_LINK))
        }

        internal fun mark(intent: Intent, reminder: Reminder): Intent = intent
            // Os extras não contam na comparação de dois PendingIntent: sem uma ação por lembrete, o segundo trocaria o
            // destino do primeiro.
            .setAction("$ACTION_OPEN.${reminder.id}")
            .putExtra(EXTRA_ID, reminder.id)
            .putExtra(EXTRA_CATEGORY, reminder.category)
            .putExtra(EXTRA_LINK, reminder.link)

        private const val ACTION_OPEN = "corekit.reminder.OPEN"
        private const val EXTRA_ID = "corekit.reminder.id"
        private const val EXTRA_CATEGORY = "corekit.reminder.category"
        private const val EXTRA_LINK = "corekit.reminder.link"
    }
}
