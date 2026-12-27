package io.github.romulomga.corekit.backup

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Uma coisa que entra no backup, e onde ela fica no zip (`data.json`, `photos/<id>.jpg`). */
public class BackupEntry private constructor(public val path: String, internal val source: Source) {
    internal sealed interface Source {
        class Bytes(val bytes: ByteArray) : Source

        class OnDisk(val file: File) : Source
    }

    public companion object {
        /** O que o app tem na memória, como os registros em JSON. Comprimido. */
        public fun data(bytes: ByteArray, path: String): BackupEntry = BackupEntry(path, Source.Bytes(bytes))

        /** Um arquivo do disco, como uma foto. Copiado aos pedaços e guardado como está: um JPEG não fica menor. */
        public fun file(file: File, path: String): BackupEntry = BackupEntry(path, Source.OnDisk(file))
    }
}

/**
 * Grava um backup: um zip comum, que a pessoa guarda onde quiser e que qualquer computador abre. Gêmeo do `BackupWriter` do
 * CoreKit iOS; cada um lê o que o outro grava.
 *
 * Lê e grava arquivos: chame fora da thread principal.
 */
public object BackupWriter {
    /**
     * Grava o backup em [destination], no lugar de um arquivo que já esteja lá.
     *
     * O arquivo nasce ao lado e só ganha o nome quando está inteiro: uma exportação que morre no meio (disco cheio, app
     * fechado) nunca deixa algo que parece um backup e não se restaura.
     *
     * @return os caminhos que ficaram de fora porque o arquivo não pôde ser lido. Uma foto que falta não pode custar o
     * backup de todo o resto, mas o app precisa poder dizer.
     */
    @Throws(IOException::class)
    public fun write(manifest: BackupManifest, entries: List<BackupEntry>, destination: File): List<String> {
        entries.forEach { require(ZipNames.isSafe(it.path)) { "unsafe path in a backup: ${it.path}" } }

        return writeThenRename(destination) { output ->
            val zip = ZipOutputStream(BufferedOutputStream(output))

            zip.putStored(BackupManifest.PATH, manifest, manifest.encoded())

            val skipped = entries.filterNot { zip.put(it, manifest) }.map(BackupEntry::path)

            zip.finish()
            zip.flush()

            // Acima disto o Java grava um zip de 64 bits, que o leitor do iOS não lê.
            if (entries.size - skipped.size + 1 >= MAX_ENTRIES || output.channel.size() >= MAX_BYTES) {
                throw IOException("the backup is larger than a 32-bit zip can hold")
            }

            skipped
        }
    }

    private fun ZipOutputStream.put(entry: BackupEntry, manifest: BackupManifest): Boolean {
        when (val source = entry.source) {
            is BackupEntry.Source.Bytes -> {
                putNextEntry(ZipEntry(entry.path).apply { time = manifest.createdAt.toEpochMilli() })
                write(source.bytes)
            }

            is BackupEntry.Source.OnDisk -> {
                // O tamanho e a soma vêm antes do conteúdo numa entrada sem compressão: o arquivo é lido duas vezes.
                val (size, checksum) = measure(source.file) ?: return false

                putNextEntry(stored(entry.path, manifest, size, checksum))
                source.file.inputStream().use { it.copyTo(this) }
            }
        }

        closeEntry()
        return true
    }

    private fun ZipOutputStream.putStored(path: String, manifest: BackupManifest, bytes: ByteArray) {
        putNextEntry(stored(path, manifest, bytes.size.toLong(), CRC32().apply { update(bytes) }.value))
        write(bytes)
        closeEntry()
    }

    private fun stored(path: String, manifest: BackupManifest, size: Long, checksum: Long) = ZipEntry(path).apply {
        method = ZipEntry.STORED
        time = manifest.createdAt.toEpochMilli()
        this.size = size
        compressedSize = size
        crc = checksum
    }

    /** O tamanho e a soma do arquivo; `null` se ele não pode ser lido até o fim. */
    private fun measure(file: File): Pair<Long, Long>? = try {
        val checksum = CRC32()
        var size = 0L

        file.inputStream().use { input ->
            input.forEachChunk { buffer, count ->
                checksum.update(buffer, 0, count)
                size += count
            }
        }

        size to checksum.value
    } catch (_: IOException) {
        null
    }

    private const val MAX_ENTRIES = 0xFFFF
    private const val MAX_BYTES = 0xFFFF_FFFFL
}

/**
 * Entrega a [write] um arquivo com nome provisório, na mesma pasta, e só depois o põe em [destination], de uma vez. Se algo
 * falha, some só o provisório.
 */
internal fun <T> writeThenRename(destination: File, write: (FileOutputStream) -> T): T {
    val partial = File(destination.absoluteFile.parentFile, ".${UUID.randomUUID()}.partial")

    try {
        val result = FileOutputStream(partial).use { output -> write(output).also { output.fd.sync() } }

        Files.move(partial.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)

        return result
    } finally {
        partial.delete()
    }
}
