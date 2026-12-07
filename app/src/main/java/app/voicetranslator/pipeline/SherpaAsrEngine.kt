package app.voicetranslator.pipeline

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/** Streaming Zipformer (Kroko) speech recognition in sherpa-onnx. */
class SherpaAsrEngine(files: AsrFiles, numThreads: Int = 2) : AsrEngine {
    private val recognizer = OnlineRecognizer(
        // null AssetManager: the model is read from a normal file, not from the APK's assets.
        assetManager = null,
        config = OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = files.encoder.path,
                    decoder = files.decoder.path,
                    joiner = files.joiner.path,
                ),
                tokens = files.tokens.path,
                numThreads = numThreads,
                provider = "cpu",
            ),
            // Pauses are detected by Silero VAD instead (see PauseDetector for why).
            enableEndpoint = false,
            decodingMethod = "greedy_search",
        ),
    )

    override fun newStream(): AsrStream = Stream(recognizer, recognizer.createStream())

    override fun close() = recognizer.release()

    private class Stream(private val recognizer: OnlineRecognizer, private val stream: OnlineStream) : AsrStream {
        override fun accept(samples: FloatArray) = stream.acceptWaveform(samples, SAMPLE_RATE)

        override fun decode(): String {
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            return recognizer.getResult(stream).text.trim()
        }

        override fun finish(): String {
            // The model emits a word about 1.3 s after hearing it. Feeding 1.5 s of silence at once
            // (it is decoded in a fraction of that time) makes it emit the last words now.
            stream.acceptWaveform(FloatArray(SAMPLE_RATE * 3 / 2), SAMPLE_RATE)
            stream.inputFinished()
            return decode()
        }

        override fun close() = stream.release()
    }

    companion object {
        /** The Kroko models were trained on 16 kHz audio; all audio in the app is recorded at this rate. */
        const val SAMPLE_RATE = 16_000
    }
}
