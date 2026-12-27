package io.github.romulomga.corekit.backup

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * O que um arquivo de backup diz de si, lido antes de qualquer outra coisa dele. Gêmeo do `BackupManifest` do CoreKit iOS.
 *
 * O arquivo é um contrato com todo backup já salvo e com o app da outra plataforma: campo novo entra opcional, nunca se
 * renomeia nem se remove. O que não couber nessa regra sobe a [version], e o app antigo recusa o arquivo em vez de ler errado.
 */
public data class BackupManifest(
    /** O nome que o app dá aos arquivos dele (`acme.backup`): o que separa um backup seu de outro zip qualquer. */
    val format: String,
    /** A versão do que o app pôs dentro, a partir de 1. */
    val version: Int,
    /** Gravado até o segundo. */
    val createdAt: Instant,
    /** O app que gravou ("1.2.0 (34)"): para o suporte, nunca motivo de recusar. */
    val appVersion: String,
    /** Onde foi gravado (`ios`, `android`): também para o suporte, porque o arquivo se lê igual nos dois. */
    val platform: String = "android"
) {
    internal fun encoded(): ByteArray = json.encodeToString(
        ManifestJson.serializer(),
        ManifestJson(appVersion, createdAt.truncatedTo(ChronoUnit.SECONDS).toString(), format, platform, version)
    ).toByteArray()

    internal companion object {
        /**
         * Sempre a primeira entrada do zip, e sem compressão: um arquivo cortado no caminho perde o índice, que fica no fim,
         * e é isto que ainda diz de quem ele era.
         */
        const val PATH = "manifest.json"

        val json = Json { ignoreUnknownKeys = true }

        fun decode(bytes: ByteArray): BackupManifest = json.decodeFromString(ManifestJson.serializer(), bytes.decodeToString()).let {
            BackupManifest(it.format, it.version, Instant.parse(it.createdAt), it.appVersion, it.platform)
        }
    }
}

/** A forma do `manifest.json`, com as chaves na ordem em que o iOS as grava. */
@Serializable
internal data class ManifestJson(val appVersion: String, val createdAt: String, val format: String, val platform: String, val version: Int)

/** Só o bastante para separar "não é nosso" e "é mais novo" de "danificado". */
@Serializable
internal data class ManifestHeader(val format: String? = null, val version: Int? = null)

/** O nome com que o backup é salvo: "Acme 2026-12-26.zip". O dia no fim põe os arquivos de um app em ordem numa pasta. */
public object BackupFileName {
    /**
     * @param prefix o nome do app, no idioma do aparelho.
     * @param zone de quem é o dia: em UTC, a noite do Brasil já é amanhã.
     * @param extension para o app que declara um tipo de documento próprio; por dentro é um zip do mesmo jeito.
     */
    public fun make(prefix: String, createdAt: Instant, zone: ZoneId = ZoneId.systemDefault(), extension: String = "zip"): String {
        val day = DateTimeFormatter.ISO_LOCAL_DATE.format(createdAt.atZone(zone))

        // Uma barra faria do nome uma pasta.
        return "${prefix.replace('/', '-')} $day.$extension"
    }
}
