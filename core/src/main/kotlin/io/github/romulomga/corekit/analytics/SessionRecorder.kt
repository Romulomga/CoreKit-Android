package io.github.romulomga.corekit.analytics

/**
 * A gravação de sessão: o app diz quando um trecho merece ser assistido (um cadastro, um checkout), o destino sabe gravar.
 * Telas nunca veem o SDK. Fica atrás da mesma política de coleta e da mesma chave do usuário que o analytics: com a coleta
 * desligada, [start] não grava. Gêmeo do `SessionRecorder` do CoreKit iOS.
 */
public interface SessionRecorder {
    /** Começa, ou retoma depois do segundo plano; sem efeito se já grava ou se a coleta está desligada. */
    public fun start()

    /** Para; sem efeito se não grava. */
    public fun stop()
}

/** O build que não coleta, ou o app sem gravação: nada grava. */
public object NoopSessionRecorder : SessionRecorder {
    override fun start(): Unit = Unit

    override fun stop(): Unit = Unit
}
