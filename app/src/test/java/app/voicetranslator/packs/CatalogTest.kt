package app.voicetranslator.packs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {
    private val hash = "a".repeat(64)

    private val bothVoices = """
        {"gender": "female", "component": "voice_sharvard", "model": "voice.onnx", "speaker": 1},
        {"gender": "male", "component": "voice_sharvard", "model": "voice.onnx", "speaker": 0}
    """

    private fun catalog(
        fileName: String = "encoder.onnx",
        sha: String = hash,
        url: String = "https://x/y",
        voices: String = bothVoices,
    ) = """
        {"version": 1, "extra": true, "packs": [
          {"lang": "en", "name": "English", "version": 1, "components": {
            "asr": [{"name": "$fileName", "url": "$url", "sha256": "$sha", "bytes": 10},
                    {"name": "tokens.txt", "url": "https://x/t", "sha256": "$hash", "bytes": 5}]}},
          {"lang": "es", "name": "Español", "version": 2, "components": {
            "voice_sharvard": [{"name": "voice.onnx", "url": "https://x/v", "sha256": "$hash", "bytes": 7}]},
           "voices": [$voices]}
        ]}
    """.trimIndent()

    @Test
    fun findsTheVoiceForEachGender() {
        val es = Catalog.parse(catalog()).pack("es")!!
        assertEquals(1, es.voice(Gender.FEMALE)!!.speaker)
        assertEquals(0, es.voice(Gender.MALE)!!.speaker)
        assertEquals("voice_sharvard/voice.onnx", es.voice(Gender.MALE)!!.modelPath)
        // A pack without voices (the English test pack here) simply has none.
        assertEquals(null, Catalog.parse(catalog()).pack("en")!!.voice(Gender.FEMALE))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVoicePointingAtAMissingFile() {
        Catalog.parse(catalog(voices = """{"gender": "female", "component": "voice_sharvard", "model": "nope.onnx", "speaker": 0}"""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownGender() {
        Catalog.parse(catalog(voices = """{"gender": "robot", "component": "voice_sharvard", "model": "voice.onnx", "speaker": 0}"""))
    }

    @Test
    fun parsesPacksAndIgnoresUnknownFields() {
        val c = Catalog.parse(catalog())
        assertEquals(listOf("en", "es"), c.packs.map { it.lang })
        assertEquals(15L, c.pack("en")!!.totalBytes)
        assertEquals("Español", c.pack("es")!!.name)
    }

    @Test
    fun englishIsNotRemovable() {
        val c = Catalog.parse(catalog())
        assertFalse(c.pack("en")!!.isRemovable)
        assertTrue(c.pack("es")!!.isRemovable)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsFileNameThatLeavesThePackFolder() {
        Catalog.parse(catalog(fileName = "../../evil.onnx"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBadChecksum() {
        Catalog.parse(catalog(sha = "nothex"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPlainHttp() {
        Catalog.parse(catalog(url = "http://x/y"))
    }

    @Test
    fun repositoryCatalogFileIsValid() {
        // The real catalog.json at the repository root, which the app downloads.
        val file = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "catalog.json") }.first { it.exists() }
        val c = Catalog.parse(file.readText())
        assertFalse(c.pack(HUB_LANGUAGE)!!.isRemovable)
        // Every voice needs the shared espeak data, which lives in the always-installed English pack.
        assertTrue(c.pack(HUB_LANGUAGE)!!.components.getValue("espeak").single().unzip)
        assertTrue(c.pack("es")!!.components.keys.containsAll(listOf("asr", "mt_to_en", "mt_from_en")))
        // Every pack offers both voices (Settings has one Female / Male switch for all languages).
        for (pack in c.packs) {
            assertTrue("${pack.lang} female voice", pack.voice(Gender.FEMALE) != null)
            assertTrue("${pack.lang} male voice", pack.voice(Gender.MALE) != null)
        }
    }
}
