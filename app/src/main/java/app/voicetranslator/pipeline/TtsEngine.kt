package app.voicetranslator.pipeline

/** Turns text into audio. An interface so the pipeline can be tested with a fake. */
interface TtsEngine : AutoCloseable {
    val sampleRate: Int

    /**
     * Synthesizes [text] with voice [speaker], handing mono float samples to [onAudio] as each
     * piece (about a sentence) is ready, so playback can start before the whole text is done.
     * Return false from [onAudio] to stop early. Blocking: call off the main thread.
     */
    fun synthesize(text: String, speaker: Int, speed: Float, onAudio: (FloatArray) -> Boolean)
}
