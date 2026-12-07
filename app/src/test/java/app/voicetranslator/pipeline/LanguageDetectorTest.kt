package app.voicetranslator.pipeline

import app.voicetranslator.packs.InstalledPacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LanguageDetectorTest {
    @get:Rule val tmp = TemporaryFolder()
    private val enEs = listOf("en", "es")

    @Test
    fun aConversationLanguageIsTakenAsItIs() {
        assertEquals("en", conversationLanguage("en", enEs))
        assertEquals("es", conversationLanguage("es", enEs))
    }

    @Test
    fun closeNeighboursCountAsSpanish() {
        // Short Spanish was often named one of these in the spike.
        for (near in listOf("pt", "gl", "ca", "it")) assertEquals(near, "es", conversationLanguage(near, enEs))
    }

    @Test
    fun norwegianAndDanishCountAsSwedish() {
        for (near in listOf("no", "nn", "da")) assertEquals(near, "sv", conversationLanguage(near, listOf("en", "sv")))
    }

    @Test
    fun anyOtherLanguageIsNeither() {
        for (other in listOf("sv", "no", "da", "de", "ja", "")) assertNull(other, conversationLanguage(other, enEs))
    }

    @Test
    fun aNeighbourOnlyCountsWhenItsLanguageIsInTheConversation() {
        assertNull(conversationLanguage("pt", listOf("en", "sv")))
    }

    @Test
    fun theModelIsFoundInTheEnglishPackOnlyWhenBothFilesArePresent() {
        val packsDir = tmp.newFolder("packs")
        val installed = InstalledPacks(packsDir)
        assertNull(WhisperLanguageDetector.modelDir(packsDir, installed)) // nothing installed
        installed.put(InstalledPacks.Entry("en", 4))
        val dir = File(packsDir, "en/lid").apply { mkdirs() }
        File(dir, "tiny-encoder.int8.onnx").writeText("x")
        assertNull(WhisperLanguageDetector.modelDir(packsDir, installed)) // an older pack: no decoder
        File(dir, "tiny-decoder.int8.onnx").writeText("x")
        assertEquals(dir, WhisperLanguageDetector.modelDir(packsDir, installed))
    }
}
