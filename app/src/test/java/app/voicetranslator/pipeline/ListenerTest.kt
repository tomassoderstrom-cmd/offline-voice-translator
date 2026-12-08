package app.voicetranslator.pipeline

import app.voicetranslator.packs.InstalledPacks
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ListenerTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var packsDir: File
    private lateinit var installed: InstalledPacks

    private fun installFake(lang: String, version: Int = 1, complete: Boolean = true, vad: Boolean = true, lid: Boolean = true) {
        val dir = File(packsDir, "$lang/asr").apply { mkdirs() }
        val names = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")
        (if (complete) names else names.drop(1)).forEach { File(dir, it).writeText("x") }
        if (lang == "en" && vad) File(packsDir, "en/vad").mkdirs().also { File(packsDir, "en/vad/silero_vad.onnx").writeText("x") }
        if (lang == "en" && lid) {
            File(packsDir, "en/lid").mkdirs()
            listOf("tiny-encoder.int8.onnx", "tiny-decoder.int8.onnx").forEach { File(packsDir, "en/lid/$it").writeText("x") }
        }
        installed.put(InstalledPacks.Entry(lang, version))
    }

    @Before
    fun setUp() {
        packsDir = tmp.newFolder("packs")
        installed = InstalledPacks(packsDir)
    }

    /*
     * Each audio chunk is coded by its first sample:
     *   n > 0   word "wn", shown at once
     *   -2      a word the model holds back until finish() (the real model emits words ~1.3 s late)
     *   -1      the pause detector reports a pause
     *   -3      room noise: not speech to the VAD, but the model would turn it into "ghost"
     *   -4      the soft start of a word, before the VAD notices speech; the model hears "pre"
     *   0       silence
     */
    private class FakeStream : AsrStream {
        val words = mutableListOf<String>()
        val heldBack = mutableListOf<String>()
        var closed = false
        var finished = false
        override fun accept(samples: FloatArray) {
            check(!finished) { "audio after finish" }
            val code = samples[0].toInt()
            if (code > 0) words += "w$code"
            if (code == -2) heldBack += "late"
            if (code == -3) words += "ghost"
            if (code == -4) words += "pre"
        }
        override fun decode() = words.joinToString(" ")
        override fun finish(): String { finished = true; words += heldBack; heldBack.clear(); return decode() }
        override fun close() { closed = true }
    }

    private class FakeEngine : AsrEngine {
        val streams = mutableListOf<FakeStream>()
        var closed = false
        override fun newStream() = FakeStream().also(streams::add)
        override fun close() { closed = true }
    }

    private class FakePauses : PauseDetector {
        var closed = false
        // Like Silero: once speech starts it counts as speech until the pause is reported.
        override var hearingSpeech = false
        override fun accept(samples: FloatArray): Boolean {
            val code = samples[0].toInt()
            if (code > 0 || code == -2) hearingSpeech = true
            if (code == -1) hearingSpeech = false
            return code == -1
        }
        override fun close() { closed = true }
    }

    /**
     * Names the language by the word codes in the audio: 1-99 English, 101-199 Spanish,
     * 201-299 Swedish, 301+ Portuguese. The most common one wins; no words means English.
     */
    private class FakeDetector : LanguageDetector {
        val checkedSeconds = mutableListOf<Double>()
        var closed = false
        override fun detect(samples: FloatArray): String {
            checkedSeconds += samples.size / 16_000.0
            val codes = (samples.indices step 1_600).map { samples[it].toInt() }.filter { it > 0 }
            return codes.groupingBy {
                when {
                    it < 100 -> "en"
                    it < 200 -> "es"
                    it < 300 -> "sv"
                    else -> "pt"
                }
            }.eachCount().maxByOrNull { it.value }?.key ?: "en"
        }
        override fun close() { closed = true }
    }

    private val engines = mutableListOf<FakeEngine>()
    private val enginesByLang = mutableMapOf<String, FakeEngine>()
    private val detectors = mutableListOf<FakeDetector>()
    private val pauseDetectors = mutableListOf<FakePauses>()
    private val logs = mutableListOf<String>()

    private fun listener(scheduler: TestCoroutineScheduler) = Listener(
        packsDir, installed,
        createEngine = { files -> FakeEngine().also { engines += it; enginesByLang[files.lang] = it } },
        createPauseDetector = { FakePauses().also(pauseDetectors::add) },
        createDetector = { FakeDetector().also(detectors::add) },
        dispatcher = StandardTestDispatcher(scheduler),
        log = { logs += it },
    )

    /**
     * 100 ms chunks, like the mic, so silence time is realistic. The first sample is the code.
     * [END] stands for the speaker pressing their button to translate now.
     */
    private fun audio(vararg codes: Int) = flowOf(
        *codes.map { if (it == END) Listener.END_OF_SENTENCE else FloatArray(1_600).apply { this[0] = it.toFloat() } }
            .toTypedArray(),
    )

    private companion object {
        const val END = -100
    }

    private fun silence(seconds: Int) = IntArray(seconds * 10)

    /** [chunks] of 100 ms of words with [code] (see [FakeDetector] for the languages). */
    private fun words(code: Int, chunks: Int) = IntArray(chunks) { code }

    @Test
    fun partialsGrowAndAPauseMakesThemFinal() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(1, 0, 2, -1, 3, -1)).toList()
        assertEquals(
            listOf(
                Heard.Partial("w1"),
                Heard.Partial("w1 w2"),
                Heard.Final("w1 w2"),
                Heard.Partial("w3"),
                Heard.Final("w3"),
            ),
            heard,
        )
        assertTrue(logs.any { it.startsWith("asr final lang=en reason=pause chars=5") })
    }

    @Test
    fun aPauseMakesTheModelEmitTheWordsItHeldBack() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(1, -2, -1)).toList()
        assertEquals(listOf(Heard.Partial("w1"), Heard.Partial("w1 late"), Heard.Final("w1 late")), heard)
    }

    @Test
    fun eachUtteranceGetsAFreshStream() = runTest {
        installFake("en")
        listener(testScheduler).listen("en", audio(1, -1, 2, -1)).toList()
        // One per utterance, plus the one waiting when the audio ended.
        val streams = engines.single().streams
        assertEquals(3, streams.size)
        assertTrue("every stream is freed", streams.all { it.closed })
        assertTrue(pauseDetectors.single().closed)
    }

    @Test
    fun turningTheMicOffFinishesTheLastUtterance() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(1, 2, -2)).toList()
        assertEquals(
            listOf(Heard.Partial("w1"), Heard.Partial("w1 w2"), Heard.Partial("w1 w2 late"), Heard.Final("w1 w2 late")),
            heard,
        )
        assertTrue(logs.any { it.contains("reason=stop") })
    }

    @Test
    fun silenceAloneProducesNothing() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(0, 0, -1, 0)).toList()
        assertTrue(heard.isEmpty())
    }

    @Test
    fun theModelStaysLoadedBetweenListens() = runTest {
        installFake("en"); installFake("es")
        val l = listener(testScheduler)
        l.listen("en", audio(1)).toList()
        l.listen("es", audio(1)).toList()
        l.listen("en", audio(1)).toList()
        assertEquals("one load per language", 2, engines.size)
    }

    @Test
    fun updatedPackReloadsTheModel() = runTest {
        installFake("en"); installFake("es", version = 1)
        val l = listener(testScheduler)
        l.listen("es", audio(1)).toList()
        installFake("es", version = 2)
        l.listen("es", audio(1)).toList()
        assertEquals(2, engines.size)
        assertTrue(engines[0].closed)
    }

    @Test
    fun missingOrIncompletePackIsReported() = runTest {
        installFake("en")
        val l = listener(testScheduler)
        try {
            l.listen("es", audio(1)).toList(); fail("expected an error")
        } catch (e: PackUnavailableException) {
            assertEquals(PackUnavailableException.Reason.PACK_NOT_INSTALLED, e.reason)
        }
        installFake("es", complete = false)
        try {
            l.listen("es", audio(1)).toList(); fail("expected an error")
        } catch (e: PackUnavailableException) {
            assertEquals(PackUnavailableException.Reason.PACK_OUTDATED, e.reason)
        }
    }

    @Test
    fun englishPackWithoutThePauseModelNeedsAnUpdate() = runTest {
        installFake("en", vad = false); installFake("es")
        try {
            listener(testScheduler).listen("es", audio(1)).toList(); fail("expected an error")
        } catch (e: PackUnavailableException) {
            assertEquals(PackUnavailableException.Reason.PACK_OUTDATED, e.reason)
            assertEquals("en", e.lang)
        }
    }

    // ---- Turning the mic off after silence ----

    @Test
    fun theMicTurnsOffAfterTheSilenceTimeout() = runTest {
        installFake("en")
        val consumed = mutableListOf<Int>()
        val codes = intArrayOf(1, -1) + silence(10) + intArrayOf(5)
        val audio = audio(*codes).onEach { consumed += it[0].toInt() }
        val heard = listener(testScheduler).listen("en", audio, silenceTimeoutSeconds = 10).toList()
        assertEquals(listOf(Heard.Partial("w1"), Heard.Final("w1"), Heard.SilenceTimeout(10)), heard)
        assertTrue("audio after the timeout is never read", 5 !in consumed)
        assertTrue(logs.any { it.startsWith("asr mic off lang=en after 10s") })
    }

    @Test
    fun speechRestartsTheSilenceClock() = runTest {
        installFake("en")
        val codes = silence(9) + intArrayOf(1, -1) + silence(9) + intArrayOf(2, -1)
        val heard = listener(testScheduler).listen("en", audio(*codes), silenceTimeoutSeconds = 10).toList()
        assertTrue(heard.none { it is Heard.SilenceTimeout })
        assertEquals(listOf(Heard.Final("w1"), Heard.Final("w2")), heard.filterIsInstance<Heard.Final>())
    }

    @Test
    fun silenceBeforeAnyoneSpeaksAlsoCounts() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(*silence(10)), silenceTimeoutSeconds = 10).toList()
        assertEquals(listOf(Heard.SilenceTimeout(10)), heard)
    }

    @Test
    fun zeroMeansTheMicStaysOn() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(*silence(30)), silenceTimeoutSeconds = 0).toList()
        assertTrue(heard.isEmpty())
    }

    @Test
    fun roomNoiseDoesNotKeepTheMicOn() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(*IntArray(100) { -3 }), silenceTimeoutSeconds = 10).toList()
        assertEquals(listOf(Heard.SilenceTimeout(10)), heard)
    }

    // ---- Only speech reaches the recognizer ----

    @Test
    fun noiseWithoutSpeechNeverBecomesText() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(-3, -3, 0, -3, -1, -3)).toList()
        assertTrue(heard.isEmpty())
        assertTrue("nothing to log", logs.none { it.startsWith("asr final") })
    }

    @Test
    fun noiseBetweenSentencesIsIgnored() = runTest {
        installFake("en")
        // Noise right before speech (within the 0.6 s kept) would be heard with the first word;
        // here it stops 0.7 s before the next sentence, so none of it is.
        val codes = intArrayOf(1, -1) + IntArray(10) { -3 } + IntArray(7) + intArrayOf(2, -1)
        val heard = listener(testScheduler).listen("en", audio(*codes)).toList()
        assertEquals(listOf(Heard.Final("w1"), Heard.Final("w2")), heard.filterIsInstance<Heard.Final>())
    }

    @Test
    fun theStartOfAWordBeforeTheVadNoticesIsKept() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(0, -4, 1, -1)).toList()
        assertEquals(Heard.Final("pre w1"), heard.filterIsInstance<Heard.Final>().single())
    }

    @Test
    fun onlyTheLastMomentBeforeSpeechIsKept() = runTest {
        installFake("en")
        // Noise 1 s before speech is outside the 0.6 s kept, so it is not heard.
        val heard = listener(testScheduler).listen("en", audio(-3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, -1)).toList()
        assertEquals(Heard.Final("w1"), heard.filterIsInstance<Heard.Final>().single())
    }

    // ---- The speaker ends the sentence with a button ----

    @Test
    fun theButtonMakesTheSentenceFinalWithoutWaitingForAPause() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(1, -2, END, 3, -1)).toList()
        assertEquals(listOf(Heard.Final("w1 late"), Heard.Final("w3")), heard.filterIsInstance<Heard.Final>())
        assertTrue(heard.filterIsInstance<Heard.Final>().first().byButton)
        assertTrue(logs.any { it.startsWith("asr final lang=en reason=button") })
    }

    @Test
    fun theButtonWithNothingSaidDoesNothing() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(0, END, 0)).toList()
        assertTrue(heard.isEmpty())
    }

    @Test
    fun aPauseRightAfterTheButtonDoesNotRepeatTheSentence() = runTest {
        installFake("en")
        val heard = listener(testScheduler).listen("en", audio(1, END, -1)).toList()
        assertEquals(listOf(Heard.Final("w1")), heard.filterIsInstance<Heard.Final>())
    }

    // ---- Automatic language detection (M7) ----

    private val both = listOf("en", "es")

    @Test
    fun spanishHeardWhileExpectingEnglishMovesToTheSpanishRecognizer() = runTest {
        installFake("en"); installFake("es")
        val heard = listener(testScheduler).listen("en", audio(*words(101, 20), -1), detectAmong = both).toList()
        val switch = heard.indexOf(Heard.Language("es"))
        assertTrue("switched: $heard", switch > 0)
        // Before the check the English recognizer was showing captions; after it, the Spanish one.
        assertTrue(heard.take(switch).all { it is Heard.Partial })
        assertEquals(Heard.Final(List(20) { "w101" }.joinToString(" ")), heard.filterIsInstance<Heard.Final>().single())
        // The Spanish recognizer heard the whole sentence, from the first word.
        assertEquals(20, enginesByLang.getValue("es").streams.first().words.size)
        assertTrue(logs.any { it.startsWith("lid detected=es -> es") })
    }

    @Test
    fun theLanguageIsCheckedAfterOnePointFiveSecondsThenAsTheSentenceGrows() = runTest {
        installFake("en"); installFake("es")
        listener(testScheduler).listen("en", audio(*words(1, 50), -1), detectAmong = both).toList()
        // Two checks agreed by 3 s, so the language is settled and there is no check at the end
        // (it would delay the translation).
        assertEquals(listOf(1.5, 3.0, 4.5), detectors.single().checkedSeconds)
    }

    @Test
    fun whenChecksDisagreeTheWholeSentenceIsCheckedAtTheEnd() = runTest {
        installFake("en"); installFake("es")
        // Starts with something that sounds Swedish, then English.
        listener(testScheduler).listen("en", audio(*words(201, 10), *words(1, 30), -1), detectAmong = both).toList()
        assertEquals(listOf(1.5, 3.0, 4.0), detectors.single().checkedSeconds)
    }

    @Test
    fun aSentenceUnderThreeSecondsIsCheckedAgainAtTheEnd() = runTest {
        installFake("en"); installFake("es")
        listener(testScheduler).listen("en", audio(*words(1, 25), -1), detectAmong = both).toList()
        assertEquals(listOf(1.5, 2.5), detectors.single().checkedSeconds)
    }

    @Test
    fun noFinalCheckWhenAlmostNothingWasAddedSinceTheLastOne() = runTest {
        installFake("en"); installFake("es")
        listener(testScheduler).listen("en", audio(*words(1, 17), -1), detectAmong = both).toList()
        assertEquals(listOf(1.5), detectors.single().checkedSeconds)
    }

    @Test
    fun aShortReplyIsTooShortToJudgeAndStaysWithTheExpectedLanguage() = runTest {
        installFake("en"); installFake("es")
        val heard = listener(testScheduler).listen("en", audio(*words(101, 10), -1), detectAmong = both).toList()
        assertTrue(heard.none { it is Heard.Language })
        assertTrue(detectors.isEmpty() || detectors.single().checkedSeconds.isEmpty())
        assertEquals(10, enginesByLang.getValue("en").streams.first().words.size)
    }

    @Test
    fun aSentenceTheDetectorCannotPlaceStaysWithTheExpectedLanguage() = runTest {
        // On real voices Whisper tiny often names a language that is neither (Greek, Chinese,
        // Latin for Spanish and Swedish speech; phone test 2026-12-08), so nothing is thrown away.
        installFake("en"); installFake("es")
        val heard = listener(testScheduler).listen("en", audio(*words(201, 25), -1, 1, -1), detectAmong = both).toList()
        assertEquals(2, heard.filterIsInstance<Heard.Final>().size)
        assertTrue(heard.none { it is Heard.Language })
        assertTrue(logs.none { it.startsWith("lid dropped") })
    }

    @Test
    fun shortSpeechInAnotherLanguageIsNotDropped() = runTest {
        installFake("en"); installFake("es")
        // 1.8 s: long enough to check.
        val heard = listener(testScheduler).listen("en", audio(*words(201, 18), -1), detectAmong = both).toList()
        assertEquals(1, heard.filterIsInstance<Heard.Final>().size)
    }

    @Test
    fun portugueseCountsAsSpanish() = runTest {
        installFake("en"); installFake("es")
        val heard = listener(testScheduler).listen("en", audio(*words(301, 20), -1), detectAmong = both).toList()
        assertTrue(heard.contains(Heard.Language("es")))
    }

    @Test
    fun eachSentenceStartsWithTheExpectedLanguageAgain() = runTest {
        installFake("en"); installFake("es")
        val heard = listener(testScheduler).listen("en", audio(*words(101, 20), -1, *words(1, 5), -1), detectAmong = both).toList()
        // After the Spanish sentence, the listener announces it is back on English.
        val finals = heard.filterIsInstance<Heard.Final>()
        assertEquals(2, finals.size)
        assertEquals(Heard.Language("en"), heard[heard.indexOf(finals[0]) + 1])
        assertEquals(5, enginesByLang.getValue("en").streams.last { it.words.isNotEmpty() }.words.size)
    }

    @Test
    fun withoutDetectionNothingIsChecked() = runTest {
        installFake("en"); installFake("es")
        val heard = listener(testScheduler).listen("en", audio(*words(101, 20), -1)).toList()
        assertTrue(heard.none { it is Heard.Language })
        assertTrue(detectors.isEmpty())
    }

    @Test
    fun anEnglishPackWithoutTheDetectorStillListens() = runTest {
        installFake("en", lid = false); installFake("es")
        val heard = listener(testScheduler).listen("en", audio(*words(101, 20), -1), detectAmong = both).toList()
        assertEquals(1, heard.filterIsInstance<Heard.Final>().size)
        assertTrue(detectors.isEmpty())
        assertTrue(logs.any { it.startsWith("lid unavailable") })
    }

    @Test
    fun aSentenceThatComesToNothingTakesBackItsPartial() = runTest {
        // Like the per-sentence engine: "…" while hearing speech, then the model finds no words.
        class Empty : AsrStream {
            var heard = false
            override fun accept(samples: FloatArray) { heard = true }
            override fun decode() = if (heard) SentenceAsrEngine.HEARING else ""
            override fun finish() = ""
            override fun close() {}
        }
        installFake("en")
        val l = Listener(
            packsDir, installed,
            createEngine = { object : AsrEngine { override fun newStream() = Empty(); override fun close() {} } },
            createPauseDetector = { FakePauses() },
            dispatcher = StandardTestDispatcher(testScheduler),
            log = { logs += it },
        )
        val heard = l.listen("en", audio(1, 1, -1)).toList()
        assertEquals(listOf(Heard.Partial(SentenceAsrEngine.HEARING), Heard.Partial("")), heard)
    }

    @Test
    fun theDetectorIsLoadedOnceAndKept() = runTest {
        installFake("en"); installFake("es")
        val l = listener(testScheduler)
        l.listen("en", audio(*words(1, 20), -1), detectAmong = both).toList()
        l.listen("es", audio(*words(101, 20), -1), detectAmong = both).toList()
        assertEquals(1, detectors.size)
        assertTrue(!detectors.single().closed)
    }

    /** Two per-sentence languages on the one shared Parakeet model. */
    private fun installShared() {
        val dir = File(packsDir, "parakeet-v3/asr").apply { mkdirs() }
        listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt").forEach { File(dir, it).writeText("x") }
        installed.put(InstalledPacks.Entry("parakeet-v3", 1))
        for (lang in listOf("sv", "it")) {
            app.voicetranslator.packs.PackEntry(lang, lang, 1, emptyMap(), recognizer = "per_sentence", needs = listOf("parakeet-v3"))
                .writeTo(File(packsDir, lang).apply { mkdirs() })
            installed.put(InstalledPacks.Entry(lang, 1))
        }
    }

    @Test
    fun twoLanguagesOnTheSharedModelLoadItOnce() = runTest {
        installShared()
        val l = listener(testScheduler)
        l.preload("sv")
        l.preload("it")
        assertEquals("one copy in memory for both", 1, engines.size)
        l.keepOnly(setOf("it"))
        assertTrue("Italian still uses it", !engines.single().closed)
        l.keepOnly(emptySet())
        assertTrue(engines.single().closed)
    }
}
