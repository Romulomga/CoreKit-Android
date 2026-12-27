package io.github.romulomga.corekit.backup

import java.io.File
import java.io.InputStream

internal object ZipNames {
    /** Se o nome fica dentro da pasta em que é extraído: relativo, sem subir e sem parte vazia. */
    fun isSafe(name: String): Boolean =
        '\\' !in name && '\u0000' !in name && name.split('/').none { it.isEmpty() || it == "." || it == ".." }

    /** O nome da primeira entrada, lido do começo do arquivo: o que sobra quando o índice, no fim, não existe. */
    fun firstOf(file: File): String? = file.inputStream().buffered().use { input ->
        val header = input.readUpTo(LOCAL_HEADER_BYTES)

        if (header.size < LOCAL_HEADER_BYTES || !header.copyOf(SIGNATURE.size).contentEquals(SIGNATURE)) return null

        val length = (header[NAME_LENGTH].toInt() and 0xFF) or ((header[NAME_LENGTH + 1].toInt() and 0xFF) shl 8)

        input.readUpTo(length).takeIf { it.size == length }?.decodeToString()
    }

    private val SIGNATURE = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private const val LOCAL_HEADER_BYTES = 30
    private const val NAME_LENGTH = 26
}

/** O `readNBytes` do Java, que o Android só tem a partir do 13. */
private fun InputStream.readUpTo(length: Int): ByteArray {
    val bytes = ByteArray(length)
    var size = 0

    while (size < length) {
        val count = read(bytes, size, length - size)

        if (count < 0) break

        size += count
    }

    return bytes.copyOf(size)
}

internal inline fun InputStream.forEachChunk(use: (ByteArray, Int) -> Unit) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)

    while (true) {
        val count = read(buffer)

        if (count < 0) break

        use(buffer, count)
    }
}
