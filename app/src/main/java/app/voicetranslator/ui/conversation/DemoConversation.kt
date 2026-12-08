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

/** A short exchange at a train station, in each language: question, answer, question, answer. */
private val lines = mapOf(
    "en" to listOf(
        "Where is the nearest train station?", "It is two streets from here, on the left.",
        "Thank you. How much is a ticket to the airport?", "It costs about five euros.",
    ),
    "es" to listOf(
        "¿Dónde está la estación de tren más cercana?", "Está a dos calles de aquí, a la izquierda.",
        "Gracias. ¿Cuánto cuesta un billete al aeropuerto?", "Cuesta unos cinco euros.",
    ),
    "de" to listOf(
        "Wo ist der nächste Bahnhof?", "Er ist zwei Straßen von hier, auf der linken Seite.",
        "Danke. Wie viel kostet eine Fahrkarte zum Flughafen?", "Sie kostet ungefähr fünf Euro.",
    ),
    "fr" to listOf(
        "Où est la gare la plus proche ?", "Elle est à deux rues d'ici, sur la gauche.",
        "Merci. Combien coûte un billet pour l'aéroport ?", "Il coûte environ cinq euros.",
    ),
    "sv" to listOf(
        "Var ligger närmaste tågstation?", "Den ligger två gator härifrån, till vänster.",
        "Tack. Vad kostar en biljett till flygplatsen?", "Den kostar ungefär femtio kronor.",
    ),
)

/** Languages the demo has sentences in; it runs when both sides speak one of them. */
val demoLanguages: Set<String> get() = lines.keys

/** The owner asks in [near], the other person answers in [far]: (who speaks, what they say). */
private fun script(near: String, far: String): List<Pair<Side, String>> =
    (0 until 4).map { i -> if (i % 2 == 0) Side.NEAR to lines.getValue(near)[i] else Side.FAR to lines.getValue(far)[i] }

/**
 * Debug only: runs a whole conversation with synthesized speech instead of the mic, in real time,
 * so the `turn ... endOfSpeechToAudio=` log lines can be collected without two people talking.
 * Each sentence waits until the pipeline listens to its speaker, as a person would. Returns an
 * error message, or null.
 */
suspend fun runDemoConversation(app: TranslatorApp): String? {
    val pipeline = app.conversation
    val rate = app.mic.sampleRate
    val script = script(pipeline.lang(Side.NEAR), pipeline.lang(Side.FAR))
    val voices = try {
        script.map { (side, text) ->
            val (samples, voiceRate) = app.speaker.render(text, pipeline.lang(side), if (side == Side.NEAR) app.settings.myVoice.value else app.settings.otherVoice.value)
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
