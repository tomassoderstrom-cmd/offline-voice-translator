package app.voicetranslator.packs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {
    private val hash = "a".repeat(64)

    private fun catalog(fileName: String = "encoder.onnx", sha: String = hash, url: String = "https://x/y") = """
        {"version": 1, "extra": true, "packs": [
          {"lang": "en", "name": "English", "version": 1, "components": {
            "asr": [{"name": "$fileName", "url": "$url", "sha256": "$sha", "bytes": 10},
                    {"name": "tokens.txt", "url": "https://x/t", "sha256": "$hash", "bytes": 5}]}},
          {"lang": "es", "name": "Español", "version": 2, "components": {
            "tts": [{"name": "voice.onnx", "url": "https://x/v", "sha256": "$hash", "bytes": 7}]}}
        ]}
    """.trimIndent()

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
        assertTrue(c.pack("es")!!.components.keys.containsAll(listOf("asr", "mt_to_en", "mt_from_en", "tts")))
    }
}
