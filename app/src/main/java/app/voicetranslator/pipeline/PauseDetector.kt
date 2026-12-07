package app.voicetranslator.pipeline

import app.voicetranslator.packs.HUB_LANGUAGE
import app.voicetranslator.packs.InstalledPacks
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File

/**
 * Decides when someone has stopped talking. The speech model cannot do this well itself: it
 * emits words about 1.3 s late, and its own pause rule counts from the last word it emitted,
 * so a sentence ended 1.1-2.6 s after the speaker stopped (measured in M4, docs/progress.md).
 */
interface PauseDetector : AutoCloseable {
    /** Feeds 16 kHz audio. True if speech was followed by a long enough pause in this chunk. */
    fun accept(samples: FloatArray): Boolean

    /** True while the last audio fed in sounds like speech. */
    val hearingSpeech: Boolean
}

/** Silero VAD, a small neural network that tells speech from noise and silence. */
class SileroPauseDetector(model: File, pauseSeconds: Float = PAUSE_SECONDS) : PauseDetector {
    private val vad = Vad(
        assetManager = null,
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = model.path,
                threshold = 0.5f,
                minSilenceDuration = pauseSeconds,
                minSpeechDuration = 0.25f,
                windowSize = 512,
                // Ends very long monologues, so the listener sees a translation now and then.
                maxSpeechDuration = 20f,
            ),
            sampleRate = 16_000,
            numThreads = 1,
            provider = "cpu",
        ),
    )

    override fun accept(samples: FloatArray): Boolean {
        vad.acceptWaveform(samples)
        // A finished speech segment means a pause has followed it.
        var ended = false
        while (!vad.empty()) { vad.pop(); ended = true }
        return ended
    }

    override val hearingSpeech: Boolean get() = vad.isSpeechDetected()

    override fun close() = vad.release()

    companion object {
        /**
         * How long a silence ends a sentence. Every 0.1 s here adds to the wait before the
         * translation is spoken (M5 target 1.5 s). Raise it if people get cut off mid-sentence.
         */
        const val PAUSE_SECONDS = 0.5f

        const val COMPONENT = "vad"

        /** The VAD model lives in the English pack, which is always installed. */
        fun modelFile(packsDir: File, installed: InstalledPacks): File {
            if (installed.read().none { it.lang == HUB_LANGUAGE }) {
                throw PackUnavailableException(PackUnavailableException.Reason.PACK_NOT_INSTALLED, HUB_LANGUAGE)
            }
            val file = File(packsDir, "$HUB_LANGUAGE/$COMPONENT/silero_vad.onnx")
            if (!file.isFile) throw PackUnavailableException(PackUnavailableException.Reason.PACK_OUTDATED, HUB_LANGUAGE)
            return file
        }
    }
}
