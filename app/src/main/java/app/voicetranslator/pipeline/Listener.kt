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
    }

    /** Nobody spoke for the silence timeout, so listening stopped (the flow ends after this). */
    data class SilenceTimeout(val seconds: Int) : Heard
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
    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
    private val clock: () -> Long = System::nanoTime,
    private val log: (String) -> Unit = { Log.i("PIPE", it) },
) : SpeechInput {
    private class Loaded(val key: String, val engine: AsrEngine)

    /** Loaded engines by language. The key includes the pack version, so an updated pack reloads. */
    private val engines = mutableMapOf<String, Loaded>()
    private val mutex = Mutex()

    /**
     * Recognizes [audio] (16 kHz chunks) in [lang]. Emits a [Heard.Partial] whenever the text
     * changes and a [Heard.Final] after each pause. When [audio] ends (mic off), the last
     * utterance is finished too. Only one recognition runs at a time.
     *
     * If nobody speaks for [silenceTimeoutSeconds] (counted from the start or from the last
     * speech), listening stops by itself with [Heard.SilenceTimeout]. 0 means never. Silence
     * is measured in audio time, so it does not depend on how fast the phone decodes.
     */
    override fun listen(lang: String, audio: Flow<FloatArray>, silenceTimeoutSeconds: Int): Flow<Heard> = flow {
        mutex.withLock {
            val engine = engineFor(AsrFiles.resolve(packsDir, installed, lang))
            val pauses = createPauseDetector(SileroPauseDetector.modelFile(packsDir, installed))
            var stream = engine.newStream()
            try {
                var text = ""
                var audioNanos = 0L // audio given to the recognizer in the current utterance
                var decodeNanos = 0L // time spent decoding it

                // Ends the utterance: makes the model emit its last words, and if more audio can
                // follow, starts a new stream for the next utterance.
                suspend fun finishUtterance(reason: String, more: Boolean) {
                    if (audioNanos == 0L) return // the recognizer heard nothing, so there is nothing to finish
                    val t = clock()
                    val final = stream.finish()
                    val finishNanos = clock() - t
                    if (more) {
                        stream.close()
                        stream = engine.newStream()
                    }
                    if (final.isNotEmpty()) {
                        if (final != text) emit(Heard.Partial(final))
                        log(
                            "asr final lang=$lang reason=$reason chars=${final.length} audio=${audioNanos / 1_000_000}ms " +
                                "decode=${(decodeNanos + finishNanos) / 1_000_000}ms finish=${finishNanos / 1_000_000}ms",
                        )
                        emit(Heard.Final(final).also { it.finishMillis = finishNanos / 1_000_000 })
                    }
                    text = ""
                    audioNanos = 0
                    decodeNanos = 0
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
                    val t = clock()
                    val paused = pauses.accept(chunk)
                    val speaking = pauses.hearingSpeech
                    val chunkNanos = chunk.size * 1_000_000_000L / SAMPLE_RATE
                    if (speaking) {
                        while (preRoll.isNotEmpty()) {
                            val earlier = preRoll.removeFirst()
                            stream.accept(earlier)
                            audioNanos += earlier.size * 1_000_000_000L / SAMPLE_RATE
                        }
                        preRollSamples = 0
                        stream.accept(chunk)
                        audioNanos += chunkNanos
                        val now = stream.decode()
                        if (now != text) {
                            text = now
                            emit(Heard.Partial(now))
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

    /** Loads [lang]'s model now, so the first words are not delayed by it. */
    override suspend fun preload(lang: String) = mutex.withLock {
        withContext(dispatcher) { engineFor(AsrFiles.resolve(packsDir, installed, lang)) }
        Unit
    }

    private fun engineFor(files: AsrFiles): AsrEngine {
        engines[files.lang]?.let { if (it.key == files.key) return it.engine }
        engines.remove(files.lang)?.engine?.close()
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
    }
}
