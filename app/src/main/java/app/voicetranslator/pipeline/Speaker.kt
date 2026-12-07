package app.voicetranslator.pipeline

import android.os.SystemClock
import android.util.Log
import app.voicetranslator.audio.AudioPlayer
import app.voicetranslator.packs.Gender
import app.voicetranslator.packs.InstalledPacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Speaks text in a language with the chosen voice. Keeps one voice per language loaded, because
 * loading a model (1-1.8 s) takes far longer than starting to speak (about 0.2 s), and a
 * conversation switches language every turn. All synthesis runs on one dedicated thread
 * (CLAUDE.md rule 4: no inference on the main thread).
 */
class Speaker(
    private val packsDir: File,
    private val installed: InstalledPacks,
    private val player: AudioPlayer = AudioPlayer(),
    private val createEngine: (VoiceFiles) -> TtsEngine = { SherpaTtsEngine(it) },
) : SpeechOutput {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ttsThread = Dispatchers.IO.limitedParallelism(1)
    private val mutex = Mutex()

    private class Loaded(val key: String, val engine: TtsEngine)

    /** Loaded voices by language. The key changes with the pack version or the chosen voice. */
    private val engines = mutableMapOf<String, Loaded>()

    val isPlaying get() = player.isPlaying

    /**
     * Speaks [text] and returns when playback has finished. Cancelling the calling coroutine stops
     * speech. Throws [PackUnavailableException] if the needed packs are not installed.
     * [onFirstAudio] is called when the first audio goes to the speaker (for timing).
     */
    override suspend fun speak(
        text: String,
        lang: String,
        gender: Gender,
        speed: Float,
        onFirstAudio: () -> Unit,
    ): Unit = mutex.withLock {
        withContext(ttsThread) {
            val t0 = SystemClock.elapsedRealtime()
            val files = VoiceFiles.resolve(packsDir, installed, lang, gender)
            val tts = engineFor(files)
            val tLoaded = SystemClock.elapsedRealtime()

            var tFirstChunk = 0L // the first sentence is synthesized and handed to the player
            var tAudible = 0L // playback reached it: people hear it (set on the main thread)
            var samples = 0L
            player.start(tts.sampleRate, onAudible = {
                tAudible = SystemClock.elapsedRealtime()
                onFirstAudio()
            })
            try {
                val context = currentCoroutineContext()
                tts.synthesize(text, files.speaker, speed) { chunk ->
                    if (tFirstChunk == 0L) tFirstChunk = SystemClock.elapsedRealtime()
                    samples += chunk.size
                    player.write(chunk)
                    context.isActive // false after cancel: tells sherpa-onnx to stop
                }
                ensureActive()
                player.drain()
                val audioMs = samples * 1000 / tts.sampleRate
                Log.i(
                    TAG,
                    "tts lang=$lang voice=${gender.id} chars=${text.length} load=${tLoaded - t0}ms " +
                        "firstChunk=${tFirstChunk - tLoaded}ms audible=${if (tAudible > 0) tAudible - tLoaded else -1}ms " +
                        "audio=${audioMs}ms total=${SystemClock.elapsedRealtime() - t0}ms",
                )
            } finally {
                player.stop()
            }
        }
    }

    /**
     * Synthesizes [text] without playing it and returns the audio and its sample rate. Used by the
     * debug self-test that feeds a synthesized voice to speech recognition.
     */
    suspend fun render(text: String, lang: String, gender: Gender): Pair<FloatArray, Int> = mutex.withLock {
        withContext(ttsThread) {
            val files = VoiceFiles.resolve(packsDir, installed, lang, gender)
            val tts = engineFor(files)
            val chunks = mutableListOf<FloatArray>()
            val t = SystemClock.elapsedRealtime()
            tts.synthesize(text, files.speaker, 1f) { chunks += it; true }
            Log.i(TAG, "tts render lang=$lang chars=${text.length} synth=${SystemClock.elapsedRealtime() - t}ms audio=${chunks.sumOf { it.size } * 1000L / tts.sampleRate}ms")
            val out = FloatArray(chunks.sumOf { it.size })
            var i = 0
            for (c in chunks) { c.copyInto(out, i); i += c.size }
            out to tts.sampleRate
        }
    }

    /** Loads [lang]'s voice now, so the first translation is not delayed by it. */
    override suspend fun preload(lang: String, gender: Gender) = mutex.withLock {
        withContext(ttsThread) { engineFor(VoiceFiles.resolve(packsDir, installed, lang, gender)) }
        Unit
    }

    override suspend fun keepOnly(langs: Set<String>) = mutex.withLock {
        withContext(ttsThread) {
            val gone = engines.keys.filter { it !in langs }
            gone.forEach { engines.remove(it)?.engine?.close() }
            if (gone.isNotEmpty()) Log.i(TAG, "tts freed $gone")
        }
    }

    /** The voice for the language, loading it unless the same model is already loaded. */
    private fun engineFor(files: VoiceFiles): TtsEngine {
        engines[files.lang]?.let { if (it.key == files.key) return it.engine }
        // A different voice for this language (gender changed, or pack updated) replaces the old one.
        engines.remove(files.lang)?.engine?.close()
        val t = SystemClock.elapsedRealtime()
        val engine = createEngine(files)
        engines[files.lang] = Loaded(files.key, engine)
        Log.i(TAG, "tts loaded ${files.key} in ${SystemClock.elapsedRealtime() - t}ms")
        return engine
    }

    private companion object {
        const val TAG = "PIPE"
    }
}
