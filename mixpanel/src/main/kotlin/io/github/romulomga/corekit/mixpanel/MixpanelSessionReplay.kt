package io.github.romulomga.corekit.mixpanel

import android.content.Context
import androidx.compose.ui.Modifier
import com.mixpanel.android.sessionreplay.MPSessionReplay
import com.mixpanel.android.sessionreplay.extensions.mpReplaySensitive
import com.mixpanel.android.sessionreplay.models.MPSessionReplayConfig
import com.mixpanel.android.sessionreplay.sensitive_views.AutoMaskedView
import io.github.romulomga.corekit.analytics.SessionRecorder

/**
 * Esconde o componente em toda gravação de sessão. Em Compose a máscara automática do SDK é limitada (o Mixpanel diz
 * "limited support"): todo campo de texto, e todo texto com dado da pessoa, numa tela que grava leva este modificador.
 */
public fun Modifier.sessionReplaySensitive(): Modifier = mpReplaySensitive(true)

/** O que o gravador pede ao SDK; o real é o `MPSessionReplay`, o teste troca. */
internal interface ReplayEngine {
    fun start()

    fun stop()

    fun identify(distinctId: String)
}

/**
 * A gravação atrás da chave do usuário: desligada, [start] não grava, e desligar no meio para. Religar não volta a
 * gravar sozinho: o app chama [start] de novo quando o trecho ainda importa.
 */
internal class GatedSessionRecorder(private val engine: ReplayEngine, enabled: Boolean) : SessionRecorder {
    @Volatile
    private var isEnabled: Boolean = enabled

    override fun start() {
        if (isEnabled) engine.start()
    }

    override fun stop() = engine.stop()

    fun setEnabled(enabled: Boolean) {
        isEnabled = enabled

        if (!enabled) engine.stop()
    }

    fun identify(distinctId: String) = engine.identify(distinctId)
}

/**
 * O que a máscara automática do SDK cobre: com [maskAllText], todo texto, imagem e WebView (o padrão do SDK); sem ele, o
 * texto fixo da tela aparece e só imagem e WebView ficam cobertas, e o dado da pessoa é escondido pelo app com
 * [sessionReplaySensitive].
 */
internal fun autoMaskedViews(maskAllText: Boolean): Set<AutoMaskedView> {
    val always = setOf(AutoMaskedView.Image, AutoMaskedView.Web)

    return if (maskAllText) setOf(AutoMaskedView.Text) + always else always
}

/**
 * O `MPSessionReplay`: nunca começa sozinho (`recordingSessionsPercent = 0`), só quando o app pede. A inicialização é
 * assíncrona: um [start] antes de ela terminar não grava.
 */
internal class MixpanelReplayEngine(context: Context, token: String, distinctId: String, wifiOnly: Boolean, maskAllText: Boolean) :
    ReplayEngine {
    init {
        MPSessionReplay.initialize(
            context.applicationContext,
            token,
            distinctId,
            MPSessionReplayConfig(
                wifiOnly = wifiOnly,
                recordingSessionsPercent = 0.0,
                autoMaskedViews = autoMaskedViews(maskAllText)
            )
        )
    }

    override fun start() {
        MPSessionReplay.getInstance()?.startRecording(FULL_SESSION)
    }

    override fun stop() {
        MPSessionReplay.getInstance()?.stopRecording()
    }

    override fun identify(distinctId: String) {
        MPSessionReplay.getInstance()?.identify(distinctId)
    }

    private companion object {
        /** O trecho que o app pediu grava sempre; a amostragem é do app, que escolhe o trecho. */
        const val FULL_SESSION = 100.0
    }
}
