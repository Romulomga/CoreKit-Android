package io.github.romulomga.corekit.analytics

/**
 * De onde veio o APK instalado, mandado como propriedade de usuário para todo relatório poder separar o aparelho de teste
 * da base real. O build de loja coleta em qualquer aparelho, e o APK instalado à mão (`adb install`, o celular de quem
 * testa, um agente de teste) entrava nos funis e na receita como usuário. Gêmeo do `Distribution` do CoreKit iOS, com
 * o mesmo nome de propriedade; os valores são os de cada loja (o iOS separa o TestFlight, que aqui não tem sinal
 * confiável: a faixa de teste interna da Play instala pelo mesmo instalador da produção).
 */
public enum class Distribution(public val value: String) {
    PLAY_STORE("play_store"),
    OTHER_STORE("other_store"),
    SIDELOAD("sideload")
    ;

    public companion object {
        public const val DEFAULT_PROPERTY: String = "distribution"

        private const val PLAY_STORE_INSTALLER = "com.android.vending"

        /** Instalação sem loja: o `adb install` não diz o instalador, ou diz o shell ou o instalador de pacotes do sistema. */
        private val SIDELOAD_INSTALLERS = setOf(
            "com.android.shell",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )

        /** O pacote que instalou o app (`InstallSourceInfo.installingPackageName`), `null` quando nenhum consta. */
        public fun fromInstaller(installer: String?): Distribution = when (installer) {
            PLAY_STORE_INSTALLER -> PLAY_STORE
            null, in SIDELOAD_INSTALLERS -> SIDELOAD
            else -> OTHER_STORE
        }
    }
}
