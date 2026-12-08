package app.voicetranslator.pipeline

import app.voicetranslator.packs.InstalledPacks
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TranslatorTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var packsDir: File
    private lateinit var installed: InstalledPacks

    /** Lays out an installed pack's translation files the way the catalog names them. */
    private fun installFake(lang: String, version: Int = 1, withModels: Boolean = true) {
        val dir = File(packsDir, lang).apply { mkdirs() }
        if (withModels && lang != "en") {
            for ((component, pair) in listOf("mt_to_en" to "${lang}en", "mt_from_en" to "en$lang")) {
                File(dir, component).mkdirs()
                for (name in listOf("model.$pair.intgemm.alphas.bin", "vocab.$pair.spm", "lex.50.50.$pair.s2t.bin")) {
                    File(dir, "$component/$name").writeText("x")
                }
            }
        }
        installed.put(InstalledPacks.Entry(lang, version))
    }

    @Before
    fun setUp() {
        packsDir = tmp.newFolder("packs")
        installed = InstalledPacks(packsDir)
    }

    // ---- Which models a direction needs ----

    private fun route(from: String, to: String) = TranslationFiles.route(packsDir, installed, from, to)

    @Test
    fun spanishToEnglishUsesTheSpanishPacksToEnglishModel() {
        installFake("en"); installFake("es")
        val steps = route("es", "en")
        assertEquals(1, steps.size)
        val s = steps.single()
        assertEquals("es" to "en", s.from to s.to)
        assertEquals(File(packsDir, "es/mt_to_en/model.esen.intgemm.alphas.bin"), s.model)
        assertEquals(File(packsDir, "es/mt_to_en/vocab.esen.spm"), s.vocab)
        assertEquals(File(packsDir, "es/mt_to_en/lex.50.50.esen.s2t.bin"), s.shortlist)
    }

    @Test
    fun englishToSpanishUsesTheFromEnglishModel() {
        installFake("en"); installFake("es")
        val s = route("en", "es").single()
        assertEquals("en" to "es", s.from to s.to)
        assertEquals(File(packsDir, "es/mt_from_en/model.enes.intgemm.alphas.bin"), s.model)
    }

    @Test
    fun twoNonEnglishLanguagesGoThroughEnglish() {
        installFake("en"); installFake("es"); installFake("fr")
        val steps = route("fr", "es")
        assertEquals(listOf("fr" to "en", "en" to "es"), steps.map { it.from to it.to })
    }

    @Test
    fun sameLanguageNeedsNoModel() {
        installFake("en")
        assertTrue(route("en", "en").isEmpty())
    }

    @Test
    fun missingPackIsReported() {
        installFake("en")
        try {
            route("en", "es"); fail("expected an error")
        } catch (e: PackUnavailableException) {
            assertEquals(PackUnavailableException.Reason.PACK_NOT_INSTALLED, e.reason)
            assertEquals("es", e.lang)
        }
    }

    @Test
    fun packWithoutModelFilesNeedsAnUpdate() {
        installFake("en"); installFake("es", withModels = false)
        try {
            route("es", "en"); fail("expected an error")
        } catch (e: PackUnavailableException) {
            assertEquals(PackUnavailableException.Reason.PACK_OUTDATED, e.reason)
        }
    }

    // ---- Translator: chaining and keeping models loaded ----

    private class FakeEngine(val files: TranslationFiles) : TranslationEngine {
        var closed = false
        override fun translate(text: String) = "[${files.from}>${files.to}]$text"
        override fun close() { closed = true }
    }

    private val created = mutableListOf<FakeEngine>()
    private val logs = mutableListOf<String>()

    private fun translator(dispatcher: TestDispatcher) = Translator(
        packsDir, installed,
        createEngine = { FakeEngine(it).also(created::add) },
        dispatcher = dispatcher,
        log = { logs += it },
    )

    @Test
    fun translatesThroughEachStepInOrder() = runTest {
        installFake("en"); installFake("es"); installFake("fr")
        val t = translator(StandardTestDispatcher(testScheduler))
        assertEquals("[en>es][fr>en]bonjour", t.translate("bonjour", "fr", "es"))
        assertEquals("hello", t.translate("hello", "en", "en"))
    }

    @Test
    fun bothDirectionsStayLoaded() = runTest {
        installFake("en"); installFake("es")
        val t = translator(StandardTestDispatcher(testScheduler))
        t.translate("hola", "es", "en")
        t.translate("hello", "en", "es")
        t.translate("hola", "es", "en")
        t.translate("hello", "en", "es")
        assertEquals("one load per direction", 2, created.size)
        assertTrue(created.none { it.closed })
        assertTrue(logs.any { it.startsWith("mt es->en chars=4 steps=1") })
    }

    @Test
    fun updatedPackReloadsAndClosesTheOldModel() = runTest {
        installFake("en"); installFake("es", version = 1)
        val t = translator(StandardTestDispatcher(testScheduler))
        t.translate("hola", "es", "en")
        installFake("es", version = 2)
        t.translate("hola", "es", "en")
        assertEquals(2, created.size)
        assertTrue("old model freed", created[0].closed)
        assertTrue(!created[1].closed)
    }

    @Test
    fun unloadAllFreesEveryModel() = runTest {
        installFake("en"); installFake("es")
        val t = translator(StandardTestDispatcher(testScheduler))
        t.translate("hola", "es", "en")
        t.translate("hello", "en", "es")
        t.unloadAll()
        assertTrue(created.all { it.closed })
    }

    @Test
    fun keepOnlyFreesTheModelsOfOtherLanguages() = runTest {
        installFake("en"); installFake("es"); installFake("de")
        val t = translator(StandardTestDispatcher(testScheduler))
        t.translate("hola", "es", "en")
        t.translate("hallo", "de", "en")
        t.keepOnly(setOf("en", "de"))
        assertTrue("Spanish freed", created[0].closed)
        assertTrue("German kept", !created[1].closed)
        t.translate("hallo", "de", "en")
        assertEquals("German was not reloaded", 2, created.size)
    }

    @Test
    fun aPairWithoutEnglishKeepsItsModelsLoaded() = runTest {
        // fr -> es goes through English, but both models live in the fr and es packs.
        installFake("en"); installFake("es"); installFake("fr")
        val t = translator(StandardTestDispatcher(testScheduler))
        t.translate("bonjour", "fr", "es")
        t.keepOnly(setOf("fr", "es"))
        assertTrue(created.none { it.closed })
        t.translate("bonjour", "fr", "es")
        assertEquals(2, created.size)
    }
}
