package app.voicetranslator.pipeline

import app.voicetranslator.packs.HUB_LANGUAGE
import app.voicetranslator.packs.InstalledPacks
import com.k2fsa.sherpa.onnx.SpokenLanguageIdentification
import com.k2fsa.sherpa.onnx.SpokenLanguageIdentificationConfig
import com.k2fsa.sherpa.onnx.SpokenLanguageIdentificationWhisperConfig
import java.io.File

/** Tells which language is spoken in some audio. */
interface LanguageDetector : AutoCloseable {
    /** The most likely language of [samples] (16 kHz) as a code such as "en", "es" or "sv". */
    fun detect(samples: FloatArray): String
}

/**
 * Whisper tiny through sherpa-onnx (M7). It names one of about 100 languages and gives no
 * score. One check takes 0.13-0.48 s on the Xiaomi 11T, longer for more audio (spike in
 * docs/progress.md), so it runs on the listener's own thread, never the main one.
 */
class WhisperLanguageDetector(modelDir: File) : LanguageDetector {
    private val lid = SpokenLanguageIdentification(
        assetManager = null,
        config = SpokenLanguageIdentificationConfig(
            whisper = SpokenLanguageIdentificationWhisperConfig(
                encoder = File(modelDir, ENCODER).path,
                decoder = File(modelDir, DECODER).path,
                tailPaddings = -1,
            ),
            // One thread was 2-3x slower in the spike.
            numThreads = 2,
            debug = false,
            provider = "cpu",
        ),
    )

    override fun detect(samples: FloatArray): String {
        val stream = lid.createStream()
        try {
            stream.acceptWaveform(samples, Listener.SAMPLE_RATE)
            return lid.compute(stream)
        } finally {
            stream.release()
        }
    }

    override fun close() = lid.release()

    companion object {
        const val COMPONENT = "lid"
        private const val ENCODER = "tiny-encoder.int8.onnx"
        private const val DECODER = "tiny-decoder.int8.onnx"

        /**
         * The model folder in the always-installed English pack, or null when it is missing
         * (an English pack from before M7); detection is then simply not available.
         */
        fun modelDir(packsDir: File, installed: InstalledPacks): File? {
            if (installed.read().none { it.lang == HUB_LANGUAGE }) return null
            val dir = File(packsDir, "$HUB_LANGUAGE/$COMPONENT")
            return dir.takeIf { File(it, ENCODER).isFile && File(it, DECODER).isFile }
        }
    }
}

/**
 * Languages the detector tends to name for short speech in one of ours. In the spike, short
 * Spanish was often named Portuguese, Galician, Catalan or Italian, and Swedish never was.
 * Swedish is close to Norwegian (Whisper: "no", "nn") and Danish; not yet measured, but a
 * Norwegian or Dane is better heard as Swedish than dropped.
 */
private val NEIGHBOURS = mapOf(
    "es" to setOf("pt", "gl", "ca", "it"),
    "sv" to setOf("no", "nn", "da"),
)

/** Which of the conversation's [langs] a [detected] language means, or null for neither. */
fun conversationLanguage(detected: String, langs: List<String>): String? =
    langs.firstOrNull { it == detected } ?: langs.firstOrNull { detected in NEIGHBOURS[it].orEmpty() }
