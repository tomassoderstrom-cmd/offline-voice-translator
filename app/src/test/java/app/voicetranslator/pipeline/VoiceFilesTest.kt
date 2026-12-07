package app.voicetranslator.pipeline

import app.voicetranslator.packs.Gender
import app.voicetranslator.packs.InstalledPacks
import app.voicetranslator.packs.PackEntry
import app.voicetranslator.packs.PackFile
import app.voicetranslator.packs.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VoiceFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var packsDir: File
    private lateinit var installed: InstalledPacks

    private fun f(name: String) = PackFile(name, "https://x/$name", "a".repeat(64), 1)

    private val english = PackEntry(
        lang = "en", name = "English", version = 2,
        components = mapOf(
            "espeak" to listOf(f("espeak-ng-data.zip").copy(unzip = true)),
            "voice_ljspeech" to listOf(f("lj.onnx"), f("tokens.txt")),
            "voice_norman" to listOf(f("norman.onnx"), f("tokens.txt")),
        ),
        voices = listOf(Voice("female", "voice_ljspeech", "lj.onnx"), Voice("male", "voice_norman", "norman.onnx")),
    )
    private val spanish = PackEntry(
        lang = "es", name = "Español", version = 1,
        components = mapOf("voice_sharvard" to listOf(f("sharvard.onnx"), f("tokens.txt"))),
        voices = listOf(
            Voice("female", "voice_sharvard", "sharvard.onnx", speaker = 1),
            Voice("male", "voice_sharvard", "sharvard.onnx", speaker = 0),
        ),
    )

    /** Lays out an installed pack the way PackInstaller leaves it. */
    private fun installFake(pack: PackEntry) {
        val dir = File(packsDir, pack.lang)
        for ((component, files) in pack.components) {
            File(dir, component).mkdirs()
            files.filter { !it.unzip }.forEach { File(dir, "$component/${it.name}").writeText("x") }
        }
        if (pack.lang == "en") File(dir, "espeak/espeak-ng-data").mkdirs()
        pack.writeTo(dir)
        installed.put(InstalledPacks.Entry(pack.lang, pack.version))
    }

    @Before
    fun setUp() {
        packsDir = tmp.newFolder("packs")
        installed = InstalledPacks(packsDir)
    }

    private fun resolve(lang: String, gender: Gender) = VoiceFiles.resolve(packsDir, installed, lang, gender)

    @Test
    fun picksTheModelAndSpeakerForTheChosenGender() {
        installFake(english)
        installFake(spanish)

        val esFemale = resolve("es", Gender.FEMALE)
        assertEquals(File(packsDir, "es/voice_sharvard/sharvard.onnx"), esFemale.model)
        assertEquals(File(packsDir, "es/voice_sharvard/tokens.txt"), esFemale.tokens)
        assertEquals(1, esFemale.speaker)
        assertEquals(0, resolve("es", Gender.MALE).speaker)
        assertEquals(File(packsDir, "en/voice_norman/norman.onnx"), resolve("en", Gender.MALE).model)
        // Every voice uses the espeak data from the English pack.
        assertEquals(File(packsDir, "en/espeak/espeak-ng-data"), esFemale.espeakData)
    }

    @Test
    fun keyChangesOnlyWhenADifferentModelIsNeeded() {
        installFake(english)
        installFake(spanish)
        // Spanish female and male are two speakers of one model: same key, no reload when switching.
        assertEquals(resolve("es", Gender.FEMALE).key, resolve("es", Gender.MALE).key)
        // English uses two separate models.
        assertTrue(resolve("en", Gender.FEMALE).key != resolve("en", Gender.MALE).key)
        assertTrue(resolve("es", Gender.FEMALE).key.contains("v1"))
    }

    @Test
    fun packNotInstalled() {
        installFake(english)
        try {
            resolve("es", Gender.FEMALE)
            fail("expected an error")
        } catch (e: VoiceUnavailableException) {
            assertEquals(VoiceUnavailableException.Reason.PACK_NOT_INSTALLED, e.reason)
            assertEquals("es", e.lang)
        }
    }

    @Test
    fun englishMissingMeansNoEspeakData() {
        installFake(spanish)
        try {
            resolve("es", Gender.FEMALE)
            fail("expected an error")
        } catch (e: VoiceUnavailableException) {
            assertEquals(VoiceUnavailableException.Reason.PACK_NOT_INSTALLED, e.reason)
            assertEquals("en", e.lang)
        }
    }

    @Test
    fun packFromBeforeVoiceChoiceHasNoVoices() {
        installFake(english)
        installFake(spanish.copy(voices = emptyList()))
        try {
            resolve("es", Gender.MALE)
            fail("expected an error")
        } catch (e: VoiceUnavailableException) {
            assertEquals(VoiceUnavailableException.Reason.PACK_OUTDATED, e.reason)
        }
    }
}
