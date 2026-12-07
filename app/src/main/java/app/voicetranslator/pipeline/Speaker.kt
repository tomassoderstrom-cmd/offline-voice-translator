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
 * Speaks text in a language with the chosen voice. Keeps the last voice loaded, because loading
 * a model takes far longer than speaking a short sentence. All synthesis runs on one dedicated
 * thread (CLAUDE.md rule 4: no inference on the main thread).
 */
class Speaker(
    private val packsDir: File,
    private val installed: InstalledPacks,
    private val player: AudioPlayer = AudioPlayer(),
    private val createEngine: (VoiceFiles) -> TtsEngine = { SherpaTtsEngine(it) },
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ttsThread = Dispatchers.IO.limitedParallelism(1)
    private val mutex = Mutex()
    private var engine: TtsEngine? = null
    private var engineKey: String? = null

    val isPlaying get() = player.isPlaying

    /**
     * Speaks [text] and returns when playback has finished. Cancelling the calling coroutine stops
     * speech. Throws [PackUnavailableException] if the needed packs are not installed.
     */
    suspend fun speak(text: String, lang: String, gender: Gender, speed: Float = 1f) = mutex.withLock {
        withContext(ttsThread) {
            val t0 = SystemClock.elapsedRealtime()
            val files = VoiceFiles.resolve(packsDir, installed, lang, gender)
            val tts = engineFor(files)
            val tLoaded = SystemClock.elapsedRealtime()

            var tFirstAudio = 0L
            var samples = 0L
            player.start(tts.sampleRate)
            try {
                val context = currentCoroutineContext()
                tts.synthesize(text, files.speaker, speed) { chunk ->
                    if (tFirstAudio == 0L) tFirstAudio = SystemClock.elapsedRealtime()
                    samples += chunk.size
                    player.write(chunk)
                    context.isActive // false after cancel: tells sherpa-onnx to stop
                }
                ensureActive()
                val tSynthDone = SystemClock.elapsedRealtime()
                player.drain()
                val audioMs = samples * 1000 / tts.sampleRate
                Log.i(
                    TAG,
                    "tts lang=$lang voice=${gender.id} chars=${text.length} load=${tLoaded - t0}ms " +
                        "firstAudio=${tFirstAudio - tLoaded}ms synth=${tSynthDone - tLoaded}ms audio=${audioMs}ms " +
                        "total=${SystemClock.elapsedRealtime() - t0}ms",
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
            tts.synthesize(text, files.speaker, 1f) { chunks += it; true }
            val out = FloatArray(chunks.sumOf { it.size })
            var i = 0
            for (c in chunks) { c.copyInto(out, i); i += c.size }
            out to tts.sampleRate
        }
    }

    /** Loads the voice, unless the same model is already loaded. */
    private fun engineFor(files: VoiceFiles): TtsEngine {
        engine?.let { if (engineKey == files.key) return it }
        engine?.close()
        engine = null
        val t = SystemClock.elapsedRealtime()
        return createEngine(files).also {
            engine = it
            engineKey = files.key
            Log.i(TAG, "tts loaded ${files.key} in ${SystemClock.elapsedRealtime() - t}ms")
        }
    }

    private companion object {
        const val TAG = "PIPE"
    }
}
