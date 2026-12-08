package app.voicetranslator.pipeline

import app.voicetranslator.packs.Gender
import app.voicetranslator.packs.InstalledPacks
import app.voicetranslator.packs.PackEntry
import app.voicetranslator.packs.PackFile
import app.voicetranslator.packs.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReadinessTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var packsDir: File
    private lateinit var installed: InstalledPacks

    private fun f(name: String) = PackFile(name, "https://x/$name", "a".repeat(64), 1)

    private val english = PackEntry(
        lang = "en", name = "English", version = 3,
        components = mapOf(
            "asr" to listOf(f("encoder.onnx"), f("decoder.onnx"), f("joiner.onnx"), f("tokens.txt")),
            "vad" to listOf(f("silero_vad.onnx")),
            "espeak" to listOf(f("espeak-ng-data.zip").copy(unzip = true)),
            "voice_lj" to listOf(f("lj.onnx"), f("tokens.txt")),
        ),
        voices = listOf(Voice("female", "voice_lj", "lj.onnx"), Voice("male", "voice_lj", "lj.onnx")),
    )

    private fun spanish(withTranslation: Boolean = true) = PackEntry(
        lang = "es", name = "Español", version = 1,
        components = buildMap {
            put("asr", listOf(f("encoder.onnx"), f("decoder.onnx"), f("joiner.onnx"), f("tokens.txt")))
            put("voice_sh", listOf(f("sh.onnx"), f("tokens.txt")))
            if (withTranslation) {
                put("mt_to_en", listOf(f("model.esen.intgemm.alphas.bin"), f("vocab.esen.spm"), f("lex.50.50.esen.s2t.bin")))
                put("mt_from_en", listOf(f("model.enes.intgemm.alphas.bin"), f("vocab.enes.spm"), f("lex.50.50.enes.s2t.bin")))
            }
        },
        voices = listOf(Voice("female", "voice_sh", "sh.onnx", speaker = 1), Voice("male", "voice_sh", "sh.onnx")),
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

    private fun check(detection: Boolean = false) =
        findMissingPack(packsDir, installed, listOf("en", "es"), setOf(Gender.FEMALE), detection)

    private val englishWithDetector = english.copy(
        version = 4,
        components = english.components + ("lid" to listOf(f("tiny-encoder.int8.onnx"), f("tiny-decoder.int8.onnx"))),
    )

    @Test
    fun `with language detection on, an English pack without its model needs an update`() {
        installFake(english); installFake(spanish())
        assertNull(check(detection = false))
        val e = check(detection = true)
        assertEquals("en", e?.lang)
        assertEquals(PackUnavailableException.Reason.PACK_OUTDATED, e?.reason)
    }

    @Test
    fun `with language detection on, an English pack with its model is ready`() {
        installFake(englishWithDetector); installFake(spanish())
        assertNull(check(detection = true))
    }

    @Test
    fun `ready when both packs are complete`() {
        installFake(english); installFake(spanish())
        assertNull(check())
    }

    @Test
    fun `nothing installed names English first`() {
        assertEquals("en", check()?.lang)
    }

    @Test
    fun `a missing Spanish pack is named`() {
        installFake(english)
        val e = check()
        assertEquals("es", e?.lang)
        assertEquals(PackUnavailableException.Reason.PACK_NOT_INSTALLED, e?.reason)
    }

    @Test
    fun `a Spanish pack without translation models is not ready`() {
        installFake(english); installFake(spanish(withTranslation = false))
        assertEquals("es", check()?.lang)
    }
}
