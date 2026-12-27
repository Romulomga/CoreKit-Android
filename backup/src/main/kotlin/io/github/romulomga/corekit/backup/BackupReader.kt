package io.github.romulomga.corekit.backup

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.DateTimeException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlinx.serialization.SerializationException

/**
 * Por que um arquivo que pôde ser lido não é um backup que este app restaura. Cada um pede uma coisa diferente à pessoa:
 * outro arquivo, atualizar o app, outra cópia do mesmo arquivo.
 */
public enum class BackupReadError {
    /** Não é um zip, ou é um zip de outro app. */
    NOT_A_BACKUP,

    /** Gravado por um app mais novo, numa versão que este não sabe ler com segurança. */
    NEWER_VERSION,

    /** É nosso, mas está cortado, alterado ou acima dos limites. */
    DAMAGED
}

public class BackupReadException(public val error: BackupReadError, cause: Throwable? = null) : Exception(error.name, cause)

/**
 * Quanto um backup pode ter. O zip declara o tamanho do que tem dentro, e poucos kilobytes podem declarar gigabytes.
 *
 * O padrão é o que o formato comporta, para nada que o [BackupWriter] grava ser recusado; quem conhece os próprios tamanhos
 * passa menores.
 */
public data class BackupLimits(
    val entries: Int = 65_535,
    /** Tudo o que há no zip, descomprimido. */
    val totalBytes: Long = 4_294_967_295,
    /** Uma entrada lida para a memória, por [BackupReader.data]. */
    val memoryBytes: Long = 256L * 1024 * 1024
)

/**
 * Um arquivo de backup aberto para leitura. Gêmeo do `BackupReader` do CoreKit iOS.
 *
 * Lê uma cópia própria, nunca o arquivo escolhido: entre a prévia e a resposta da pessoa, o acesso a ele pode acabar, e um da
 * nuvem pode sair do aparelho. O [close] apaga a cópia.
 *
 * Lê arquivos: use fora da thread principal.
 */
public class BackupReader private constructor(
    public val manifest: BackupManifest,
    private val zip: ZipFile,
    private val copy: File,
    private val entries: Map<String, ZipEntry>,
    private val limits: BackupLimits
) : Closeable {
    /** Todo arquivo do backup, pelo caminho com que foi gravado, menos o manifesto. */
    public val paths: List<String> get() = entries.keys.sorted()

    /** O conteúdo de uma entrada, ou `null` quando o backup não tem esse caminho. */
    @Throws(IOException::class, BackupReadException::class)
    public fun data(path: String): ByteArray? {
        val entry = entries[path] ?: return null

        if (entry.size > limits.memoryBytes) throw BackupReadException(BackupReadError.DAMAGED)

        return ByteArrayOutputStream().also { zip.read(entry, it) }.toByteArray()
    }

    /**
     * Copia uma entrada para um arquivo, no lugar de um que já esteja lá. `false` quando o backup não tem esse caminho.
     *
     * Uma entrada danificada lança e não deixa nada em [destination], nunca meia foto.
     */
    @Throws(IOException::class, BackupReadException::class)
    public fun extract(path: String, destination: File): Boolean {
        val entry = entries[path] ?: return false

        writeThenRename(destination) { zip.read(entry, it) }

        return true
    }

    /** Apaga a cópia. Depois disto nada mais se lê. */
    override fun close() {
        zip.close()
        copy.delete()
    }

    public companion object {
        /**
         * Abre o arquivo que a pessoa escolheu, ou que outro app entregou, e confere o que ele diz de si. As entradas são
         * conferidas quando lidas.
         *
         * @param input o conteúdo (`contentResolver.openInputStream(uri)`), fechado aqui.
         * @param cacheDir onde a cópia fica até o [close].
         * @param format o [BackupManifest.format] do app.
         * @param supportedVersion a [BackupManifest.version] mais nova que este app lê.
         * @throws BackupReadException o que há de errado com o backup.
         * @throws IOException o arquivo não pôde ser lido (não está mais lá, está na nuvem e não há rede).
         */
        @Throws(IOException::class, BackupReadException::class)
        public fun open(
            input: InputStream,
            cacheDir: File,
            format: String,
            supportedVersion: Int,
            limits: BackupLimits = BackupLimits()
        ): BackupReader {
            val copy = File.createTempFile("corekit-backup-", ".zip", cacheDir)
            var reader: BackupReader? = null

            try {
                input.use { source -> copy.outputStream().use { source.copyTo(it) } }

                return read(copy, format, supportedVersion, limits).also { reader = it }
            } finally {
                if (reader == null) copy.delete()
            }
        }

        private fun read(copy: File, format: String, supportedVersion: Int, limits: BackupLimits): BackupReader {
            val zip = try {
                ZipFile(copy)
            } catch (error: ZipException) {
                // O índice é a última coisa de um zip: um arquivo cortado não tem, e só a primeira entrada ainda diz de quem
                // ele era. "Não é um backup" mandaria o dono de um cortado procurar outro arquivo.
                val isOurs = ZipNames.firstOf(copy)?.let(::isManifest) == true

                throw BackupReadException(if (isOurs) BackupReadError.DAMAGED else BackupReadError.NOT_A_BACKUP, error)
            }

            var reader: BackupReader? = null

            try {
                return read(zip, copy, format, supportedVersion, limits).also { reader = it }
            } finally {
                if (reader == null) zip.close()
            }
        }

        private fun read(zip: ZipFile, copy: File, format: String, supportedVersion: Int, limits: BackupLimits): BackupReader {
            val all = zip.entries().asSequence().take(limits.entries + 1).toList()
            val folder = folderOf(all.map(ZipEntry::getName)) ?: throw BackupReadException(BackupReadError.NOT_A_BACKUP)
            val files = all.filter { it.name.startsWith(folder) && !it.name.endsWith("/") }
            val entries = files.associateBy { it.name.removePrefix(folder) }
            val manifest = manifestOf(zip, entries.getValue(BackupManifest.PATH), format, supportedVersion)

            // Duas entradas com um nome só: a conferida pode ser uma e a extraída, a outra.
            if (all.size > limits.entries ||
                entries.size != files.size ||
                !entries.keys.all(ZipNames::isSafe) ||
                all.sumOf(ZipEntry::getSize) > limits.totalBytes
            ) {
                throw BackupReadException(BackupReadError.DAMAGED)
            }

            return BackupReader(manifest, zip, copy, entries - BackupManifest.PATH, limits)
        }

        private fun manifestOf(zip: ZipFile, entry: ZipEntry, format: String, supportedVersion: Int): BackupManifest {
            // Muito zip tem um `manifest.json` (uma extensão de navegador, um app web): um grande não é nosso.
            if (entry.size > MAX_MANIFEST_BYTES) throw BackupReadException(BackupReadError.NOT_A_BACKUP)

            val bytes = ByteArrayOutputStream().also { zip.read(entry, it) }.toByteArray()
            val header = try {
                BackupManifest.json.decodeFromString(ManifestHeader.serializer(), bytes.decodeToString())
            } catch (error: SerializationException) {
                throw BackupReadException(BackupReadError.NOT_A_BACKUP, error)
            }

            if (header.format != format) throw BackupReadException(BackupReadError.NOT_A_BACKUP)

            val version = header.version ?: 0

            if (version > supportedVersion) throw BackupReadException(BackupReadError.NEWER_VERSION)

            if (version < 1) throw BackupReadException(BackupReadError.DAMAGED)

            return try {
                BackupManifest.decode(bytes)
            } catch (error: SerializationException) {
                throw BackupReadException(BackupReadError.DAMAGED, error)
            } catch (error: DateTimeException) {
                throw BackupReadException(BackupReadError.DAMAGED, error)
            }
        }

        /**
         * A pasta em que o backup está, com a barra: nenhuma como nós gravamos, e uma quando alguém abriu o zip (o app
         * Arquivos do iPhone faz isso num toque) e comprimiu a pasta de novo. `null` sem manifesto onde ele poderia estar.
         */
        private fun folderOf(names: List<String>): String? {
            val manifests = names.filter(::isManifest)

            if (BackupManifest.PATH in manifests) return ""

            return manifests.singleOrNull()?.removeSuffix(BackupManifest.PATH)
        }

        /** O `manifest.json` na raiz ou uma pasta abaixo. */
        private fun isManifest(name: String): Boolean = name.split('/').let { it.last() == BackupManifest.PATH && it.size <= 2 }

        private const val MAX_MANIFEST_BYTES = 64 * 1024
    }
}

/**
 * Copia a entrada para [output] e lança se ela não for exatamente o que o índice diz. O `ZipFile` não confere a soma, e
 * descomprime o que houver mesmo que passe do tamanho declarado: poucos bytes viram gigabytes.
 */
internal fun ZipFile.read(entry: ZipEntry, output: OutputStream) {
    val checksum = CRC32()
    var received = 0L

    try {
        getInputStream(entry).use { input ->
            input.forEachChunk { buffer, count ->
                received += count

                if (received > entry.size) throw ZipException("an entry is larger than it says")

                checksum.update(buffer, 0, count)
                output.write(buffer, 0, count)
            }
        }
    } catch (error: ZipException) {
        throw BackupReadException(BackupReadError.DAMAGED, error)
    } catch (error: EOFException) {
        throw BackupReadException(BackupReadError.DAMAGED, error)
    }

    if (received != entry.size || checksum.value != entry.crc) throw BackupReadException(BackupReadError.DAMAGED)
}
