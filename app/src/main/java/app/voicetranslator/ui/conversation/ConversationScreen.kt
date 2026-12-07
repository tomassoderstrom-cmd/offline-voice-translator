package app.voicetranslator.ui.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voicetranslator.TranslatorApp

/** Placeholder until M5 builds the split-screen conversation; holds the M3 translation test for now. */
@Composable
fun ConversationScreen(onOpenLanguages: () -> Unit) {
    val app = LocalContext.current.applicationContext as TranslatorApp
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Conversation", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 8.dp))
        Text("The full conversation arrives in a later version. Until then you can try its parts here.")
        OutlinedButton(onClick = onOpenLanguages) { Text("Open Languages") }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        val micTimeout by app.settings.micTimeoutSeconds.collectAsStateWithLifecycle()
        ListenTest(app.listener, app.mic, app.speaker, micTimeout)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        TranslateTest(app.translator)
    }
}
