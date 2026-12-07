package app.voicetranslator.ui.conversation

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import app.voicetranslator.pipeline.PackUnavailableException
import app.voicetranslator.pipeline.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val languageNames = mapOf("en" to "English", "es" to "Español")

/** The M3 test: type a sentence, translate it either way, and see how long it took. */
@Composable
fun TranslateTest(translator: Translator) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("Where is the nearest train station?") }
    var result by remember { mutableStateOf<String?>(null) }
    var timing by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun translate(from: String, to: String) {
        job?.cancel()
        error = null
        job = scope.launch {
            val t = SystemClock.elapsedRealtime()
            try {
                result = translator.translate(text, from, to)
                // Includes loading the model the first time each direction is used.
                timing = "${languageNames[from]} → ${languageNames[to]} in ${SystemClock.elapsedRealtime() - t} ms"
            } catch (e: PackUnavailableException) {
                val name = languageNames[e.lang] ?: e.lang
                error = when (e.reason) {
                    PackUnavailableException.Reason.PACK_NOT_INSTALLED -> "Install $name in Languages first."
                    PackUnavailableException.Reason.PACK_OUTDATED -> "Update $name in Languages first."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Could not translate: ${e.message}"
            } finally {
                job = null
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Try translation", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val ready = job == null && text.isNotBlank()
            Button(onClick = { translate("en", "es") }, enabled = ready) { Text("English → Español") }
            Button(onClick = { translate("es", "en") }, enabled = ready) { Text("Español → English") }
        }
        if (job != null) CircularProgressIndicator()
        result?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        timing?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
