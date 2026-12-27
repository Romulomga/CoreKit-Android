package io.github.romulomga.corekit.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Os mesmos casos do `BackupTests` do CoreKit iOS, mais o que só o `java.util.zip` faz. */
class BackupTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var folder: File
    private lateinit var cache: File

    private val createdAt = Instant.parse("2026-12-26T22:40:00Z")
    private val records = """{"vehicles":["Titan","Gol"]}""".toByteArray()

    @Before
    fun setUp() {
        folder = temporary.newFolder("files")
        cache = temporary.newFolder("cache")
    }

    // Ida e volta

    @Test
    fun `what is written comes back the same`() {
        val backup = File(folder, "Acme.zip")
        val skipped = BackupWriter.write(
            manifest(),
            listOf(
                BackupEntry.data(records, "data.json"),
                BackupEntry.file(photo(), "photos/1.jpg"),
                BackupEntry.data(ByteArray(0), "empty.json")
            ),
            backup
        )

        open(backup).use { reader ->
            val extracted = File(folder, "extracted.jpg")

            assertEquals(emptyList<String>(), skipped)
            assertEquals(manifest(), reader.manifest)
            assertEquals(listOf("data.json", "empty.json", "photos/1.jpg"), reader.paths)
            assertArrayEquals(records, reader.data("data.json"))
            assertArrayEquals(ByteArray(0), reader.data("empty.json"))
            assertTrue(reader.extract("photos/1.jpg", extracted))
            assertArrayEquals(photo().readBytes(), extracted.readBytes())
        }
    }

    /** O arquivo é de verdade: gravado pelo `BackupWriter` do CoreKit iOS. */
    @Test
    fun `a backup written by the iOS twin reads the same`() {
        open(resource("from-ios.zip")).use { reader ->
            assertEquals(manifest().copy(platform = "ios"), reader.manifest)
            assertEquals(listOf("data.json", "photos/1.jpg"), reader.paths)
            assertArrayEquals(records, reader.data("data.json"))
            assertArrayEquals(resource("photo.jpg").readBytes(), reader.data("photos/1.jpg"))
        }
    }

    @Test
    fun `a backup compressed again by the Finder still reads`() {
        open(resource("from-finder.zip")).use { reader ->
            assertEquals(listOf("data.json", "photos/1.jpg"), reader.paths)
            assertArrayEquals(records, reader.data("data.json"))
            assertArrayEquals(resource("photo.jpg").readBytes(), reader.data("photos/1.jpg"))
        }
    }

    @Test
    fun `a path the backup does not have is not a damaged backup`() {
        open(sample()).use { reader ->
            assertNull(reader.data("photos/none.jpg"))
            assertFalse(reader.extract("photos/none.jpg", File(folder, "none.jpg")))
        }
    }

    // Gravação

    /** O que faz um arquivo cortado ser reconhecido: o manifesto vem primeiro, em texto puro. */
    @Test
    fun `the manifest is the first entry and is not compressed`() {
        val start = sample().readBytes().copyOf(400).toString(Charsets.ISO_8859_1)

        assertEquals("manifest.json", ZipNames.firstOf(sample()))
        assertTrue(manifest().encoded().decodeToString() in start)
    }

    /** A forma que todo arquivo salvo tem, a mesma que o iOS grava. */
    @Test
    fun `the manifest keeps its shape`() {
        assertEquals(
            """{"appVersion":"1.0 (1)","createdAt":"2026-12-26T22:40:00Z","format":"acme.backup","platform":"android","version":1}""",
            manifest().copy(createdAt = createdAt.plusMillis(500)).encoded().decodeToString()
        )
    }

    @Test
    fun `a file that cannot be read is left out and named`() {
        val backup = File(folder, "Acme.zip")
        val skipped = BackupWriter.write(
            manifest(),
            listOf(
                BackupEntry.file(File(folder, "missing.jpg"), "photos/missing.jpg"),
                BackupEntry.file(folder, "photos/a-folder.jpg"),
                BackupEntry.file(photo(), "photos/1.jpg")
            ),
            backup
        )

        open(backup).use { reader ->
            assertEquals(listOf("photos/missing.jpg", "photos/a-folder.jpg"), skipped)
            assertEquals(listOf("photos/1.jpg"), reader.paths)
            assertArrayEquals(photo().readBytes(), reader.data("photos/1.jpg"))
        }
    }

    @Test
    fun `a write that fails leaves the old file and nothing else`() {
        val backup = File(folder, "Acme.zip").apply { writeText("the last good backup") }
        val twice = BackupEntry.data(records, "data.json")

        assertThrows(IOException::class.java) { BackupWriter.write(manifest(), listOf(twice, twice), backup) }

        assertEquals("the last good backup", backup.readText())
        assertEquals(listOf("Acme.zip"), folder.list()?.toList())
    }

    @Test
    fun `a path that leaves the folder, or takes the manifest's place, is refused on the way out`() {
        val backup = File(folder, "Acme.zip")

        assertThrows(IllegalArgumentException::class.java) {
            BackupWriter.write(manifest(), listOf(BackupEntry.data(records, "../outside.json")), backup)
        }
        assertThrows(IOException::class.java) {
            BackupWriter.write(manifest(), listOf(BackupEntry.data(records, "manifest.json")), backup)
        }
        assertFalse(backup.exists())
    }

    @Test
    fun `a new backup replaces the one with the same name`() {
        val backup = sample()

        BackupWriter.write(manifest(), listOf(BackupEntry.data("new".toByteArray(), "data.json")), backup)

        open(backup).use { assertEquals("new", it.data("data.json")?.decodeToString()) }
    }

    /** Acima disto o Java grava um zip de 64 bits, que o iOS não lê. */
    @Test
    fun `more entries than a 32-bit zip holds are refused`() {
        val entries = List(65_534) { BackupEntry.data(ByteArray(0), "$it") }
        val backup = File(folder, "Acme.zip")

        assertThrows(IOException::class.java) { BackupWriter.write(manifest(), entries, backup) }
        assertFalse(backup.exists())

        BackupWriter.write(manifest(), entries.drop(1), backup)

        open(backup).use { assertEquals(65_533, it.paths.size) }
    }

    // Arquivos que não são um backup que sabemos ler

    @Test
    fun `a file that is not a zip is not a backup`() {
        listOf("", "just some text", "PK but not a zip, only long enough to have a header in it").forEach {
            assertEquals(BackupReadError.NOT_A_BACKUP, openingError(it.toByteArray()))
        }
    }

    @Test
    fun `a zip from another app is not a backup`() {
        assertEquals(BackupReadError.NOT_A_BACKUP, openingError(zip("notes.txt" to "hi".toByteArray())))
        // Uma extensão de navegador também tem um `manifest.json`.
        assertEquals(
            BackupReadError.NOT_A_BACKUP,
            openingError(zip("manifest.json" to """{"manifest_version":3,"version":"1.2"}""".toByteArray()))
        )
        assertEquals(BackupReadError.NOT_A_BACKUP, openingError(zip("manifest.json" to manifest().copy(format = "other.backup").encoded())))
    }

    @Test
    fun `a huge manifest is not ours`() {
        val json = """{"format":"acme.backup","version":1,"padding":"${"x".repeat(100_000)}"}"""

        assertEquals(BackupReadError.NOT_A_BACKUP, openingError(zip("manifest.json" to json.toByteArray())))
    }

    @Test
    fun `a backup from a newer app says so`() {
        val newer = zip("manifest.json" to manifest().copy(version = 2).encoded())

        assertEquals(BackupReadError.NEWER_VERSION, openingError(newer))
        open(ByteArrayInputStream(newer), supportedVersion = 2).use { assertEquals(2, it.manifest.version) }
    }

    @Test
    fun `a backup of ours with a manifest we cannot read is damaged`() {
        listOf(
            """{"format":"acme.backup","version":1}""",
            """{"format":"acme.backup"}""",
            manifest().copy(version = 0).encoded().decodeToString(),
            manifest().encoded().decodeToString().replace("2026-12-26T22:40:00Z", "yesterday")
        ).forEach { assertEquals(it, BackupReadError.DAMAGED, openingError(zip("manifest.json" to it.toByteArray()))) }
    }

    /** Em qualquer ponto depois do nome: sem o índice, ele ainda é nosso. */
    @Test
    fun `a backup cut in transit is damaged, not some other file`() {
        val whole = sample(photoSize = 20_000).readBytes()

        listOf(0.05, 0.5, 0.95, 0.9999).forEach { kept ->
            assertEquals("$kept", BackupReadError.DAMAGED, openingError(whole.copyOf((whole.size * kept).toInt())))
        }
    }

    @Test
    fun `a file that stops answering is an input error, not a backup error`() {
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("no connection")
        }

        assertThrows(IOException::class.java) { open(broken) }
        assertEquals(0, cache.list()?.size)
    }

    // Conteúdo em que não se confia

    @Test
    fun `a damaged photo is reported and leaves no file behind`() {
        val photo = photo().readBytes()
        val bytes = sample().readBytes()
        val position = bytes.indexOf(photo) + 1_000
        bytes[position] = (bytes[position].toInt() xor 0xFF).toByte()

        open(ByteArrayInputStream(bytes)).use { reader ->
            val destination = File(folder, "photo.jpg")

            assertEquals(BackupReadError.DAMAGED, readError { reader.extract("photos/1.jpg", destination) })
            assertEquals(BackupReadError.DAMAGED, readError { reader.data("photos/1.jpg") })
            assertFalse(destination.exists())
            assertNotNull(reader.data("data.json"))
        }
    }

    @Test
    fun `a name that leaves the folder is damaged`() {
        listOf(
            "../evil.json",
            "/etc/evil.json",
            "photos/../../evil.json",
            "photos//evil.json",
            "photos\\evil.json",
            "./evil.json"
        ).forEach {
            assertFalse(it, ZipNames.isSafe(it))
            assertEquals(it, BackupReadError.DAMAGED, openingError(zip("manifest.json" to manifest().encoded(), it to records)))
        }
    }

    @Test
    fun `two entries under one name are damaged`() {
        val bytes = zip("manifest.json" to manifest().encoded(), "a.json" to records, "b.json" to records)
        val renamed = bytes.toString(Charsets.ISO_8859_1).replace("b.json", "a.json").toByteArray(Charsets.ISO_8859_1)

        assertEquals(BackupReadError.DAMAGED, openingError(renamed))
    }

    /** Poucos kilobytes que dizem ter 100 bytes e descomprimem em dez milhões. */
    @Test
    fun `an entry larger than it says stops at what it said`() {
        val bytes = zip("manifest.json" to manifest().encoded(), "bomb.json" to ByteArray(10_000_000))
        val entry = bytes.lastIndexOf("bomb.json".toByteArray()) - 46

        byteArrayOf(100, 0, 0, 0).copyInto(bytes, entry + 24)

        open(ByteArrayInputStream(bytes)).use { reader ->
            assertEquals(BackupReadError.DAMAGED, readError { reader.data("bomb.json") })
        }

        ZipFile(File(folder, "bomb.zip").apply { writeBytes(bytes) }).use { zip ->
            val received = ByteArrayOutputStream()

            assertEquals(BackupReadError.DAMAGED, readError { zip.read(zip.getEntry("bomb.json"), received) })
            assertEquals(0, received.size())
        }
    }

    @Test
    fun `a backup past the limits is refused`() {
        val backup = sample()

        assertEquals(BackupReadError.DAMAGED, openingError(backup.readBytes(), BackupLimits(entries = 2)))
        assertEquals(BackupReadError.DAMAGED, openingError(backup.readBytes(), BackupLimits(totalBytes = 2_000)))

        open(backup.inputStream(), limits = BackupLimits(memoryBytes = 1_000)).use { reader ->
            assertEquals(BackupReadError.DAMAGED, readError { reader.data("photos/1.jpg") })
            assertTrue(reader.extract("photos/1.jpg", File(folder, "photo.jpg")))
        }
    }

    /** O que o gravador grava, o leitor abre sem nada passado: um limite menor exportaria backup que ninguém restaura. */
    @Test
    fun `the default limits are what the format holds, the same as on iOS`() {
        assertEquals(BackupLimits(entries = 65_535, totalBytes = 4_294_967_295, memoryBytes = 268_435_456), BackupLimits())
    }

    // A cópia própria

    @Test
    fun `the reader outlives the file it was opened from, and closing leaves nothing`() {
        val backup = sample()
        val reader = open(backup)

        assertTrue(backup.delete())
        assertArrayEquals(photo().readBytes(), reader.data("photos/1.jpg"))

        reader.close()

        assertEquals(0, cache.list()?.size)
    }

    @Test
    fun `a file that is refused leaves no copy`() {
        openingError("not a zip".toByteArray())
        openingError(zip("manifest.json" to manifest().copy(version = 2).encoded()))

        assertEquals(0, cache.list()?.size)
    }

    // Nomes e datas

    /** 22:30 em São Paulo já é amanhã em UTC. */
    @Test
    fun `the file name has the day of the person, not of Greenwich`() {
        val evening = Instant.parse("2026-12-27T01:30:00Z")

        assertEquals("Acme 2026-12-26.zip", BackupFileName.make("Acme", evening, ZoneId.of("America/Sao_Paulo")))
        assertEquals("A-B 2026-12-27.acme", BackupFileName.make("A/B", evening, ZoneOffset.UTC, extension = "acme"))
    }

    // Ajuda

    private fun manifest() = BackupManifest(format = "acme.backup", version = 1, createdAt = createdAt, appVersion = "1.0 (1)")

    private fun open(input: InputStream, supportedVersion: Int = 1, limits: BackupLimits = BackupLimits()) =
        BackupReader.open(input, cache, format = "acme.backup", supportedVersion = supportedVersion, limits = limits)

    private fun open(file: File) = open(file.inputStream())

    private fun openingError(bytes: ByteArray, limits: BackupLimits = BackupLimits()): BackupReadError? =
        readError { open(ByteArrayInputStream(bytes), limits = limits).close() }

    private fun readError(read: () -> Unit): BackupReadError? = try {
        read()
        null
    } catch (error: BackupReadException) {
        error.error
    }

    private fun sample(photoSize: Int = 3_000): File = File(folder, "Sample.zip").also { backup ->
        BackupWriter.write(
            manifest(),
            listOf(BackupEntry.data("""{"vehicles":[]}""".toByteArray(), "data.json"), BackupEntry.file(photo(photoSize), "photos/1.jpg")),
            backup
        )
    }

    /** Bytes que não se repetem, para a busca achar o único lugar em que estão. */
    private fun photo(size: Int = 3_000): File =
        File(folder, "photo-$size").apply { if (!exists()) writeBytes(Random(size).nextBytes(size)) }

    private fun zip(vararg contents: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip ->
            contents.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun resource(name: String): File = File(requireNotNull(javaClass.classLoader?.getResource(name)).toURI())

    private fun ByteArray.indexOf(part: ByteArray): Int = (0..size - part.size).first { start ->
        part.indices.all {
            this[start + it] ==
                part[it]
        }
    }

    private fun ByteArray.lastIndexOf(part: ByteArray): Int =
        (size - part.size downTo 0).first { start -> part.indices.all { this[start + it] == part[it] } }
}
