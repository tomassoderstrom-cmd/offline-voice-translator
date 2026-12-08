package app.voicetranslator.pipeline

import android.util.Log
import app.voicetranslator.packs.InstalledPacks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** What the recognizer heard. */
sealed interface Heard {
    /** The utterance so far. Replaces the previous [Partial]; may still change. */
    data class Partial(val text: String) : Heard

    /** The utterance ended (a pause, or the mic was turned off). This text is final. */
    data class Final(val text: String) : Heard {
        /** How long making the text final took after the pause was heard (for timing; not part of equality). */
        var finishMillis: Long = 0

        /** The speaker pressed their button instead of pausing (not part of equality). */
        var byButton: Boolean = false
    }

    /** Nobody spoke for the silence timeout, so listening stopped (the flow ends after this). */
    data class SilenceTimeout(val seconds: Int) : Heard

    /**
     * With language detection: the sentence being heard is in [lang] from now on, so the
     * partials and final that follow are in [lang]. Also sent when a new sentence starts back
     * in the expected language after one in the other.
     */
    data class Language(val lang: String) : Heard
}

/**
 * Turns 16 kHz audio into text, one language at a time. Keeps every speech model it has loaded,
 * so in a conversation both languages are ready. A [PauseDetector] decides when an utterance
 * ends. Everything runs on one dedicated thread (CLAUDE.md rule 4).
 */
class Listener(
    private val packsDir: File,
    private val installed: InstalledPacks,
    private val createEngine: (AsrFiles) -> AsrEngine,
    private val createPauseDetector: (File) -> PauseDetector,
    private val createDetector: (File) -> LanguageDetector = { WhisperLanguageDetector(it) },
    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
    private val clock: () -> Long = System::nanoTime,
    private val log: (String) -> Unit = { Log.i("PIPE", it) },
) : SpeechInput {
    private class Loaded(val key: String, val engine: AsrEngine)

    /** Loaded engines by language. The key includes the pack version, so an updated pack reloads. */
    private val engines = mutableMapOf<String, Loaded>()
    private val mutex = Mutex()

    /** Loaded once, on first use, and kept like the recognizers. */
    private var detector: LanguageDetector? = null

    /**
     * Recognizes [audio] (16 kHz chunks) in [lang]. Emits a [Heard.Partial] whenever the text
     * changes and a [Heard.Final] after each pause. When [audio] ends (mic off), the last
     * utterance is finished too. Only one recognition runs at a time.
     *
     * If nobody speaks for [silenceTimeoutSeconds] (counted from the start or from the last
     * speech), listening stops by itself with [Heard.SilenceTimeout]. 0 means never. Silence
     * is measured in audio time, so it does not depend on how fast the phone decodes.
     *
     * With [detectAmong] (two or more languages, M7), each sentence starts in [lang] but its
     * language is checked as it goes (see [CHECK_EVERY_SAMPLES]). If it is another of
     * [detectAmong], its audio so far goes to that language's recognizer ([Heard.Language]).
     * A sentence the detector names as none of them stays in the language it is in: on real
     * voices Whisper tiny often names a wrong language (Greek, Chinese, Latin; phone test
     * 2026-12-08), so throwing such sentences away lost real speech.
     */
    override fun listen(
        lang: String,
        audio: Flow<FloatArray>,
        silenceTimeoutSeconds: Int,
        detectAmong: List<String>,
    ): Flow<Heard> = flow {
        mutex.withLock {
            val expectedEngine = engineFor(AsrFiles.resolve(packsDir, installed, lang))
            // Both recognizers must be there before the first word, so a switch never waits on a load.
            val others = if (detectAmong.size > 1) detectAmong.filter { it != lang } else emptyList()
            others.forEach { engineFor(AsrFiles.resolve(packsDir, installed, it)) }
            val lid = if (others.isEmpty()) null else detectorOrNull()
            val pauses = createPauseDetector(SileroPauseDetector.modelFile(packsDir, installed))
            var engine = expectedEngine
            var current = lang
            var stream = engine.newStream()
            try {
                var text = ""
                var audioNanos = 0L // audio given to the recognizer in the current utterance
                var decodeNanos = 0L // time spent decoding it

                // The sentence's audio, kept for language checks and for a switch of recognizer.
                val kept = ArrayList<FloatArray>()
                var keptSamples = 0
                var nextCheck = CHECK_EVERY_SAMPLES
                var checkedSamples = 0
                var verdict: String? = lang // the last check's answer: one of detectAmong, or null for neither
                var detected = lang
                var checks = 0
                // Two checks in a row agreed, the last on enough speech: no need to check at the end.
                var settled = false

                fun check() {
                    val all = FloatArray(keptSamples)
                    var at = 0
                    for (c in kept) { c.copyInto(all, at); at += c.size }
                    val t = clock()
                    detected = lid!!.detect(all)
                    val before = verdict
                    verdict = conversationLanguage(detected, detectAmong)
                    checks++
                    settled = checks >= 2 && verdict == before && verdict != null && keptSamples >= SETTLED_SAMPLES
                    checkedSamples = keptSamples
                    log(
                        "lid detected=$detected -> ${verdict ?: "neither"} audio=${keptSamples * 1000L / SAMPLE_RATE}ms " +
                            "took=${(clock() - t) / 1_000_000}ms",
                    )
                }

                // Hands the sentence to [to]'s recognizer, which catches up on the kept audio.
                suspend fun switchTo(to: String) {
                    stream.close()
                    engine = engineFor(AsrFiles.resolve(packsDir, installed, to))
                    current = to
                    stream = engine.newStream()
                    kept.forEach(stream::accept)
                    emit(Heard.Language(to))
                    text = stream.decode()
                    if (text.isNotEmpty()) emit(Heard.Partial(text))
                }

                suspend fun checkAndMaybeSwitch() {
                    check()
                    verdict?.let { if (it != current) switchTo(it) }
                }

                // Gets ready for the next utterance, which starts in the expected language again.
                suspend fun resetUtterance(more: Boolean) {
                    if (more) {
                        stream.close()
                        if (current != lang) {
                            engine = expectedEngine
                            current = lang
                            emit(Heard.Language(lang))
                        }
                        stream = engine.newStream()
                    }
                    text = ""
                    audioNanos = 0
                    decodeNanos = 0
                    kept.clear()
                    keptSamples = 0
                    nextCheck = CHECK_EVERY_SAMPLES
                    checkedSamples = 0
                    verdict = lang
                    detected = lang
                    checks = 0
                    settled = false
                }

                // Ends the utterance: makes the model emit its last words, and if more audio can
                // follow, starts a new stream for the next utterance.
                suspend fun finishUtterance(reason: String, more: Boolean) {
                    if (audioNanos == 0L) return // the recognizer heard nothing, so there is nothing to finish
                    val t = clock()
                    if (lid != null && keptSamples >= CHECK_EVERY_SAMPLES) {
                        // A last check on the whole sentence, unless the language is settled or little
                        // was added since the previous check. It delays the translation by its run time.
                        if (!settled && keptSamples - checkedSamples >= FINAL_CHECK_MIN_NEW_SAMPLES) checkAndMaybeSwitch()
                    }
                    val final = stream.finish()
                    // Includes the last language check, which also delays the translation.
                    val finishNanos = clock() - t
                    if (final.isNotEmpty()) {
                        if (final != text) emit(Heard.Partial(final))
                        val button = reason == "button"
                        log(
                            "asr final lang=$current reason=$reason chars=${final.length} audio=${audioNanos / 1_000_000}ms " +
                                "decode=${(decodeNanos + finishNanos) / 1_000_000}ms finish=${finishNanos / 1_000_000}ms",
                        )
                        emit(Heard.Final(final).also { it.finishMillis = finishNanos / 1_000_000; it.byButton = button })
                    } else if (text.isNotEmpty()) {
                        // Nothing came of it after all: take back the partial on screen.
                        emit(Heard.Partial(""))
                    }
                    resetUtterance(more)
                }

                val timeoutNanos = silenceTimeoutSeconds * 1_000_000_000L
                var silentNanos = 0L // audio since the last speech
                var timedOut = false

                // The recognizer only hears audio the VAD marks as speech. Given silence or room
                // noise, a streaming model tends to invent short words. The VAD notices speech a
                // little after it starts, so the last PRE_ROLL of audio is kept and fed first.
                val preRoll = ArrayDeque<FloatArray>()
                var preRollSamples = 0

                // takeWhile stops the audio (and so the mic) on the chunk after the timeout.
                audio.takeWhile { !timedOut }.collect { chunk ->
                    if (chunk === END_OF_SENTENCE) {
                        // The speaker pressed their button: the sentence is finished now. The VAD still
                        // thinks speech is going on; its pause, when it comes, finds nothing left to finish.
                        finishUtterance("button", more = true)
                        return@collect
                    }
                    val t = clock()
                    val paused = pauses.accept(chunk)
                    val speaking = pauses.hearingSpeech
                    val chunkNanos = chunk.size * 1_000_000_000L / SAMPLE_RATE
                    if (speaking) {
                        while (preRoll.isNotEmpty()) {
                            val earlier = preRoll.removeFirst()
                            stream.accept(earlier)
                            audioNanos += earlier.size * 1_000_000_000L / SAMPLE_RATE
                            if (lid != null) { kept += earlier; keptSamples += earlier.size }
                        }
                        preRollSamples = 0
                        stream.accept(chunk)
                        audioNanos += chunkNanos
                        if (lid != null) { kept += chunk; keptSamples += chunk.size }
                        val now = stream.decode()
                        if (now != text) {
                            text = now
                            emit(Heard.Partial(now))
                        }
                        if (lid != null && keptSamples >= nextCheck) {
                            checkAndMaybeSwitch()
                            nextCheck = keptSamples + CHECK_EVERY_SAMPLES
                        }
                    } else {
                        preRoll.addLast(chunk)
                        preRollSamples += chunk.size
                        while (preRollSamples - preRoll.first().size >= PRE_ROLL_SAMPLES) {
                            preRollSamples -= preRoll.removeFirst().size
                        }
                    }
                    decodeNanos += clock() - t
                    silentNanos = if (speaking) 0 else silentNanos + chunkNanos
                    if (paused) finishUtterance("pause", more = true)
                    if (timeoutNanos > 0 && silentNanos >= timeoutNanos) timedOut = true
                }
                // The mic was turned off: whatever was being said is final now.
                finishUtterance(if (timedOut) "timeout" else "stop", more = false)
                if (timedOut) {
                    log("asr mic off lang=$lang after ${silenceTimeoutSeconds}s of silence")
                    emit(Heard.SilenceTimeout(silenceTimeoutSeconds))
                }
            } finally {
                stream.close()
                pauses.close()
            }
        }
    }.flowOn(dispatcher)

    /** The language detector, loaded on first use; null if the English pack has no model for it. */
    private fun detectorOrNull(): LanguageDetector? {
        detector?.let { return it }
        val dir = WhisperLanguageDetector.modelDir(packsDir, installed)
        if (dir == null) {
            log("lid unavailable: the English pack has no language model; listening without detection")
            return null
        }
        val t = clock()
        return createDetector(dir).also {
            detector = it
            log("lid loaded in ${(clock() - t) / 1_000_000}ms")
        }
    }

    /** Loads the language detector now, so the first check is not delayed by it. */
    override suspend fun preloadDetection() = mutex.withLock {
        withContext(dispatcher) { detectorOrNull() }
        Unit
    }

    override suspend fun keepOnly(langs: Set<String>) = mutex.withLock {
        withContext(dispatcher) {
            val gone = engines.keys.filter { it !in langs }
            gone.forEach(::release)
            if (gone.isNotEmpty()) log("asr freed $gone")
        }
    }

    /** Forgets [lang]'s engine, closing it unless another language still uses it. */
    private fun release(lang: String) {
        val gone = engines.remove(lang) ?: return
        if (engines.values.none { it === gone }) gone.engine.close()
    }

    /** Loads [lang]'s model now, so the first words are not delayed by it. */
    override suspend fun preload(lang: String) = mutex.withLock {
        withContext(dispatcher) { engineFor(AsrFiles.resolve(packsDir, installed, lang)) }
        Unit
    }

    private fun engineFor(files: AsrFiles): AsrEngine {
        engines[files.lang]?.let { if (it.key == files.key) return it.engine }
        release(files.lang)
        // Another language on the same shared model (two Parakeet languages): use its copy, about 1 GB saved.
        engines.values.firstOrNull { it.key == files.key }?.let { same ->
            engines[files.lang] = same
            log("asr shares ${files.key} with ${engines.filterValues { it === same }.keys - files.lang}")
            return same.engine
        }
        val t = clock()
        val engine = createEngine(files)
        engines[files.lang] = Loaded(files.key, engine)
        log("asr loaded ${files.key} in ${(clock() - t) / 1_000_000}ms")
        return engine
    }

    companion object {
        const val SAMPLE_RATE = SherpaAsrEngine.SAMPLE_RATE

        /**
         * Audio kept from before the VAD notices speech: its 0.25 s minimum speech length plus
         * one 100 ms mic chunk plus margin, so the first sound of a word is not cut off.
         */
        const val PRE_ROLL_SAMPLES = SAMPLE_RATE * 6 / 10

        /**
         * Put into the audio by the conversation when the speaker presses their button to have
         * the sentence translated now, without waiting for a pause. Recognized by identity.
         */
        val END_OF_SENTENCE = FloatArray(0)

        /**
         * The language is checked after this much speech and again each time this much more has
         * been heard. Under it, a sentence is too short to judge (spike: 1 s was often wrong).
         */
        const val CHECK_EVERY_SAMPLES = SAMPLE_RATE * 3 / 2

        /**
         * Two agreeing checks, the last on at least this much speech, settle the language (spike:
         * from 3 s on, Spanish and English were never mixed up), so the end check is skipped.
         */
        const val SETTLED_SAMPLES = SAMPLE_RATE * 3

        /** At the end, the whole sentence is checked again if at least this much is new. */
        const val FINAL_CHECK_MIN_NEW_SAMPLES = SAMPLE_RATE / 2
    }
}
