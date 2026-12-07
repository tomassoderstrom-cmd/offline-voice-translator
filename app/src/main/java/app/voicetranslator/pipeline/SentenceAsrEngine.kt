package app.voicetranslator.pipeline

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig

/**
 * Speech recognition that runs once per sentence: NVIDIA Parakeet TDT 0.6B v3 in sherpa-onnx,
 * for languages with no streaming model (Swedish). While the person speaks it only collects the
 * audio, so no words appear (only [HEARING]); [AsrStream.finish], called after the pause,
 * recognizes all of it.
 * Spike on the Xiaomi 11T: 0.4-0.7 s for 2-5 s of speech, 1.1 s for 7.6 s (docs/models.md).
 */
class SentenceAsrEngine(files: AsrFiles, numThreads: Int = 4) : AsrEngine {
    private val recognizer = OfflineRecognizer(
        // null AssetManager: the model is read from a normal file, not from the APK's assets.
        assetManager = null,
        config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(
                    encoder = files.encoder.path,
                    decoder = files.decoder.path,
                    joiner = files.joiner.path,
                ),
                modelType = "nemo_transducer",
                tokens = files.tokens.path,
                // 4 threads: the whole delay is this one run, and nothing else runs meanwhile.
                numThreads = numThreads,
                provider = "cpu",
            ),
            decodingMethod = "greedy_search",
        ),
    )

    override fun newStream(): AsrStream = Stream()

    override fun close() = recognizer.release()

    private inner class Stream : AsrStream {
        private val chunks = ArrayList<FloatArray>()
        private var samples = 0

        override fun accept(samples: FloatArray) {
            chunks += samples
            this.samples += samples.size
        }

        /**
         * No words until the sentence is over, only [HEARING] once there is speech: it shows the
         * speaker they are heard, and brings up their Translate button.
         */
        override fun decode(): String = if (samples > 0) HEARING else ""

        override fun finish(): String {
            if (samples == 0) return ""
            val all = FloatArray(samples)
            var at = 0
            for (c in chunks) { c.copyInto(all, at); at += c.size }
            chunks.clear()
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(all, SAMPLE_RATE)
                recognizer.decode(stream)
                return recognizer.getResult(stream).text.trim()
            } finally {
                stream.release()
            }
        }

        override fun close() = chunks.clear()
    }

    companion object {
        const val SAMPLE_RATE = SherpaAsrEngine.SAMPLE_RATE

        /** The "text so far" while a sentence is being heard. */
        const val HEARING = "…"
    }
}
