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
        // The callback's Int result tells sherpa-onnx whether to continue (1) or stop (0).
        tts.generateWithCallback(text, speaker, speed) { samples -> if (onAudio(samples)) 1 else 0 }
    }

    override fun close() = tts.release()
}
