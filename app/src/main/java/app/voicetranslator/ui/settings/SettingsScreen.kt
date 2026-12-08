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
import androidx.compose.material3.Switch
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
    val myVoice by settings.myVoice.collectAsStateWithLifecycle()
    val otherVoice by settings.otherVoice.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 8.dp))

        Text("My voice", style = MaterialTheme.typography.titleMedium)
        Text("Speaks your words in the other person's language.", style = MaterialTheme.typography.bodySmall)
        GenderChoice(myVoice, settings::setMyVoice)
        Text("The other person's voice", style = MaterialTheme.typography.titleMedium)
        Text("Speaks their words in your language.", style = MaterialTheme.typography.bodySmall)
        GenderChoice(otherVoice, settings::setOtherVoice)
        Text(
            "Some languages have only one voice, which then speaks for both.",
            style = MaterialTheme.typography.bodySmall,
        )

        val speed by settings.speechSpeed.collectAsStateWithLifecycle()
        VoiceTest(app.speaker, myVoice, speed)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val micTimeout by settings.micTimeoutSeconds.collectAsStateWithLifecycle()
        Text("Turn off the microphone", style = MaterialTheme.typography.titleMedium)
        Text(
            "After this long without anyone speaking. While people keep talking, the mic stays on.",
            style = MaterialTheme.typography.bodySmall,
        )
        Choice(AppSettings.MIC_TIMEOUT_CHOICES, micTimeout, settings::setMicTimeoutSeconds) { seconds ->
            when (seconds) {
                0 -> "Never"
                60 -> "1 min"
                else -> "$seconds s"
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val autoDetect by settings.autoDetect.collectAsStateWithLifecycle()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Detect language automatically", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Hears which language each sentence is in, so anyone can speak next. " +
                        "Off: the phone expects the other person to answer.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = autoDetect, onCheckedChange = settings::setAutoDetect, modifier = Modifier.padding(start = 12.dp))
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val pause by settings.pauseSeconds.collectAsStateWithLifecycle()
        Text("Pause before translating", style = MaterialTheme.typography.titleMedium)
        Text(
            "How long a silence means you have finished. Longer lets you stop to think, " +
                "but the translation comes later.",
            style = MaterialTheme.typography.bodySmall,
        )
        Choice(AppSettings.PAUSE_CHOICES, pause, settings::setPauseSeconds) { "%.1f s".format(it) }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Speaking speed", style = MaterialTheme.typography.titleMedium)
        Text("How fast translations are spoken.", style = MaterialTheme.typography.bodySmall)
        Choice(AppSettings.SPEECH_SPEED_CHOICES, speed, settings::setSpeechSpeed) {
            when {
                it < 1f -> "Slower"
                it > 1f -> "Faster"
                else -> "Normal"
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val textScale by settings.textScale.collectAsStateWithLifecycle()
        Text("Text size", style = MaterialTheme.typography.titleMedium)
        Text("Makes all text in the app larger.", style = MaterialTheme.typography.bodySmall)
        Choice(AppSettings.TEXT_SCALE_CHOICES, textScale, settings::setTextScale) {
            when (it) {
                1f -> "Normal"
                AppSettings.TEXT_SCALE_CHOICES[1] -> "Large"
                else -> "Largest"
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

/** Segmented buttons: a compact one-of-a-few choice on one line. */
@Composable
private fun <T> Choice(choices: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { i, value ->
            SegmentedButton(
                selected = selected == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                icon = {},
            ) { Text(label(value), maxLines = 1) }
        }
    }
}

/** Female or Male, as radio buttons. */
@Composable
private fun GenderChoice(selected: Gender, onSelect: (Gender) -> Unit) {
    // selectableGroup + selectable: the whole row is the tap target, and TalkBack reads it as one radio button.
    Column(Modifier.selectableGroup()) {
        for (option in Gender.entries) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = selected == option, role = Role.RadioButton) { onSelect(option) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected == option, onClick = null)
                Text(if (option == Gender.FEMALE) "Female" else "Male", modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}
