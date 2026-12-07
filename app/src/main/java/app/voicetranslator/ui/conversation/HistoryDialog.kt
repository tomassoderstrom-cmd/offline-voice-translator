package app.voicetranslator.ui.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.voicetranslator.pipeline.ConversationState
import app.voicetranslator.pipeline.Side

/**
 * The whole conversation, right way up for the phone's owner: each turn with what was said and
 * its translation, both labelled with their language. Newest at the bottom, shown first.
 */
@Composable
fun HistoryDialog(state: ConversationState, langOf: (Side) -> String, onClear: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Row {
                    Text("Conversation", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).padding(top = 8.dp))
                    if (state.turns.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear") }
                    TextButton(onClick = onClose) { Text("Close") }
                }
                if (state.turns.isEmpty()) {
                    Text("Nothing yet.", modifier = Modifier.padding(top = 16.dp))
                } else {
                    // reverseLayout opens at the newest turn; asReversed keeps reading order top to bottom.
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        reverseLayout = true,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(state.turns.asReversed()) { _, turn ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Labelled(langOf(turn.side), turn.original, MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.padding(top = 6.dp))
                                    Labelled(
                                        langOf(turn.side.other),
                                        turn.translation.ifEmpty { "(not translated)" },
                                        MaterialTheme.typography.bodyLarge,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Labelled(lang: String, text: String, style: androidx.compose.ui.text.TextStyle) {
    Text(
        if (lang == "en") "English" else if (lang == "es") "Español" else lang,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    Text(text, style = style)
}
