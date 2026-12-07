package app.voicetranslator.pipeline

/** A loaded speech recognition model for one language. */
interface AsrEngine : AutoCloseable {
    /** Starts recognizing a new utterance. */
    fun newStream(): AsrStream
}

/** One utterance being recognized. Takes 16 kHz audio. Calls block and must run off the main thread. */
interface AsrStream : AutoCloseable {
    /** Adds 16 kHz mono audio. */
    fun accept(samples: FloatArray)

    /** Runs the model on the audio added so far and returns the text of the utterance so far. */
    fun decode(): String

    /** The utterance is over: decodes what is left and returns the final text. No more audio after this. */
    fun finish(): String
}
