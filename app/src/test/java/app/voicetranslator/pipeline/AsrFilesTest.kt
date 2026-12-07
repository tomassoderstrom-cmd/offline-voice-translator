package app.voicetranslator.pipeline

import app.voicetranslator.packs.InstalledPacks
import app.voicetranslator.packs.PackEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AsrFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var packsDir: File
    private lateinit var installed: InstalledPacks

    @Before
    fun setUp() {
        packsDir = tmp.newFolder("packs")
        installed = InstalledPacks(packsDir)
    }

    /** Installs [lang] with [files] in its asr folder, and a pack.json naming [recognizer] (null: none). */
    private fun install(lang: String, recognizer: String?, files: List<String>) {
        val dir = File(packsDir, "$lang/asr").apply { mkdirs() }
        files.forEach { File(dir, it).writeText("x") }
        if (recognizer != null) {
            PackEntry(lang, lang, 1, emptyMap(), recognizer = recognizer).writeTo(File(packsDir, lang))
        }
        installed.put(InstalledPacks.Entry(lang, 1))
    }

    private val streamingFiles = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")
    private val parakeetFiles = listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt")

    @Test
    fun aPerSentencePackUsesItsParakeetFiles() {
        install("sv", PackEntry.PER_SENTENCE, parakeetFiles)
        val files = AsrFiles.resolve(packsDir, installed, "sv")
        assertTrue(files.perSentence)
        assertEquals("encoder.int8.onnx", files.encoder.name)
        assertEquals("joiner.int8.onnx", files.joiner.name)
    }

    @Test
    fun aPackWithoutPackJsonIsStreaming() {
        // Packs installed before pack.json existed were all streaming Kroko models.
        install("es", null, streamingFiles)
        val files = AsrFiles.resolve(packsDir, installed, "es")
        assertFalse(files.perSentence)
        assertEquals("encoder.onnx", files.encoder.name)
    }

    @Test
    fun aRecognizerThisAppDoesNotKnowNeedsAnUpdate() {
        install("xx", "something_new", parakeetFiles)
        try {
            AsrFiles.resolve(packsDir, installed, "xx")
            fail("should not resolve")
        } catch (e: PackUnavailableException) {
            assertEquals(PackUnavailableException.Reason.PACK_OUTDATED, e.reason)
        }
    }

    @Test
    fun aPerSentencePackWithAMissingFileIsOutdated() {
        install("sv", PackEntry.PER_SENTENCE, parakeetFiles.drop(1))
        try {
            AsrFiles.resolve(packsDir, installed, "sv")
            fail("should not resolve")
        } catch (e: PackUnavailableException) {
            assertEquals(PackUnavailableException.Reason.PACK_OUTDATED, e.reason)
        }
    }
}
