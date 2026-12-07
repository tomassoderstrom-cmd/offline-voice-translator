package app.voicetranslator.pipeline

import app.voicetranslator.packs.Gender
import kotlinx.coroutines.flow.Flow

/*
 * The three stages as ConversationPipeline sees them. Listener, Translator and Speaker implement
 * them; the pipeline's unit tests use fakes instead (CLAUDE.md: each engine behind an interface).
 */

/** Speech to text. */
interface SpeechInput {
    /** See [Listener.listen]. */
    fun listen(
        lang: String,
        audio: Flow<FloatArray>,
        silenceTimeoutSeconds: Int = 0,
        detectAmong: List<String> = emptyList(),
    ): Flow<Heard>

    suspend fun preload(lang: String)

    /** Loads what automatic language detection needs, if it is installed. */
    suspend fun preloadDetection() {}

    /** Frees the models of every language not in [langs], e.g. after the other person's language changed. */
    suspend fun keepOnly(langs: Set<String>) {}
}

/** Text to text. */
interface TextTranslator {
    suspend fun translate(text: String, from: String, to: String): String

    suspend fun preload(from: String, to: String)

    /** Frees the models of every language not in [langs], e.g. after the other person's language changed. */
    suspend fun keepOnly(langs: Set<String>) {}
}

/** Text to speech, played on the phone's speaker. */
interface SpeechOutput {
    /** Returns when playback has finished. Cancelling stops it. */
    suspend fun speak(text: String, lang: String, gender: Gender, speed: Float = 1f, onFirstAudio: () -> Unit = {})

    suspend fun preload(lang: String, gender: Gender)

    /** Frees the models of every language not in [langs], e.g. after the other person's language changed. */
    suspend fun keepOnly(langs: Set<String>) {}
}
