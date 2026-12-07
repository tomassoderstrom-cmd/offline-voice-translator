package app.voicetranslator.ui.conversation

import android.util.Log
import app.voicetranslator.TranslatorApp
import app.voicetranslator.audio.resampleLinear
import app.voicetranslator.pipeline.ConversationState
import app.voicetranslator.pipeline.PackUnavailableException
import app.voicetranslator.pipeline.Phase
import app.voicetranslator.pipeline.Side
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/** The other person's two answers, by language. */
private val answers = mapOf(
    "es" to listOf("Está a dos calles de aquí, a la izquierda.", "Cuesta unos cinco euros."),
    "de" to listOf("Er ist zwei Straßen von hier, auf der linken Seite.", "Sie kostet ungefähr fünf Euro."),
    "fr" to listOf("Elle est à deux rues d'ici, sur la gauche.", "Il coûte environ cinq euros."),
    "sv" to listOf("Den ligger två gator härifrån, till vänster.", "Den kostar ungefär femtio kronor."),
)

/** Languages the demo has answers in. */
val demoLanguages: Set<String> get() = answers.keys

/** A short exchange at a train station: (who speaks, what they say). */
private fun script(far: String): List<Pair<Side, String>> {
    val (first, second) = answers.getValue(far)
    return listOf(
        Side.NEAR to "Where is the nearest train station?",
        Side.FAR to first,
        Side.NEAR to "Thank you. How much is a ticket to the airport?",
        Side.FAR to second,
    )
}

/**
 * Debug only: runs a whole conversation with synthesized speech instead of the mic, in real time,
 * so the `turn ... endOfSpeechToAudio=` log lines can be collected without two people talking.
 * Each sentence waits until the pipeline listens to its speaker, as a person would. Returns an
 * error message, or null.
 */
suspend fun runDemoConversation(app: TranslatorApp): String? {
    val pipeline = app.conversation
    val rate = app.mic.sampleRate
    val gender = app.settings.voiceGender.value
    val script = script(pipeline.lang(Side.FAR))
    val voices = try {
        script.map { (side, text) ->
            val (samples, voiceRate) = app.speaker.render(text, pipeline.lang(side), gender)
            side to resampleLinear(samples, voiceRate, rate)
        }
    } catch (e: PackUnavailableException) {
        return "Install ${e.lang} in Languages first."
    }
    val chunk = rate / 10 // 100 ms, like the mic

    fun listeningTo(side: Side): (ConversationState) -> Boolean =
        { it.phase == Phase.LISTENING && it.listeningTo == side }

    val audio: Flow<FloatArray> = flow {
        for ((side, samples) in voices) {
            pipeline.state.first(listeningTo(side))
            delay(500) // a person needs a moment too, and the echo guard must be over
            Log.i("PIPE", "demo says ${pipeline.lang(side)} speech=${samples.size * 1000L / rate}ms")
            var i = 0
            while (i < samples.size) {
                emit(samples.copyOfRange(i, minOf(i + chunk, samples.size)))
                delay(100)
                i += chunk
            }
            // The real end of speech, to check the turn log's estimate against (same clock as audibleAt).
            Log.i("PIPE", "demo speech ended at=${System.nanoTime() / 1_000_000}")
            // Silence, as long as the pipeline still listens to this person (it notices the pause).
            while (listeningTo(side)(pipeline.state.value)) {
                emit(FloatArray(chunk))
                delay(100)
            }
        }
        // Let the last translation play before the audio (and so the conversation) ends.
        pipeline.state.first { it.phase == Phase.LISTENING || it.phase == Phase.OFF }
    }
    pipeline.tap(script.first().first, audio = { audio })
    return null
}
