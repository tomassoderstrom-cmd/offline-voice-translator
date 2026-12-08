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

    @Test
    fun aPackWithOneVoiceUsesItForBothSettings() {
        val one = Catalog.parse(catalog(voices = """{"gender": "male", "component": "voice_sharvard", "model": "voice.onnx", "speaker": 0}""")).pack("es")!!
        assertEquals("male", one.voice(Gender.FEMALE)!!.gender)
        assertEquals("male", one.voice(Gender.MALE)!!.gender)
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
    fun readsBackupSourcesAndListsTheMainLinkFirst() {
        val text = catalog().replace(
            """"url": "https://x/t",""",
            """"url": "https://x/t", "mirrors": ["https://m1/t", "https://m2/t"],""",
        )
        val tokens = Catalog.parse(text).pack("en")!!.components.getValue("asr")[1]
        assertEquals(listOf("https://x/t", "https://m1/t", "https://m2/t"), tokens.sources)
        // A file without mirrors has just its main link.
        assertEquals(listOf("https://x/y"), Catalog.parse(catalog()).pack("en")!!.components.getValue("asr")[0].sources)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPlainHttpMirror() {
        Catalog.parse(catalog().replace(""""url": "https://x/t",""", """"url": "https://x/t", "mirrors": ["http://m1/t"],"""))
    }

    @Test
    fun theNewestCatalogWinsAndTheFirstOneOnATie() {
        val v2 = Catalog.parse(catalog())
        val v3 = Catalog.parse(catalog().replace(""""name": "Español", "version": 2""", """"name": "Español", "version": 3"""))
        val v2copy = Catalog.parse(catalog())
        // e.g. a CDN copy a day behind loses to the newer copy saved on the phone.
        assertTrue(newestCatalog(v2, v3) === v3)
        assertTrue(newestCatalog(v3, v2) === v3)
        assertTrue(newestCatalog(v2, v2copy) === v2)
        assertTrue(newestCatalog(null, v2) === v2)
        assertEquals(null, newestCatalog(null, null))
    }

    @Test
    fun anUpdateOnlyDownloadsTheComponentsThatChanged() {
        val old = Catalog.parse(catalog()).pack("en")!!
        // The same pack with a new component and a changed file in an existing one.
        val new = Catalog.parse(
            catalog().replace(
                """"asr": [""",
                """"lid": [{"name": "m.onnx", "url": "https://x/m", "sha256": "$hash", "bytes": 100}], "asr": [""",
            ),
        ).pack("en")!!
        assertEquals(100L, new.downloadBytesFrom(old))
        assertEquals(new.totalBytes, new.downloadBytesFrom(null)) // nothing installed: all of it
        assertEquals(0L, old.downloadBytesFrom(old))
        // A new link to the same file is not a change (e.g. a mirror was added).
        val moved = Catalog.parse(catalog(url = "https://elsewhere/y")).pack("en")!!
        assertEquals(0L, moved.downloadBytesFrom(old))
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
        // Swedish has no streaming model, so it is recognized after each sentence (docs/models.md).
        assertEquals(PackEntry.PER_SENTENCE, c.pack("sv")!!.recognizer)
        assertEquals(PackEntry.STREAMING, c.pack("es")!!.recognizer)
        // Every pack can speak; a pack with one voice uses it for both settings.
        for (pack in c.packs) assertTrue("${pack.lang} has a voice", pack.voices.isNotEmpty())
    }

    private val withShared = """
        {"version": 1, "packs": [
          {"lang": "sv", "name": "Svenska", "version": 2, "recognizer": "per_sentence", "needs": ["parakeet-v3"],
           "components": {"mt": [{"name": "m.bin", "url": "https://x/m", "sha256": "$hash", "bytes": 3}]}},
          {"lang": "it", "name": "Italiano", "version": 1, "recognizer": "per_sentence", "needs": ["parakeet-v3"],
           "components": {"mt": [{"name": "m.bin", "url": "https://x/m", "sha256": "$hash", "bytes": 3}]}}
        ], "shared": [
          {"lang": "parakeet-v3", "name": "Speech recognition", "version": 1,
           "components": {"asr": [{"name": "encoder.int8.onnx", "url": "https://x/e", "sha256": "$hash", "bytes": 600}]}}
        ]}
    """.trimIndent()

    @Test
    fun aSharedModelIsInstalledOnceAndKeptWhileALanguageNeedsIt() {
        val c = Catalog.parse(withShared)
        assertEquals(listOf("sv", "it"), c.packs.map { it.lang }) // not listed as a language
        val sv = c.pack("sv")!!
        assertEquals(listOf("parakeet-v3"), c.sharedToInstall(sv, emptyMap()).map { it.lang })
        assertEquals(emptyList<PackEntry>(), c.sharedToInstall(sv, mapOf("parakeet-v3" to 1)))
        assertEquals("a newer shared model is fetched", 1, c.sharedToInstall(sv, mapOf("parakeet-v3" to 0)).size)
        val ids = listOf("parakeet-v3")
        assertEquals(emptyList<String>(), unneededShared(listOf("en", "it", "parakeet-v3"), ids, listOf(emptyList(), listOf("parakeet-v3"))))
        assertEquals(listOf("parakeet-v3"), unneededShared(listOf("en", "parakeet-v3"), ids, listOf(emptyList())))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAPackNeedingAMissingSharedModel() {
        Catalog.parse(withShared.replace(""""needs": ["parakeet-v3"]""", """"needs": ["nope-model"]"""))
    }
}
