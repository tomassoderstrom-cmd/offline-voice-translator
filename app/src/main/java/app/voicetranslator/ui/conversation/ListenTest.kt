package app.voicetranslator.ui.conversation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.voicetranslator.BuildConfig
import app.voicetranslator.audio.MicRecorder
import app.voicetranslator.audio.MicUnavailableException
import app.voicetranslator.audio.resampleLinear
import app.voicetranslator.packs.Gender
import app.voicetranslator.pipeline.Heard
import app.voicetranslator.pipeline.Listener
import app.voicetranslator.pipeline.PackUnavailableException
import app.voicetranslator.pipeline.Speaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

private val names = mapOf("en" to "English", "es" to "Español")
private val selfTestSentences = mapOf(
    "en" to "Where is the nearest train station? I would like a ticket to the airport.",
    "es" to "¿Dónde está la estación de tren más cercana? Quiero un billete para el aeropuerto.",
)

/** The M4 test: speak and watch the words appear; a pause commits them. */
@Composable
fun ListenTest(listener: Listener, mic: MicRecorder, speaker: Speaker, micTimeoutSeconds: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var listeningLang by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var finals by remember { mutableStateOf(listOf<String>()) }
    var partial by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingLang by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    /** Stop ends the audio rather than cancelling, so the last sentence is still finished. */
    val stopRequested = remember { MutableStateFlow(false) }

    fun run(lang: String, audio: Flow<FloatArray>, timeoutSeconds: Int) {
        job?.cancel()
        finals = emptyList(); partial = ""; error = null; info = null
        listeningLang = lang
        stopRequested.value = false
        job = scope.launch {
            try {
                listener.listen(lang, audio.takeWhile { !stopRequested.value }, timeoutSeconds).collect { heard ->
                    when (heard) {
                        is Heard.Partial -> partial = heard.text
                        is Heard.Final -> { finals = finals + heard.text; partial = "" }
                        is Heard.SilenceTimeout -> info = "Mic turned off after ${heard.seconds} s of silence."
                        // This tool listens in one chosen language, without detection.
                        is Heard.Language, is Heard.NotUnderstood -> Unit
                    }
                }
            } catch (e: PackUnavailableException) {
                val name = names[e.lang] ?: e.lang
                error = when (e.reason) {
                    PackUnavailableException.Reason.PACK_NOT_INSTALLED -> "Install $name in Languages first."
                    PackUnavailableException.Reason.PACK_OUTDATED -> "Update $name in Languages first."
                }
            } catch (e: MicUnavailableException) {
                error = "Could not use the microphone: ${e.message}."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Could not recognize speech: ${e.message}"
            } finally {
                if (listeningLang == lang) listeningLang = null
            }
        }
    }

    // Recording is only started after the permission check below.
    @SuppressLint("MissingPermission")
    fun startMic(lang: String) = run(lang, mic.frames(), micTimeoutSeconds)

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        val lang = pendingLang
        pendingLang = null
        if (granted && lang != null) startMic(lang)
    }

    fun onMic(lang: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            permissionDenied = false
            startMic(lang)
        } else {
            pendingLang = lang
            askPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    /** Debug only: feeds a synthesized voice instead of the mic, so recognition can be checked without speaking. */
    fun selfTest(lang: String) {
        error = null
        scope.launch {
            val (voice, rate) = try {
                speaker.render(selfTestSentences.getValue(lang), lang, Gender.FEMALE)
            } catch (e: PackUnavailableException) {
                error = "Install ${names[e.lang]} in Languages first."
                return@launch
            }
            val samples = resampleLinear(voice, rate, mic.sampleRate)
            val chunk = mic.sampleRate / 10 // 100 ms, like the mic
            val audio: Flow<FloatArray> = flow {
                var i = 0
                while (i < samples.size) { emit(samples.copyOfRange(i, minOf(i + chunk, samples.size))); i += chunk }
                // 2 s of silence: the pause detector should end the sentence well within it.
                // The `asr final ... audio=` log minus this speech length is how long the pause took.
                repeat(20) { emit(FloatArray(chunk)) }
            }
            Log.i("PIPE", "asr self-test lang=$lang speech=${samples.size * 1000L / mic.sampleRate}ms")
            run(lang, audio, timeoutSeconds = 0)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Try listening", style = MaterialTheme.typography.titleMedium)
        Text("Press a button and speak. Words appear as you talk; a short pause ends the sentence.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (lang in listOf("en", "es")) {
                if (listeningLang == lang) {
                    OutlinedButton(onClick = { stopRequested.value = true }) { Text("Stop") }
                } else {
                    Button(onClick = { onMic(lang) }, enabled = listeningLang == null) {
                        Text(if (lang == "en") "Speak English" else "Hablar español")
                    }
                }
            }
        }
        if (BuildConfig.DEBUG) {
            Row {
                for (lang in listOf("en", "es")) {
                    TextButton(onClick = { selfTest(lang) }, enabled = listeningLang == null) { Text("Self-test ${names[lang]}") }
                }
            }
        }
        if (listeningLang != null) {
            // The mic stays on across sentences, so say so the whole time it is on.
            Text(
                "Mic on. A pause ends a sentence; Stop turns the mic off" +
                    if (micTimeoutSeconds > 0) ", and so do $micTimeoutSeconds s of silence." else ".",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        for (text in finals) Text(text, style = MaterialTheme.typography.bodyLarge)
        if (partial.isNotEmpty()) Text(partial, style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic)
        if (permissionDenied) {
            Text("The app needs the microphone to hear the conversation. Nothing is recorded or sent anywhere.", color = MaterialTheme.colorScheme.error)
            TextButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }) { Text("Open app settings") }
        }
        info?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
