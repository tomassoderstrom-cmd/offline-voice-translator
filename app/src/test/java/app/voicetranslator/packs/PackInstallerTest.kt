package app.voicetranslator.packs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

class PackInstallerTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var packsDir: File
    private lateinit var installed: InstalledPacks
    private val served = mutableMapOf<String, ByteArray>()
    private val requests = mutableListOf<Pair<String, Long>>()
    private var supportsResume = true
    /** When set, a download of this url fails after this many bytes. */
    private var failUrl: String? = null
    private var failAfter = 0
    /** Urls whose server is down: opening them fails at once. */
    private val down = mutableSetOf<String>()

    private val downloader = Downloader { url, offset ->
        requests += url to offset
        if (url in down) throw IOException("HTTP 503 for $url")
        val data = served.getValue(url)
        val start = if (supportsResume) offset else 0
        var stream: InputStream = ByteArrayInputStream(data, start.toInt(), data.size - start.toInt())
        if (url == failUrl) stream = FailingStream(stream, failAfter)
        Download(stream, start)
    }

    private class FailingStream(private val inner: InputStream, private var left: Int) : InputStream() {
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) throw IOException("connection lost")
            val n = inner.read(b, off, minOf(len, left))
            if (n > 0) left -= n
            return n
        }
    }

    @Before
    fun setUp() {
        packsDir = tmp.newFolder("packs")
        installed = InstalledPacks(packsDir)
    }

    private fun installer(free: Long = Long.MAX_VALUE) = PackInstaller(packsDir, installed, downloader, freeBytes = { free })

    private fun file(name: String, data: ByteArray, sha: String = sha256(data)): PackFile {
        val url = "https://test/$name"
        served[url] = data
        return PackFile(name, url, sha, data.size.toLong())
    }

    private fun sha256(b: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private val modelBytes = ByteArray(300_000) { (it % 251).toByte() }
    private val tokenBytes = "a b c".toByteArray()

    private fun spanish(version: Int = 1, model: PackFile = file("encoder.onnx", modelBytes)) = PackEntry(
        lang = "es", name = "Español", version = version,
        components = mapOf("asr" to listOf(model, file("tokens.txt", tokenBytes))),
    )

    @Test
    fun installPutsVerifiedFilesInPlaceAndListsThePack() {
        val progress = mutableListOf<Long>()
        installer().install(spanish(), onProgress = { done, _ -> progress += done })

        assertArrayEquals(modelBytes, File(packsDir, "es/asr/encoder.onnx").readBytes())
        assertArrayEquals(tokenBytes, File(packsDir, "es/asr/tokens.txt").readBytes())
        assertEquals(listOf(InstalledPacks.Entry("es", 1)), installed.read())
        assertEquals((modelBytes.size + tokenBytes.size).toLong(), progress.last())
        assertFalse(File(packsDir, ".staging/es-v1").exists())
    }

    /** [file] with backup copies at https://mirrorN/<name>, serving [mirrorData] (default: the same bytes). */
    private fun mirrored(name: String, data: ByteArray, mirrors: Int = 1, mirrorData: ByteArray = data): PackFile {
        val urls = (1..mirrors).map { "https://mirror$it/$name" }
        urls.forEach { served[it] = mirrorData }
        return file(name, data).copy(mirrors = urls)
    }

    @Test
    fun aFileComesFromItsMirrorWhenTheMainLinkIsDown() {
        val model = mirrored("encoder.onnx", modelBytes)
        down += model.url
        installer().install(spanish(model = model))

        assertArrayEquals(modelBytes, File(packsDir, "es/asr/encoder.onnx").readBytes())
        assertEquals(listOf(InstalledPacks.Entry("es", 1)), installed.read())
    }

    @Test
    fun mirrorsAreTriedInOrder() {
        val model = mirrored("encoder.onnx", modelBytes, mirrors = 2)
        down += model.url
        down += model.mirrors[0]
        installer().install(spanish(model = model))

        assertEquals(
            listOf(model.url, model.mirrors[0], model.mirrors[1]),
            requests.map { it.first }.filter { it.endsWith("encoder.onnx") },
        )
        assertArrayEquals(modelBytes, File(packsDir, "es/asr/encoder.onnx").readBytes())
    }

    @Test
    fun aMirrorIsUsedWhenTheMainLinkServesTheWrongFile() {
        val wrong = ByteArray(modelBytes.size) { 7 }
        val model = mirrored("encoder.onnx", modelBytes)
        served[model.url] = wrong
        installer().install(spanish(model = model))

        assertArrayEquals(modelBytes, File(packsDir, "es/asr/encoder.onnx").readBytes())
    }

    @Test
    fun aDownloadCutOffHalfwayResumesFromTheMirror() {
        val model = mirrored("encoder.onnx", modelBytes)
        failUrl = model.url
        failAfter = 100_000
        installer().install(spanish(model = model))

        // The mirror was asked only for the rest of the file.
        val fromMirror = requests.single { it.first == model.mirrors[0] }
        assertTrue("resumed at ${fromMirror.second}", fromMirror.second >= 100_000)
        assertArrayEquals(modelBytes, File(packsDir, "es/asr/encoder.onnx").readBytes())
    }

    @Test
    fun whenEverySourceIsDownTheInstallFailsAndCanBeRetried() {
        val model = mirrored("encoder.onnx", modelBytes)
        down += model.url
        down += model.mirrors[0]
        try {
            installer().install(spanish(model = model))
            fail("expected the download to fail")
        } catch (e: IOException) {
            // expected
        }
        assertTrue(installed.read().isEmpty())

        down.clear()
        installer().install(spanish(model = model))
        assertEquals(listOf(InstalledPacks.Entry("es", 1)), installed.read())
    }

    @Test
    fun checksumMismatchLeavesNoInstalledPack() {
        val bad = file("encoder.onnx", modelBytes, sha = "0".repeat(64))
        try {
            installer().install(spanish(model = bad))
            fail("expected a checksum error")
        } catch (e: ChecksumMismatchException) {
            // expected
        }
        assertFalse(File(packsDir, "es").exists())
        assertTrue(installed.read().isEmpty())
        // The bad file is thrown away so the next attempt downloads it again.
        assertFalse(File(packsDir, ".staging/es-v1/asr/encoder.onnx.part").exists())
    }

    @Test
    fun interruptedDownloadResumesFromWhereItStopped() {
        val pack = spanish()
        failUrl = pack.components.getValue("asr")[0].url
        failAfter = 100_000
        try {
            installer().install(pack)
            fail("expected the download to fail")
        } catch (e: IOException) {
            // expected
        }
        assertTrue(installed.read().isEmpty())

        failUrl = null
        requests.clear()
        installer().install(pack)

        assertEquals(100_000L, requests.first().second)
        assertArrayEquals(modelBytes, File(packsDir, "es/asr/encoder.onnx").readBytes())
    }

    @Test
    fun serverWithoutResumeStartsTheFileOver() {
        val pack = spanish()
        failUrl = pack.components.getValue("asr")[0].url
        failAfter = 100_000
        runCatching { installer().install(pack) }

        failUrl = null
        supportsResume = false
        installer().install(pack)

        assertArrayEquals(modelBytes, File(packsDir, "es/asr/encoder.onnx").readBytes())
    }

    @Test
    fun stoppingLeavesNoInstalledPack() {
        try {
            installer().install(spanish(), isStopped = { true })
            fail("expected a stop")
        } catch (e: InstallStoppedException) {
            // expected
        }
        assertTrue(installed.read().isEmpty())
        assertFalse(File(packsDir, "es").exists())
    }

    @Test
    fun notEnoughStorageFailsBeforeDownloading() {
        try {
            installer(free = 1_000).install(spanish())
            fail("expected a storage error")
        } catch (e: NotEnoughStorageException) {
            assertTrue(e.neededBytes > modelBytes.size)
        }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun deleteRemovesFilesAndUnlistsThePack() {
        installer().install(spanish())
        installer().delete("es")

        assertFalse(File(packsDir, "es").exists())
        assertFalse(File(packsDir, ".trash").exists())
        assertTrue(installed.read().isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun englishCannotBeDeleted() {
        installer().delete("en")
    }

    @Test
    fun newVersionReplacesTheOldOne() {
        installer().install(spanish(version = 1))
        val newModel = ByteArray(1_000) { 7 }
        installer().install(spanish(version = 2, model = file("encoder2.onnx", newModel)))

        assertEquals(listOf(InstalledPacks.Entry("es", 2)), installed.read())
        assertFalse(File(packsDir, "es/asr/encoder.onnx").exists())
        assertArrayEquals(newModel, File(packsDir, "es/asr/encoder2.onnx").readBytes())
    }

    @Test
    fun cleanUpRemovesUnlistedFoldersButKeepsPartialDownloads() {
        File(packsDir, "sv/asr").mkdirs() // left behind, never listed
        File(packsDir, ".staging/es-v1/asr").mkdirs()
        File(packsDir, ".staging/es-v1/asr/encoder.onnx.part").writeBytes(ByteArray(10))

        installer().cleanUp()

        assertFalse(File(packsDir, "sv").exists())
        assertTrue(File(packsDir, ".staging/es-v1/asr/encoder.onnx.part").exists())
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { zip ->
            for ((name, text) in entries) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                if (!name.endsWith("/")) zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun englishWithZip(zip: ByteArray) = PackEntry(
        lang = "en", name = "English", version = 1,
        components = mapOf("espeak" to listOf(file("espeak-ng-data.zip", zip).copy(unzip = true))),
    )

    @Test
    fun zipFilesAreUnpackedAndRemoved() {
        val zip = zipOf("espeak-ng-data/" to "", "espeak-ng-data/es_dict" to "hola", "espeak-ng-data/voices/x" to "v")
        installer().install(englishWithZip(zip))

        assertEquals("hola", File(packsDir, "en/espeak/espeak-ng-data/es_dict").readText())
        assertEquals("v", File(packsDir, "en/espeak/espeak-ng-data/voices/x").readText())
        assertFalse(File(packsDir, "en/espeak/espeak-ng-data.zip").exists())
    }

    @Test
    fun unpackedZipIsNotDownloadedAgainOnResume() {
        val pack = englishWithZip(zipOf("espeak-ng-data/a" to "1"))
        val withSecondFile = pack.copy(components = pack.components + ("asr" to listOf(file("tokens.txt", tokenBytes))))
        failUrl = withSecondFile.components.getValue("asr")[0].url
        failAfter = 1
        runCatching { installer().install(withSecondFile) }

        failUrl = null
        requests.clear()
        installer().install(withSecondFile)

        assertEquals(listOf(withSecondFile.components.getValue("asr")[0].url), requests.map { it.first })
        assertEquals("1", File(packsDir, "en/espeak/espeak-ng-data/a").readText())
    }

    @Test
    fun zipEntryThatEscapesThePackIsRejected() {
        val evil = zipOf("../../outside.txt" to "gotcha")
        try {
            installer().install(englishWithZip(evil))
            fail("expected the zip to be rejected")
        } catch (e: IOException) {
            // expected
        }
        assertTrue(tmp.root.walk().none { it.name == "outside.txt" })
        assertTrue(installed.read().isEmpty())
    }

    @Test
    fun installedPackDescribesItself() {
        installer().install(spanish(version = 3))
        // pack.json keeps the voice list etc. with the files, independent of later catalogs.
        val saved = PackEntry.readFrom(File(packsDir, "es"))
        assertEquals(3, saved!!.version)
        assertEquals(spanish(version = 3).components.keys, saved.components.keys)
    }

    @Test
    fun updateDownloadsOnlyTheComponentsThatChanged() {
        val zip = zipOf("espeak-ng-data/a" to "1")
        val v1 = englishWithZip(zip).copy(
            components = englishWithZip(zip).components + ("asr" to listOf(file("tokens.txt", tokenBytes))),
        )
        installer().install(v1)
        requests.clear()

        val vad = file("silero_vad.onnx", ByteArray(500) { 3 })
        val v2 = v1.copy(version = 2, components = v1.components + ("vad" to listOf(vad)))
        installer().install(v2)

        assertEquals("only the new file is fetched", listOf(vad.url), requests.map { it.first })
        assertEquals(listOf(InstalledPacks.Entry("en", 2)), installed.read())
        assertArrayEquals(tokenBytes, File(packsDir, "en/asr/tokens.txt").readBytes())
        assertEquals("unpacked zip is copied too", "1", File(packsDir, "en/espeak/espeak-ng-data/a").readText())
        assertTrue(File(packsDir, "en/vad/silero_vad.onnx").exists())
        assertFalse(File(packsDir, ".staging").listFiles()?.isNotEmpty() ?: false)
    }

    @Test
    fun componentWithAChangedFileIsDownloadedAgain() {
        installer().install(spanish(version = 1))
        requests.clear()
        val changed = ByteArray(300_000) { 9 }
        // Same file name, new content: the checksum differs, so the old copy must not be reused.
        installer().install(spanish(version = 2, model = file("encoder.onnx", changed)))
        assertArrayEquals(changed, File(packsDir, "es/asr/encoder.onnx").readBytes())
        assertEquals("the whole changed component is fetched", 2, requests.size)
    }

    @Test
    fun aSharedModelIsCopiedFromAnotherPackThatHasIt() {
        // Swedish v1 carried the Parakeet recognizer itself; the shared model has the same files.
        installer().install(spanish().copy(lang = "sv", name = "Svenska"))
        requests.clear()
        val shared = PackEntry(
            lang = "parakeet-v3", name = "Speech recognition", version = 1,
            components = mapOf("asr" to listOf(file("encoder.onnx", modelBytes), file("tokens.txt", tokenBytes))),
        )
        installer().install(shared)

        assertEquals("nothing is downloaded again", emptyList<String>(), requests.map { it.first })
        assertArrayEquals(modelBytes, File(packsDir, "parakeet-v3/asr/encoder.onnx").readBytes())
        assertTrue("the source pack is untouched", File(packsDir, "sv/asr/encoder.onnx").exists())
    }

    @Test
    fun installedListSurvivesANewInstance() {
        installer().install(spanish())
        assertEquals(listOf(InstalledPacks.Entry("es", 1)), InstalledPacks(packsDir).read())
    }
}
