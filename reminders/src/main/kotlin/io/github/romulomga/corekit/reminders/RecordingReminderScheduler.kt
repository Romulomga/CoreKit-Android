package io.github.romulomga.corekit.reminders

/** Lembretes que não vão a lugar nenhum, para testar o que o app agenda e quando pede a permissão. */
public class RecordingReminderScheduler(
    /** O que o sistema diz agora. */
    public var currentPermission: ReminderPermission = ReminderPermission.ALLOWED
) : ReminderScheduling {
    private val lists = mutableListOf<List<Reminder>>()

    /** Cada lista entregue, em ordem. */
    public val replacements: List<List<Reminder>> get() = lists.toList()

    /** A última: o que estaria pendente agora. */
    public val scheduled: List<Reminder> get() = lists.lastOrNull().orEmpty()

    override suspend fun permission(): ReminderPermission = currentPermission

    override suspend fun permissionAnswered(granted: Boolean, rationaleBefore: Boolean, rationaleAfter: Boolean) {
        if (granted) {
            currentPermission = ReminderPermission.ALLOWED
        } else if (rationaleBefore || rationaleAfter) {
            currentPermission = ReminderPermission.DENIED
        }
    }

    override suspend fun replaceAll(reminders: List<Reminder>) {
        lists += reminders
    }
}
