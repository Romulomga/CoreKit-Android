package io.github.romulomga.corekit.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** O alarme do próximo lembrete, e tudo o que faz o sistema perdê-lo ou mudar a hora dele. */
internal class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return

        val pending = goAsync()

        scope.launch {
            try {
                ReminderScheduler(context).deliverDue()
            } finally {
                pending.finish()
            }
        }
    }

    internal companion object {
        const val ACTION_DUE = "io.github.romulomga.corekit.reminders.DUE"

        val SYSTEM_ACTIONS = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )

        private val ACTIONS = SYSTEM_ACTIONS + ACTION_DUE

        // O receptor tem uns 10 s, e o trabalho é ler um arquivo pequeno e armar um alarme.
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
