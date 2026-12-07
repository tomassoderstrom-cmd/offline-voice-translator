package app.voicetranslator.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voicetranslator.BuildConfig
import app.voicetranslator.TranslatorApp
import app.voicetranslator.packs.Gender
import app.voicetranslator.settings.AppSettings
import app.voicetranslator.ui.conversation.ListenTest
import app.voicetranslator.ui.conversation.TranslateTest

/** Voice choice now; text size and playback speed come in M6. */
@Composable
fun SettingsScreen() {
    val app = LocalContext.current.applicationContext as TranslatorApp
    val settings = app.settings
    val gender by settings.voiceGender.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 8.dp))

        Text("Voice", style = MaterialTheme.typography.titleMedium)
        Text("Used for spoken translations in every language.", style = MaterialTheme.typography.bodySmall)
        // selectableGroup + selectable: the whole row is the tap target, and TalkBack reads it as one radio button.
        Column(Modifier.selectableGroup()) {
            for (option in Gender.entries) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = gender == option, role = Role.RadioButton) { settings.setVoiceGender(option) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = gender == option, onClick = null)
                    Text(if (option == Gender.FEMALE) "Female" else "Male", modifier = Modifier.padding(start = 12.dp))
                }
            }
        }

        VoiceTest(app.speaker, gender)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val micTimeout by settings.micTimeoutSeconds.collectAsStateWithLifecycle()
        Text("Turn off the microphone", style = MaterialTheme.typography.titleMedium)
        Text(
            "After this long without anyone speaking. While people keep talking, the mic stays on.",
            style = MaterialTheme.typography.bodySmall,
        )
        // Segmented buttons: a compact one-of-five choice that fits on one line.
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val choices = AppSettings.MIC_TIMEOUT_CHOICES
            choices.forEachIndexed { i, seconds ->
                SegmentedButton(
                    selected = micTimeout == seconds,
                    onClick = { settings.setMicTimeoutSeconds(seconds) },
                    shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                    icon = {},
                ) {
                    Text(
                        when (seconds) {
                            0 -> "Never"
                            60 -> "1 min"
                            else -> "$seconds s"
                        },
                        maxLines = 1,
                    )
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Test tools", style = MaterialTheme.typography.titleMedium)
        Text("Try each part of the conversation on its own.", style = MaterialTheme.typography.bodySmall)
        ListenTest(app.listener, app.mic, app.speaker, micTimeout)
        TranslateTest(app.translator)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Version ${BuildConfig.VERSION_NAME}")
        Text("Everything runs on this phone. Nothing you say leaves it.")
        Text("Free software under the GPL-3.0 license.", style = MaterialTheme.typography.bodySmall)
    }
}
