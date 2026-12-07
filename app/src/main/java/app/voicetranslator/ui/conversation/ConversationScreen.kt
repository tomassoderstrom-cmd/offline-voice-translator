package app.voicetranslator.ui.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Placeholder until M5 builds the split-screen conversation. */
@Composable
fun ConversationScreen(onOpenLanguages: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Conversation", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Install English and Spanish to get ready. The conversation screen arrives in a later version.",
            textAlign = TextAlign.Center,
        )
        Button(onClick = onOpenLanguages) { Text("Open Languages") }
    }
}
