package io.github.romulomga.corekit.testing

import io.github.romulomga.corekit.analytics.SessionRecorder

/**
 * O [SessionRecorder] que guarda cada pedido, em ordem: `assertEquals(listOf(START, STOP), recorder.calls)`. Gêmeo do
 * `RecordingSessionRecorder` do CoreKit iOS.
 */
public class RecordingSessionRecorder : SessionRecorder {
    public enum class Call { START, STOP }

    private val lock = Any()
    private val recorded = mutableListOf<Call>()

    public val calls: List<Call> get() = synchronized(lock) { recorded.toList() }

    override fun start(): Unit = synchronized(lock) { recorded += Call.START }

    override fun stop(): Unit = synchronized(lock) { recorded += Call.STOP }
}
