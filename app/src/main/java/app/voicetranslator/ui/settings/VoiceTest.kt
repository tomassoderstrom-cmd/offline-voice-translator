package app.voicetranslator.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.voicetranslator.packs.Gender
import app.voicetranslator.pipeline.Speaker
import app.voicetranslator.pipeline.PackUnavailableException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class Sample(val lang: String, val button: String, val text: String)

private val samples = listOf(
    Sample("en", "Speak English", "Hello! This is how I will sound when I translate for you."),
    Sample("es", "Hablar español", "¡Hola! Así sonaré cuando traduzca para ti."),
    Sample("sv", "Tala svenska", "Hej! Så här kommer jag att låta när jag översätter åt dig."),
)

/** Lets the user hear the chosen voice in each installed language (the M2 test screen). */
@Composable
fun VoiceTest(speaker: Speaker, gender: Gender, speed: Float) {
    val scope = rememberCoroutineScope()
    var texts by remember { mutableStateOf(samples.associate { it.lang to it.text }) }
    var job by remember { mutableStateOf<Job?>(null) }
    var speakingLang by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun speak(sample: Sample) {
        job?.cancel()
        message = null
        speakingLang = sample.lang
        job = scope.launch {
            try {
                speaker.speak(texts.getValue(sample.lang), sample.lang, gender, speed)
            } catch (e: PackUnavailableException) {
                message = when (e.reason) {
                    PackUnavailableException.Reason.PACK_NOT_INSTALLED ->
                        "Install ${if (e.lang == "en") "English" else "Español"} in Languages first."
                    PackUnavailableException.Reason.PACK_OUTDATED ->
                        "Update ${if (e.lang == "en") "English" else "Español"} in Languages first."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Could not play the voice: ${e.message}"
            } finally {
                if (speakingLang == sample.lang) speakingLang = null
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Try the voice", style = MaterialTheme.typography.titleMedium)
        for (sample in samples) {
            OutlinedTextField(
                value = texts.getValue(sample.lang),
                onValueChange = { texts = texts + (sample.lang to it) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (speakingLang == sample.lang) {
                    OutlinedButton(onClick = { job?.cancel() }) { Text("Stop") }
                } else {
                    Button(onClick = { speak(sample) }, enabled = texts.getValue(sample.lang).isNotBlank()) {
                        Text(sample.button)
                    }
                }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
