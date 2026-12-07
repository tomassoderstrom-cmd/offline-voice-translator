package app.voicetranslator.ui.conversation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voicetranslator.BuildConfig
import app.voicetranslator.TranslatorApp
import app.voicetranslator.pipeline.ConversationState
import app.voicetranslator.pipeline.Notice
import app.voicetranslator.pipeline.Phase
import app.voicetranslator.pipeline.Side
import kotlinx.coroutines.launch

/** What each half says, in that person's own language. */
private class SideText(
    val name: String,
    val speak: String,
    val listening: String,
    val othersTurn: String,
    val translating: String,
    val speaking: String,
    val loading: String,
    val idle: String,
)

private val sideTexts = mapOf(
    "en" to SideText(
        name = "English", speak = "Speak", listening = "Listening… speak English",
        othersTurn = "The other person is speaking", translating = "Translating…", speaking = "Playing the translation",
        loading = "Getting ready…", idle = "Tap Speak to start",
    ),
    "es" to SideText(
        name = "Español", speak = "Hablar", listening = "Escuchando… habla en español",
        othersTurn = "La otra persona está hablando", translating = "Traduciendo…", speaking = "Reproduciendo la traducción",
        loading = "Preparando…", idle = "Toca Hablar para empezar",
    ),
)

/**
 * The conversation (PLAN.md decision 2): the screen is split in two. The bottom half is for the
 * person holding the phone, the top half is turned upside down for the person across the table.
 * Each half shows the conversation in its person's language and has their own Speak button.
 */
@Composable
fun ConversationScreen(onOpenLanguages: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as TranslatorApp
    val pipeline = app.conversation
    val state by pipeline.state.collectAsStateWithLifecycle()
    val running = state.phase != Phase.OFF
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingSide by remember { mutableStateOf<Side?>(null) }

    // The mic must not stay on in the background, and the screen should not sleep mid-conversation.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { pipeline.stop() }
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        val side = pendingSide
        pendingSide = null
        if (granted && side != null) pipeline.tap(side)
    }

    fun onSpeak(side: Side) {
        if (pipeline.isRunning) {
            pipeline.tap(side)
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            permissionDenied = false
            pipeline.tap(side)
        } else {
            pendingSide = side
            askPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // rotate(180f) turns drawing and touch together, so the top half works upside down.
        SideHalf(Side.FAR, pipeline.lang(Side.FAR), state, onSpeak = { onSpeak(Side.FAR) }, Modifier.weight(1f).rotate(180f))
        MiddleBar(
            state = state,
            permissionDenied = permissionDenied,
            onStop = pipeline::stop,
            onClear = pipeline::clearHistory,
            onOpenLanguages = onOpenLanguages,
            onOpenAppSettings = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            },
        )
        SideHalf(Side.NEAR, pipeline.lang(Side.NEAR), state, onSpeak = { onSpeak(Side.NEAR) }, Modifier.weight(1f))
    }
}

/** One person's half: the conversation in their language, newest at the bottom, and their Speak button. */
@Composable
private fun SideHalf(side: Side, lang: String, state: ConversationState, onSpeak: () -> Unit, modifier: Modifier) {
    val text = sideTexts[lang] ?: sideTexts.getValue("en")
    val mine = state.listeningTo == side
    val status = when (state.phase) {
        Phase.OFF -> text.idle
        Phase.LOADING -> text.loading
        Phase.LISTENING -> if (mine) text.listening else text.othersTurn
        Phase.TRANSLATING -> text.translating
        Phase.SPEAKING -> text.speaking
    }
    val background = if (mine && state.phase == Phase.LISTENING) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surface

    // Lines as this person sees them: their own words small, the other person's words translated and large.
    val lines = buildList {
        for (turn in state.turns) {
            if (turn.side == side) add(Line(turn.original, own = true, live = false))
            else add(Line(turn.translation.ifEmpty { "…" }, own = false, live = false))
        }
        if (state.phase == Phase.LISTENING || state.phase == Phase.TRANSLATING) {
            if (mine && state.partial.isNotEmpty()) add(Line(state.partial, own = true, live = true))
            if (!mine && state.partialTranslation.isNotEmpty()) add(Line(state.partialTranslation, own = false, live = true))
        }
    }

    Column(modifier.fillMaxWidth().background(background).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        // reverseLayout keeps the newest line in view without scrolling code.
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true) {
            items(lines.asReversed()) { line -> LineText(line) }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val listening = mine && state.phase == Phase.LISTENING
            Button(
                onClick = onSpeak,
                shape = CircleShape,
                modifier = Modifier.size(96.dp),
                contentPadding = PaddingValues(4.dp),
                colors = if (listening) ButtonDefaults.buttonColors()
                else ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) { Text(if (listening) "●" else text.speak, maxLines = 1) }
        }
    }
}

private data class Line(val text: String, val own: Boolean, val live: Boolean)

@Composable
private fun LineText(line: Line) {
    Text(
        line.text,
        style = if (line.own) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.headlineSmall,
        color = if (line.own) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        fontStyle = if (line.live) FontStyle.Italic else FontStyle.Normal,
        textAlign = if (line.own) TextAlign.End else TextAlign.Start,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

/** Between the halves, for the phone's owner: Stop, Clear, problems, and the debug demo. */
@Composable
private fun MiddleBar(
    state: ConversationState,
    permissionDenied: Boolean,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onOpenLanguages: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as TranslatorApp
    val scope = rememberCoroutineScope()
    var demoError by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.phase != Phase.OFF) OutlinedButton(onClick = onStop) { Text("Stop") }
            if (state.turns.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear") }
            if (BuildConfig.DEBUG && state.phase == Phase.OFF) {
                TextButton(onClick = {
                    demoError = null
                    scope.launch { demoError = runDemoConversation(app) }
                }) { Text("Demo") }
            }
        }
        val notice = when (val n = state.notice) {
            null -> null
            is Notice.MicTimedOut -> "Mic turned off after ${n.seconds} s of silence. Tap Speak to go on."
            is Notice.PackMissing -> {
                val name = sideTexts[n.lang]?.name ?: n.lang
                if (n.outdated) "Update $name in Languages first." else "Install $name in Languages first."
            }
            is Notice.MicProblem -> "Could not use the microphone: ${n.detail}."
            is Notice.Failed -> "Something went wrong: ${n.detail}"
        }
        notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
        if (state.notice is Notice.PackMissing) TextButton(onClick = onOpenLanguages) { Text("Open Languages") }
        if (permissionDenied) {
            Text(
                "The app needs the microphone to hear the conversation. Nothing is recorded or sent anywhere.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onOpenAppSettings) { Text("Open app settings") }
        }
        demoError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
