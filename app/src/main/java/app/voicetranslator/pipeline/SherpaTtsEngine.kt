package app.voicetranslator.pipeline

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig

/** Piper (VITS) voice running in sherpa-onnx, loaded from files in an installed pack. */
class SherpaTtsEngine(files: VoiceFiles, numThreads: Int = 2) : TtsEngine {
    private val tts = OfflineTts(
        // null AssetManager: the model is read from a normal file, not from the APK's assets.
        assetManager = null,
        config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = files.model.path,
                    tokens = files.tokens.path,
                    dataDir = files.espeakData.path,
                ),
                numThreads = numThreads,
                provider = "cpu",
            ),
            // Synthesize one sentence at a time, so the first sentence can play sooner.
            maxNumSentences = 1,
        ),
    )

    override val sampleRate: Int = tts.sampleRate()

    override fun synthesize(text: String, speaker: Int, speed: Float, onAudio: (FloatArray) -> Boolean) {
        tts.generateWithCallback(text, speaker, speed, AudioCallback(onAudio))
    }

    override fun close() = tts.release()

    /**
     * sherpa-onnx's native code looks up the callback method by its exact signature,
     * `invoke(float[]) -> Integer`. A plain Kotlin lambda only has the generic
     * `invoke(Object)`, so the lookup fails and the app aborts. This named class has the
     * exact method. The Int result tells sherpa-onnx to continue (1) or stop (0).
     */
    private class AudioCallback(private val onAudio: (FloatArray) -> Boolean) : (FloatArray) -> Int {
        override fun invoke(samples: FloatArray): Int = if (onAudio(samples)) 1 else 0
    }
}
