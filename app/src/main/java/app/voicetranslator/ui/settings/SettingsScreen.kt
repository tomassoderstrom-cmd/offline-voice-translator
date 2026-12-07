package app.voicetranslator.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.voicetranslator.BuildConfig

/** Placeholder until M6 adds text size, playback speed and voice choice. */
@Composable
fun SettingsScreen() {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 8.dp))
        Text("Version ${BuildConfig.VERSION_NAME}")
        Text("Everything runs on this phone. Nothing you say leaves it.")
        Text("Free software under the GPL-3.0 license.", style = MaterialTheme.typography.bodySmall)
    }
}
