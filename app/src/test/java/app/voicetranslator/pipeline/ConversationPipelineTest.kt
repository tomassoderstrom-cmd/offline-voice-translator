package app.voicetranslator.pipeline

import app.voicetranslator.packs.Gender
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationPipelineTest {
    /*
     * Each mic chunk is coded by its first sample, as in ListenerTest:
     *   n > 0  the word "wn"
     *   -1     a pause: the words so far are final
     *   -9     the silence timeout runs out
     *   -5/-6  language detection: the sentence is Spanish / English from here on
     *   -7     language detection: the sentence was neither, and is dropped
     */
    private class FakeInput(private val missing: Set<String> = emptySet()) : SpeechInput {
        /** Every chunk the recognizer received, as (language, code). */
        val received = mutableListOf<Pair<String, Int>>()
        val listens = mutableListOf<String>()
        /** The languages each listen was asked to tell apart (empty: no detection). */
        val detects = mutableListOf<List<String>>()
        var detectionPreloaded = false

        override fun listen(lang: String, audio: Flow<FloatArray>, silenceTimeoutSeconds: Int, detectAmong: List<String>): Flow<Heard> = flow {
            listens += lang
            detects += detectAmong
            val words = mutableListOf<String>()
            audio.transformWhile { chunk ->
                val code = chunk.firstOrNull()?.toInt() ?: 0
                received += lang to code
                if (code > 0) {
                    words += "w$code"
                    emit(Heard.Partial(words.joinToString(" ")))
                }
                if (code == -1 && words.isNotEmpty()) {
                    emit(Heard.Final(words.joinToString(" ")).also { it.finishMillis = 100 })
                    words.clear()
                }
                if (chunk.isEmpty() && words.isNotEmpty()) { // the speaker's button
                    emit(Heard.Final(words.joinToString(" ")).also { it.finishMillis = 100; it.byButton = true })
                    words.clear()
                }
                if (code == -9) emit(Heard.SilenceTimeout(silenceTimeoutSeconds))
                if (code == -5) emit(Heard.Language("es"))
                if (code == -6) emit(Heard.Language("en"))
                code != -9
            }.collect { emit(it) }
            if (words.isNotEmpty()) emit(Heard.Final(words.joinToString(" ")))
        }

        override suspend fun preload(lang: String) {
            if (lang in missing) throw PackUnavailableException(PackUnavailableException.Reason.PACK_NOT_INSTALLED, lang)
        }

        override suspend fun preloadDetection() { detectionPreloaded = true }

        val kept = mutableListOf<Set<String>>()
        override suspend fun keepOnly(langs: Set<String>) { kept += langs }
    }

    private class FakeTranslator(private val millis: Long = 50) : TextTranslator {
        val calls = mutableListOf<String>()
        override suspend fun translate(text: String, from: String, to: String): String {
            calls += text
            delay(millis)
            return "$to:$text"
        }
        override suspend fun preload(from: String, to: String) = Unit
    }

    /** Speaking takes [millis] of playback; the first audio comes after [firstAudioMillis]. */
    private class FakeOutput(private val millis: Long = 1000, private val firstAudioMillis: Long = 200) : SpeechOutput {
        val spoken = mutableListOf<Pair<String, String>>()
        val speeds = mutableListOf<Float>()
        val genders = mutableListOf<Gender>()
        val preloaded = mutableListOf<Pair<String, Gender>>()
        var finished = 0
        override suspend fun speak(text: String, lang: String, gender: Gender, speed: Float, onFirstAudio: () -> Unit) {
            spoken += text to lang
            genders += gender
            speeds += speed
            delay(firstAudioMillis)
            onFirstAudio()
            delay(millis - firstAudioMillis)
            finished++
        }
        override suspend fun preload(lang: String, gender: Gender) { preloaded += lang to gender }
    }

    private class Rig(
        scope: TestScope,
        val input: FakeInput = FakeInput(),
        val translator: FakeTranslator = FakeTranslator(),
        val output: FakeOutput = FakeOutput(),
        speed: Float = 1f,
        pause: Float = 0.5f,
        autoDetect: Boolean = false,
        /** Languages without speech recognition: their speaker types. */
        typing: Set<String> = emptySet(),
    ) {
        val mic = Channel<FloatArray>(Channel.UNLIMITED)
        val logs = mutableListOf<String>()
        val pipeline = ConversationPipeline(
            languages = mapOf(Side.NEAR to "en", Side.FAR to "es"),
            input = input,
            translator = translator,
            output = output,
            audioSource = { mic.receiveAsFlow() },
            gender = { if (it == Side.NEAR) Gender.MALE else Gender.FEMALE },
            speed = { speed },
            pauseSeconds = { pause },
            autoDetect = { autoDetect },
            canHear = { it !in typing },
            silenceTimeoutSeconds = { 10 },
            scope = scope.backgroundScope,
            clock = { scope.testScheduler.currentTime * 1_000_000 },
            log = { logs += it },
        )
        val state get() = pipeline.state.value

        fun say(vararg codes: Int) = codes.forEach { mic.trySend(floatArrayOf(it.toFloat())) }
    }

    @Test
    fun `a sentence is translated, spoken to the other person, and then they are listened to`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        assertEquals(Phase.LISTENING, rig.state.phase)
        assertEquals(Side.NEAR, rig.state.listeningTo)

        rig.say(1, 2)
        runCurrent()
        assertEquals("w1 w2", rig.state.partial)

        rig.say(-1)
        runCurrent()
        advanceTimeBy(60) // translation
        runCurrent()
        assertEquals(Phase.SPEAKING, rig.state.phase)
        assertEquals(listOf(Turn(Side.NEAR, "w1 w2", "es:w1 w2")), rig.state.turns)
        assertEquals(listOf("es:w1 w2" to "es"), rig.output.spoken)

        advanceTimeBy(1000) // playback
        runCurrent()
        assertEquals(Phase.LISTENING, rig.state.phase)
        assertEquals(Side.FAR, rig.state.listeningTo)
        assertEquals(listOf("en", "es"), rig.input.listens)
        assertEquals("", rig.state.partial)

        // The other person answers, and it goes back the other way.
        advanceTimeBy(400)
        rig.say(3, -1)
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals(Turn(Side.FAR, "w3", "en:w3"), rig.state.turns.last())
        assertEquals("en:w3" to "en", rig.output.spoken.last())
    }

    @Test
    fun `the mic is muted while the translation plays and just after, so the app does not hear itself`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals(Phase.SPEAKING, rig.state.phase)

        rig.say(7) // the phone's own voice, during playback
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(Phase.LISTENING, rig.state.phase)
        rig.say(8) // room echo, 300 ms guard still running
        runCurrent()
        advanceTimeBy(400)
        rig.say(9) // the other person, after the guard
        runCurrent()

        val heardByEs = rig.input.received.filter { it.first == "es" }.map { it.second }
        assertEquals(listOf(9), heardByEs)
        assertEquals("w9", rig.state.partial)
    }

    @Test
    fun `translations are spoken at the chosen speed`() = runTest {
        val rig = Rig(this, speed = 0.8f)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals(listOf(0.8f), rig.output.speeds)
    }

    @Test
    fun `the timing of each turn is logged`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        runCurrent()
        advanceTimeBy(2000)
        runCurrent()
        val turn = rig.logs.single { it.startsWith("turn ") }
        // pause 500 + finish 100 + mt 50 + first audio 200
        assertTrue(turn, turn.startsWith("turn en->es chars=2 pause=500ms finish=100ms mt=50ms ttsStart=200ms endOfSpeechToAudio=850ms"))
    }

    @Test
    fun `a longer pause setting counts in the logged time from end of speech`() = runTest {
        val rig = Rig(this, pause = 1.2f)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        runCurrent()
        advanceTimeBy(2000)
        runCurrent()
        val turn = rig.logs.single { it.startsWith("turn ") }
        assertTrue(turn, turn.contains("pause=1200ms") && turn.contains("endOfSpeechToAudio=1550ms"))
    }

    @Test
    fun `tapping the other side while listening switches language and drops the unfinished words`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1)
        runCurrent()
        rig.pipeline.tap(Side.FAR)
        runCurrent()
        assertEquals(Side.FAR, rig.state.listeningTo)
        assertEquals("", rig.state.partial)

        rig.say(2, -1)
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals(listOf(Turn(Side.FAR, "w2", "en:w2")), rig.state.turns)
        assertEquals(listOf("en", "es"), rig.input.listens)
    }

    @Test
    fun `tapping during playback stops the speech and listens to whoever tapped`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        runCurrent()
        advanceTimeBy(300)
        runCurrent()
        assertEquals(Phase.SPEAKING, rig.state.phase)

        rig.pipeline.tap(Side.NEAR) // the same person wants to go on
        runCurrent()
        assertEquals(0, rig.output.finished)
        assertEquals(Phase.LISTENING, rig.state.phase)
        assertEquals(Side.NEAR, rig.state.listeningTo)
    }

    @Test
    fun `live translated captions follow the partial text`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        advanceTimeBy(1000) // so the first partial may be translated at once
        rig.say(1)
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals("es:w1", rig.state.partialTranslation)

        rig.say(2) // too soon after the last live translation
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals("es:w1", rig.state.partialTranslation)

        advanceTimeBy(500)
        rig.say(3)
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals("es:w1 w2 w3", rig.state.partialTranslation)
    }

    @Test
    fun `the mic turns off after the silence timeout and says why`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(-9)
        runCurrent()
        assertEquals(Phase.OFF, rig.state.phase)
        assertNull(rig.state.listeningTo)
        assertEquals(Notice.MicTimedOut(10), rig.state.notice)

        rig.pipeline.tap(Side.FAR) // starting again clears the notice
        runCurrent()
        assertNull(rig.state.notice)
        assertEquals(Phase.LISTENING, rig.state.phase)
    }

    @Test
    fun `a missing pack stops before listening and names the language`() = runTest {
        val rig = Rig(this, input = FakeInput(missing = setOf("es")))
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        assertEquals(Phase.OFF, rig.state.phase)
        assertEquals(Notice.PackMissing("es", outdated = false), rig.state.notice)
        assertTrue(rig.input.listens.isEmpty())
    }

    @Test
    fun `reset stops and clears the conversation and its note`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        runCurrent()
        advanceTimeBy(2000)
        runCurrent()
        rig.say(-9) // the mic times out, which leaves a note
        runCurrent()
        assertEquals(1, rig.state.turns.size)
        assertEquals(Notice.MicTimedOut(10), rig.state.notice)

        rig.pipeline.reset()
        runCurrent()
        assertEquals(Phase.OFF, rig.state.phase)
        assertTrue(rig.state.turns.isEmpty())
        assertNull(rig.state.notice)
    }

    @Test
    fun `stop turns the mic off and keeps the history`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        runCurrent()
        advanceTimeBy(2000)
        runCurrent()
        rig.pipeline.stop()
        runCurrent()
        assertEquals(Phase.OFF, rig.state.phase)
        assertEquals(1, rig.state.turns.size)

        rig.pipeline.clearHistory()
        assertTrue(rig.state.turns.isEmpty())
    }

    // ---- The speaker ends the sentence with their button ----

    @Test
    fun `tapping your own side while talking translates at once`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, 2)
        runCurrent()
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        assertEquals(listOf(Turn(Side.NEAR, "w1 w2", "es:w1 w2")), rig.state.turns)
        advanceTimeBy(1000)
        runCurrent()
        val turn = rig.logs.single { it.startsWith("turn ") }
        assertTrue(turn, turn.contains("pause=0ms") && turn.contains("byButton=true"))
    }

    @Test
    fun `tapping your own side before saying anything changes nothing`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        assertEquals(Phase.LISTENING, rig.state.phase)
        assertEquals(listOf("en"), rig.input.listens)
        assertTrue(rig.input.received.isEmpty())
    }

    // ---- Automatic language detection (M7) ----

    /** Lets a sentence finish, be translated and spoken, and the echo guard pass. */
    private fun TestScope.finishTurn() {
        runCurrent()
        advanceTimeBy(60)
        runCurrent()
        advanceTimeBy(1400)
        runCurrent()
    }

    @Test
    fun `with detection on, each listen tells both languages apart and the detector is loaded first`() = runTest {
        val rig = Rig(this, autoDetect = true)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        assertTrue(rig.input.detectionPreloaded)
        assertEquals(listOf(listOf("en", "es")), rig.input.detects)
    }

    @Test
    fun `with detection off, nothing is detected`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        assertTrue(!rig.input.detectionPreloaded)
        assertEquals(listOf(emptyList<String>()), rig.input.detects)
    }

    @Test
    fun `a sentence heard in the other language belongs to the other side`() = runTest {
        val rig = Rig(this, autoDetect = true)
        rig.pipeline.tap(Side.NEAR) // expecting English
        runCurrent()
        rig.say(1, -5)
        runCurrent()
        // The captions move to the Spanish speaker's half.
        assertEquals(Side.FAR, rig.state.listeningTo)
        rig.say(101, -1)
        finishTurn()
        assertEquals(Turn(Side.FAR, "w1 w101", "en:w1 w101"), rig.state.turns.single())
        assertEquals("en:w1 w101" to "en", rig.output.spoken.single())
        // The English speaker is expected next.
        assertEquals(Side.NEAR, rig.state.listeningTo)
        assertEquals(listOf("en", "en"), rig.input.listens)
    }

    @Test
    fun `the same person can speak twice in a row`() = runTest {
        val rig = Rig(this, autoDetect = true)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        finishTurn()
        assertEquals(Side.FAR, rig.state.listeningTo) // Spanish expected next…
        rig.say(-6, 2, -1) // …but the English speaker carries on
        finishTurn()
        assertEquals(listOf(Turn(Side.NEAR, "w1", "es:w1"), Turn(Side.NEAR, "w2", "es:w2")), rig.state.turns)
        assertEquals(Side.FAR, rig.state.listeningTo)
    }

    @Test
    fun `tapping a side during a conversation forces that language for the next sentence`() = runTest {
        val rig = Rig(this, autoDetect = true)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.pipeline.tap(Side.FAR)
        runCurrent()
        assertEquals(listOf("en", "es"), rig.input.listens)
        assertEquals(listOf(listOf("en", "es"), emptyList()), rig.input.detects)
        // After that sentence, detection is back on.
        rig.say(101, -1)
        finishTurn()
        assertEquals(listOf("en", "es"), rig.input.detects.last())
    }

    @Test
    fun `choosing another language for the other person stops, clears the history and frees the old one`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        advanceTimeBy(3000); runCurrent()
        assertEquals(1, rig.state.turns.size)
        assertTrue(rig.pipeline.modelsLoaded)
        assertEquals(setOf("en", "es"), rig.input.kept.last())

        rig.pipeline.setLanguage(Side.FAR, "de")
        runCurrent()
        assertEquals(Phase.OFF, rig.state.phase)
        assertTrue("old turns were in another language", rig.state.turns.isEmpty())
        assertEquals("de", rig.pipeline.lang(Side.FAR))
        assertEquals(mapOf(Side.NEAR to "en", Side.FAR to "de"), rig.pipeline.languages.value)
        assertFalse("German is not loaded yet", rig.pipeline.modelsLoaded)

        rig.pipeline.tap(Side.FAR)
        runCurrent()
        assertEquals("de", rig.input.listens.last())
        assertEquals("Spanish models are let go", setOf("en", "de"), rig.input.kept.last())
        assertTrue(rig.pipeline.modelsLoaded)
    }

    @Test
    fun `choosing the language already in use changes nothing`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        advanceTimeBy(3000); runCurrent()
        rig.pipeline.setLanguage(Side.FAR, "es")
        runCurrent()
        assertEquals(1, rig.state.turns.size)
        assertEquals(Phase.LISTENING, rig.state.phase)
    }

    @Test
    fun `swapping the languages keeps the history, each turn on the side that now speaks its language`() = runTest {
        val rig = Rig(this)
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        advanceTimeBy(3000); runCurrent()
        assertEquals(listOf(Turn(Side.NEAR, "w1", "es:w1")), rig.state.turns)

        rig.pipeline.setLanguages(mapOf(Side.NEAR to "es", Side.FAR to "en"))
        runCurrent()
        assertEquals(Phase.OFF, rig.state.phase)
        assertEquals("the English sentence is now the far side's", listOf(Turn(Side.FAR, "w1", "es:w1")), rig.state.turns)
    }

    @Test
    fun `neither side has to speak English`() = runTest {
        val rig = Rig(this)
        rig.pipeline.setLanguages(mapOf(Side.NEAR to "sv", Side.FAR to "de"))
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        assertEquals("sv", rig.input.listens.last())
        assertEquals("English recognition is let go", setOf("sv", "de"), rig.input.kept.last())
        rig.say(1, -1)
        advanceTimeBy(3000); runCurrent()
        assertEquals(listOf(Turn(Side.NEAR, "w1", "de:w1")), rig.state.turns)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `both sides can't speak the same language`() = runTest {
        Rig(this).pipeline.setLanguages(mapOf(Side.NEAR to "es", Side.FAR to "es"))
    }

    @Test
    fun `each person's words are spoken in their own voice`() = runTest {
        val rig = Rig(this) // the owner (NEAR) picked male, the other person female
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        assertEquals(setOf("es" to Gender.MALE, "en" to Gender.FEMALE), rig.output.preloaded.toSet())
        rig.say(1, -1)
        finishTurn()
        rig.say(2, -1)
        finishTurn()
        assertEquals(listOf(Gender.MALE, Gender.FEMALE), rig.output.genders)
    }

    @Test
    fun `a typed sentence starts the conversation, is spoken, and then the other person is listened to`() = runTest {
        val rig = Rig(this, autoDetect = true, typing = setOf("es"))
        rig.pipeline.type(Side.FAR, "  hola  ")
        finishTurn()
        assertEquals(listOf(Turn(Side.FAR, "hola", "en:hola")), rig.state.turns)
        assertEquals(listOf("en:hola" to "en"), rig.output.spoken)
        assertEquals(Phase.LISTENING, rig.state.phase)
        assertEquals(Side.NEAR, rig.state.listeningTo)
        assertEquals("no Spanish recognizer is loaded or listened for", listOf("en"), rig.input.listens.distinct())
        assertTrue(rig.logs.any { it.startsWith("turn es->en") && it.endsWith("typed=true") })
    }

    @Test
    fun `after the speaking person, the mic keeps listening to them while the other types`() = runTest {
        val rig = Rig(this, typing = setOf("es"))
        rig.pipeline.tap(Side.NEAR)
        runCurrent()
        rig.say(1, -1)
        finishTurn()
        assertEquals(Side.NEAR, rig.state.listeningTo) // not FAR: nobody can hear Spanish
        rig.pipeline.type(Side.FAR, "hola") // typed while the mic listens
        finishTurn()
        assertEquals(listOf(Turn(Side.NEAR, "w1", "es:w1"), Turn(Side.FAR, "hola", "en:hola")), rig.state.turns)
        assertEquals(Side.NEAR, rig.state.listeningTo)
    }

    @Test
    fun `typing nothing does nothing`() = runTest {
        val rig = Rig(this, typing = setOf("es"))
        rig.pipeline.type(Side.FAR, "   ")
        runCurrent()
        assertEquals(Phase.OFF, rig.state.phase)
    }
}
