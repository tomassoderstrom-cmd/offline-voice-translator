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

    private fun installFake(lang: String, version: Int = 1, complete: Boolean = true, vad: Boolean = true) {
        val dir = File(packsDir, "$lang/asr").apply { mkdirs() }
        val names = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")
        (if (complete) names else names.drop(1)).forEach { File(dir, it).writeText("x") }
        if (lang == "en" && vad) File(packsDir, "en/vad").mkdirs().also { File(packsDir, "en/vad/silero_vad.onnx").writeText("x") }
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

    private val engines = mutableListOf<FakeEngine>()
    private val pauseDetectors = mutableListOf<FakePauses>()
    private val logs = mutableListOf<String>()

    private fun listener(scheduler: TestCoroutineScheduler) = Listener(
        packsDir, installed,
        createEngine = { FakeEngine().also(engines::add) },
        createPauseDetector = { FakePauses().also(pauseDetectors::add) },
        dispatcher = StandardTestDispatcher(scheduler),
        log = { logs += it },
    )

    /** 100 ms chunks, like the mic, so silence time is realistic. The first sample is the code. */
    private fun audio(vararg codes: Int) =
        flowOf(*codes.map { FloatArray(1_600).apply { this[0] = it.toFloat() } }.toTypedArray())

    private fun silence(seconds: Int) = IntArray(seconds * 10)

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
}
