package app.voicetranslator.pipeline

import android.util.Log
import app.voicetranslator.audio.MicUnavailableException
import app.voicetranslator.packs.Gender
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

/** The two people at the table. NEAR holds the phone (bottom half); FAR sits opposite (top half, upside down). */
enum class Side {
    NEAR, FAR;

    val other: Side get() = if (this == NEAR) FAR else NEAR
}

/** One finished exchange: what [side] said, and its translation for the other person. */
data class Turn(val side: Side, val original: String, val translation: String)

enum class Phase { OFF, LOADING, LISTENING, TRANSLATING, SPEAKING }

/** Something the people at the table should know, shown until the next start. */
sealed interface Notice {
    data class MicTimedOut(val seconds: Int) : Notice
    data class PackMissing(val lang: String, val outdated: Boolean) : Notice
    data class MicProblem(val detail: String) : Notice
    data object LowMemory : Notice
    data class Failed(val detail: String) : Notice
}

data class ConversationState(
    val phase: Phase = Phase.OFF,
    /** Whose language the mic is listening for. */
    val listeningTo: Side? = null,
    val turns: List<Turn> = emptyList(),
    /** The current speaker's words so far (live caption). */
    val partial: String = "",
    /** A translation of [partial], refreshed about twice a second (live translated caption). */
    val partialTranslation: String = "",
    val notice: Notice? = null,
)

/**
 * Runs a conversation: listen to one person, translate, speak the translation to the other, then
 * listen to the other person (PLAN.md decision 2). The mic stays on between turns, but its audio
 * is dropped while a translation plays and briefly after, so the app does not hear itself
 * (decision 3). Tapping a side switches to that person at any time, cancelling what is going on.
 * The mic turns off after the silence timeout.
 *
 * With [autoDetect] (M7), the listener also works out which language each sentence is in, so a
 * sentence belongs to the side of the language heard, whoever was expected to speak. Tapping a
 * side then forces that side's language for its next sentence.
 */
class ConversationPipeline(
    /** The starting pair; either side's language can be changed with [setLanguage]. */
    languages: Map<Side, String>,
    private val input: SpeechInput,
    private val translator: TextTranslator,
    private val output: SpeechOutput,
    private val audioSource: () -> Flow<FloatArray>,
    /** The voice that speaks a side's words (Settings: each person picks their own). */
    private val gender: (Side) -> Gender,
    private val speed: () -> Float = { 1f },
    /** How long a silence ends a sentence (Settings); only used here to log the timing. */
    private val pauseSeconds: () -> Float = { SileroPauseDetector.PAUSE_SECONDS },
    private val autoDetect: () -> Boolean = { false },
    /**
     * False for a language with no speech recognition (its speaker types, see [type]). The mic
     * only ever listens for languages it can recognize.
     */
    private val canHear: (String) -> Boolean = { true },
    private val silenceTimeoutSeconds: () -> Int,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::nanoTime,
    private val log: (String) -> Unit = { Log.i("PIPE", it) },
    /** Room echo of the translation can still reach the mic just after playback ends. */
    private val echoGuardMillis: Long = 300,
    private val liveTranslationMillis: Long = 500,
) {
    private val _state = MutableStateFlow(ConversationState())
    val state: StateFlow<ConversationState> = _state

    private var job: Job? = null
    private val requestedSide = MutableStateFlow<Side?>(null)

    /** Typed sentences waiting to be translated, in order. */
    private val typed = Channel<Pair<Side, String>>(Channel.UNLIMITED)

    /**
     * [side] typed [text] (a language without speech recognition, or anyone who prefers to).
     * It is translated and spoken like a heard sentence. During a conversation it waits for
     * a sentence being translated or spoken to finish; otherwise it starts the conversation,
     * so the mic then listens for the answer.
     */
    fun type(side: Side, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        typed.trySend(side to t)
        if (job?.isActive == true) return
        requestedSide.value = null
        _state.update { it.copy(notice = null) }
        job = scope.launch { runConversation(side, audioSource) }
    }

    /** Who the mic should listen to when it is [side]'s turn: them, the other person, or nobody. */
    private fun hearing(side: Side): Side? = when {
        canHear(lang(side)) -> side
        canHear(lang(side.other)) -> side.other
        else -> null
    }

    @Volatile private var muted = false
    /** The running conversation's mic audio, so the speaker's button can mark the end of a sentence. */
    @Volatile private var currentMic: Channel<FloatArray>? = null
    @Volatile private var unmuteAtNanos = 0L

    private val _languages = MutableStateFlow(languages)
    val languages: StateFlow<Map<Side, String>> = _languages

    fun lang(side: Side) = _languages.value.getValue(side)

    /**
     * Changes [side]'s language. A running conversation stops and the history is cleared, since
     * its turns were in the old language. The new models load at the next start, and the old
     * language's are freed then (see [preloadAll]).
     */
    fun setLanguage(side: Side, lang: String) = setLanguages(_languages.value + (side to lang))

    /**
     * Changes both languages at once. A swap (the two people trade languages) keeps the history,
     * each turn moved to the side that now speaks its language; any other change clears it.
     */
    fun setLanguages(pair: Map<Side, String>) {
        val old = _languages.value
        if (pair == old) return
        require(pair.getValue(Side.NEAR) != pair.getValue(Side.FAR)) { "both sides speak ${pair[Side.NEAR]}" }
        stop()
        val swapped = Side.entries.all { pair.getValue(it) == old.getValue(it.other) }
        _languages.value = pair
        _state.update { s ->
            s.copy(turns = if (swapped) s.turns.map { it.copy(side = it.side.other) } else emptyList(), notice = null)
        }
    }

    /**
     * Starts listening to [side], or switches to them if a conversation is running. [audio]
     * replaces the mic for a new conversation (the debug demo feeds recorded speech this way).
     */
    fun tap(side: Side, audio: (() -> Flow<FloatArray>)? = null) {
        if (job?.isActive == true) {
            val now = _state.value
            if (now.phase == Phase.LISTENING && now.listeningTo == side) {
                // The speaker's own button while they talk: translate what they said now, without
                // waiting for a pause. Before they have said anything, it changes nothing.
                if (now.partial.isNotBlank()) currentMic?.trySend(Listener.END_OF_SENTENCE)
                return
            }
            requestedSide.value = side
            return
        }
        requestedSide.value = null
        _state.update { it.copy(notice = null) }
        job = scope.launch { runConversation(side, audio ?: audioSource) }
    }

    val isRunning: Boolean get() = job?.isActive == true

    /** The pair whose models are loaded; they stay loaded after a conversation stops. */
    @Volatile private var loadedFor: Map<Side, String>? = null

    /** True once all models for the current languages have been loaded. */
    val modelsLoaded: Boolean get() = loadedFor == _languages.value

    /** Turns the mic off and stops any speech. The history stays. */
    fun stop() {
        while (typed.tryReceive().isSuccess) Unit // typed but not yet translated: dropped with the rest
        job?.cancel()
    }

    fun clearHistory() = _state.update { it.copy(turns = emptyList()) }

    /** Stops and forgets everything, so the next visit starts with a clear conversation. */
    fun reset() {
        stop()
        _state.update { it.copy(turns = emptyList(), notice = null) }
    }

    private suspend fun runConversation(first: Side, source: () -> Flow<FloatArray>) {
        try {
            _state.update { it.copy(phase = Phase.LOADING, listeningTo = first) }
            preloadAll()
            converse(first, source)
        } catch (e: PackUnavailableException) {
            notice(Notice.PackMissing(e.lang, e.reason == PackUnavailableException.Reason.PACK_OUTDATED))
        } catch (e: MicUnavailableException) {
            notice(Notice.MicProblem(e.message ?: "unknown"))
        } catch (e: SecurityException) {
            notice(Notice.MicProblem("no permission"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            // About 1 GB is needed with every model loaded (measured in M6).
            log("conversation out of memory: $e")
            notice(Notice.LowMemory)
        } catch (e: Exception) {
            log("conversation failed: ${e.stackTraceToString()}")
            notice(Notice.Failed(e.message ?: e.toString()))
        } finally {
            muted = false
            _state.update { it.copy(phase = Phase.OFF, listeningTo = null, partial = "", partialTranslation = "") }
        }
    }

    /** Loading takes seconds the first time (M2-M4 measurements), so do it all before listening. */
    private suspend fun preloadAll() {
        val t = clock()
        val pair = _languages.value
        val near = pair.getValue(Side.NEAR)
        val far = pair.getValue(Side.FAR)
        // Free a previous language first, so two languages' models are never in memory with a third.
        setOf(near, far).let { input.keepOnly(it); translator.keepOnly(it); output.keepOnly(it) }
        val heard = listOf(near, far).filter(canHear)
        for (l in heard) input.preload(l)
        if (autoDetect() && heard.size > 1) input.preloadDetection()
        translator.preload(near, far)
        translator.preload(far, near)
        // Each side's words are spoken in the other side's language, in the speaker's own voice.
        for (s in Side.entries) output.preload(pair.getValue(s.other), gender(s))
        loadedFor = pair
        log("conversation loaded $near+$far in ${(clock() - t) / 1_000_000}ms")
    }

    private sealed interface Outcome {
        /** [side] is whose language the sentence was heard in. */
        data class Said(
            val side: Side,
            val text: String,
            val finishMillis: Long,
            val byButton: Boolean = false,
            val typed: Boolean = false,
        ) : Outcome
        data class Switched(val side: Side) : Outcome
        /** Someone typed a sentence while the mic was listening. */
        data class Typed(val side: Side, val text: String) : Outcome
        data object TimedOut : Outcome
        data object MicEnded : Outcome
        data class Done<T>(val value: T) : Outcome
    }

    private suspend fun converse(first: Side, source: () -> Flow<FloatArray>) = coroutineScope {
        // One mic for the whole conversation. A small buffer, oldest dropped, so a slow moment
        // never builds up a backlog.
        val mic = Channel<FloatArray>(capacity = 50, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        currentMic = mic
        // No mic at all when neither language can be recognized: both people type.
        val anyHeard = Side.entries.any { canHear(lang(it)) }
        val micJob = launch {
            if (!anyHeard) return@launch
            source().collect { chunk ->
                if (!muted && clock() >= unmuteAtNanos) mic.trySend(chunk)
            }
            mic.close()
        }
        var side = first
        var forced = false // a tap mid-conversation: this side's language, without detection
        try {
            while (isActive) {
                // A typed sentence goes first; while it is translated and spoken, others wait.
                typed.tryReceive().getOrNull()?.let { (who, text) ->
                    side = translateAndSpeak(who, Outcome.Said(who, text, 0, byButton = true, typed = true))
                    forced = false
                    continue
                }
                val listenTo = hearing(side)
                if (listenTo == null) {
                    _state.update { it.copy(phase = Phase.LISTENING, listeningTo = null, partial = "", partialTranslation = "") }
                    val (who, text) = typed.receive()
                    side = translateAndSpeak(who, Outcome.Said(who, text, 0, byButton = true, typed = true))
                    continue
                }
                side = listenTo
                // Audio from before this turn (e.g. the end of the last one) is not for this listener.
                while (mic.tryReceive().isSuccess) Unit
                _state.update { it.copy(phase = Phase.LISTENING, listeningTo = side, partial = "", partialTranslation = "") }

                val detect = autoDetect() && !forced
                forced = false
                when (val heard = orSwitch(typedToo = true) { listenTurn(side, mic, detect) }) {
                    is Outcome.Typed -> {
                        side = translateAndSpeak(heard.side, Outcome.Said(heard.side, heard.text, 0, byButton = true, typed = true))
                    }
                    is Outcome.Switched -> {
                        side = heard.side
                        forced = true
                    }
                    Outcome.TimedOut -> { notice(Notice.MicTimedOut(silenceTimeoutSeconds())); break }
                    Outcome.MicEnded -> break
                    is Outcome.Said -> {
                        val next = translateAndSpeak(heard.side, heard)
                        side = next
                    }
                    is Outcome.Done<*> -> error("unexpected")
                }
            }
        } finally {
            currentMic = null
            micJob.cancel()
        }
    }

    /**
     * Listens to [side] until someone finishes a sentence, the mic times out, or the mic ends.
     * With [detect], the sentence may turn out to be the other side's language.
     */
    private suspend fun listenTurn(side: Side, mic: Channel<FloatArray>, detect: Boolean): Outcome = coroutineScope {
        var speaker = side
        var liveJob: Job? = null
        var lastLive = 0L
        var result: Outcome = Outcome.MicEnded
        // Only languages it can recognize; with one of them there is nothing to tell apart.
        val among = listOf(lang(Side.NEAR), lang(Side.FAR)).filter(canHear).takeIf { detect && it.size > 1 }.orEmpty()
        val turn = launch {
            input.listen(lang(side), mic.receiveAsFlow(), silenceTimeoutSeconds(), among).collect { heard ->
                val from = lang(speaker)
                val to = lang(speaker.other)
                when (heard) {
                    is Heard.Partial -> {
                        _state.update {
                            // An empty partial takes back the last one, and its live translation with it.
                            if (heard.text.isEmpty()) it.copy(partial = "", partialTranslation = "") else it.copy(partial = heard.text)
                        }
                        // Live translated caption, at most one at a time, about twice a second.
                        val now = clock()
                        if (heard.text.isNotBlank() && liveJob?.isActive != true &&
                            now - lastLive >= liveTranslationMillis * 1_000_000
                        ) {
                            lastLive = now
                            val text = heard.text
                            liveJob = launch {
                                val t = translator.translate(text, from, to)
                                _state.update { if (it.partial.startsWith(text)) it.copy(partialTranslation = t) else it }
                            }
                        }
                    }
                    is Heard.Final -> {
                        result = Outcome.Said(speaker, heard.text, heard.finishMillis, heard.byButton)
                        liveJob?.cancel()
                        throw StopListening()
                    }
                    is Heard.SilenceTimeout -> result = Outcome.TimedOut
                    is Heard.Language -> {
                        val now = Side.entries.first { lang(it) == heard.lang }
                        if (now != speaker) {
                            log("language ${lang(speaker)}->${heard.lang}: the sentence moves to $now")
                            speaker = now
                            liveJob?.cancel()
                            _state.update { it.copy(listeningTo = now, partial = "", partialTranslation = "") }
                        }
                    }
                }
            }
        }
        // StopListening only cancels [turn] (a CancellationException does not fail the parent).
        turn.join()
        liveJob?.cancel()
        result
    }

    /** Ends a listen flow from inside its collector once a sentence is final. */
    private class StopListening : CancellationException("sentence finished")

    /**
     * Translates what [side] said and speaks it to the other person. Returns who to listen to
     * next: normally the other person, or whoever tapped their side meanwhile.
     */
    private suspend fun translateAndSpeak(side: Side, said: Outcome.Said): Side {
        val from = lang(side)
        val to = lang(side.other)
        val tFinal = clock()
        _state.update { it.copy(phase = Phase.TRANSLATING, partial = said.text) }

        val translated = orSwitch { Outcome.Done(translator.translate(said.text, from, to)) }
        if (translated is Outcome.Switched) {
            keepUntranslated(side, said.text)
            return translated.side
        }
        @Suppress("UNCHECKED_CAST")
        val translation = (translated as Outcome.Done<String>).value
        val tTranslated = clock()
        _state.update {
            it.copy(
                phase = Phase.SPEAKING,
                turns = it.turns + Turn(side, said.text, translation),
                partial = "",
                partialTranslation = "",
            )
        }

        var tFirstAudio = 0L
        muted = true
        val spoken = try {
            orSwitch {
                output.speak(translation, to, gender(side), speed(), onFirstAudio = { tFirstAudio = clock() })
                Outcome.Done(Unit)
            }
        } finally {
            muted = false
            unmuteAtNanos = clock() + echoGuardMillis * 1_000_000
        }

        if (tFirstAudio != 0L) {
            val mt = (tTranslated - tFinal) / 1_000_000
            val tts = (tFirstAudio - tTranslated) / 1_000_000
            // With the button there is no pause to wait for.
            val pauseMs = if (said.byButton) 0 else Math.round(pauseSeconds() * 1000.0)
            // From the end of speech: the VAD's pause, finishing the text, translating, first audio.
            val total = pauseMs + said.finishMillis + mt + tts
            log(
                "turn $from->$to chars=${said.text.length} pause=${pauseMs}ms finish=${said.finishMillis}ms " +
                    "mt=${mt}ms ttsStart=${tts}ms endOfSpeechToAudio=${total}ms audibleAt=${tFirstAudio / 1_000_000}" +
                    (if (said.byButton) " byButton=true" else "") + (if (said.typed) " typed=true" else ""),
            )
        }
        return if (spoken is Outcome.Switched) spoken.side else side.other
    }

    /** A sentence interrupted before translation still goes in the history, untranslated. */
    private fun keepUntranslated(side: Side, text: String) {
        _state.update { it.copy(turns = it.turns + Turn(side, text, ""), partial = "", partialTranslation = "") }
    }

    /**
     * Runs [block] unless someone taps a side first; then cancels it and reports the switch.
     * With [typedToo] (while listening), a typed sentence also cancels it.
     */
    private suspend fun orSwitch(typedToo: Boolean = false, block: suspend () -> Outcome): Outcome = coroutineScope {
        val work = async { block() }
        val tapped = async { requestedSide.filterNotNull().first() }
        select {
            work.onAwait { tapped.cancel(); it }
            tapped.onAwait { side ->
                requestedSide.value = null
                work.cancel()
                log("switch to ${lang(side)} by tap")
                Outcome.Switched(side)
            }
            if (typedToo) {
                typed.onReceive { (side, text) ->
                    work.cancel()
                    tapped.cancel()
                    Outcome.Typed(side, text)
                }
            }
        }
    }

    private fun notice(n: Notice) = _state.update { it.copy(notice = n) }
}
