package io.github.romulomga.corekit.reminders

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

internal data class StoredReminders(
    /** Se a pessoa já respondeu o pedido de notificação do sistema. */
    val isAnswered: Boolean = false,
    /** Do mais próximo ao mais distante. */
    val reminders: List<Reminder> = emptyList()
)

/**
 * Os lembretes pendentes, com os textos: é daqui que o alarme e o reinício do aparelho leem, sem o banco do app.
 *
 * Fora do backup do sistema: num aparelho novo, os avisos do antigo tocariam antes de o app abrir, e uma resposta dada lá não
 * vale aqui.
 */
internal class ReminderStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "corekit-reminders.json"))

    /** Um arquivo ilegível vira "nenhum lembrete": o app entrega a lista inteira de novo quando abre. */
    fun read(): StoredReminders = try {
        json.decodeFromString(FileContents.serializer(), file.readFully().decodeToString()).let { contents ->
            StoredReminders(contents.isAnswered, contents.reminders.map(StoredReminder::toReminder))
        }
    } catch (_: IOException) {
        StoredReminders()
    } catch (_: SerializationException) {
        StoredReminders()
    }

    fun write(stored: StoredReminders) {
        val contents = FileContents(stored.isAnswered, stored.reminders.map(::StoredReminder))
        val output = file.startWrite()

        try {
            output.write(json.encodeToString(FileContents.serializer(), contents).toByteArray())
            file.finishWrite(output)
        } catch (error: IOException) {
            file.failWrite(output)
            throw error
        }
    }

    @Serializable
    private data class FileContents(val isAnswered: Boolean = false, val reminders: List<StoredReminder> = emptyList())

    @Serializable
    private data class StoredReminder(
        val id: String,
        val category: String,
        val title: String,
        val body: String,
        @Serializable(with = LocalDateTimeSerializer::class) val fireAt: LocalDateTime,
        val link: String? = null
    ) {
        constructor(reminder: Reminder) : this(
            reminder.id,
            reminder.category,
            reminder.title,
            reminder.body,
            reminder.fireAt,
            reminder.link
        )

        fun toReminder() = Reminder(id, category, title, body, fireAt, link)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

private object LocalDateTimeSerializer : KSerializer<LocalDateTime> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDateTime", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: LocalDateTime) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): LocalDateTime = LocalDateTime.parse(decoder.decodeString())
}
