package app.voicetranslator.ui.conversation

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import app.voicetranslator.pipeline.PackUnavailableException
import app.voicetranslator.pipeline.Phase
import app.voicetranslator.pipeline.Side
import app.voicetranslator.pipeline.findMissingPack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What each half says, in that person's own language. */
private class SideText(
    val speak: String,
    val listening: String,
    val othersTurn: String,
    val translating: String,
    val speaking: String,
    val loading: String,
    val idle: String,
    /** First-use instructions; the argument is the other person's language, named in this one. */
    val howTo: (String) -> String,
    /** Language names in this language. */
    val names: Map<String, String>,
)

private val sideTexts = mapOf(
    "en" to SideText(
        speak = "Speak", listening = "Listening… speak English",
        othersTurn = "The other person is speaking", translating = "Translating…", speaking = "Playing the translation",
        loading = "Getting ready…", idle = "Tap Speak to start",
        howTo = { other ->
            "Lay the phone between you, with the upside-down half facing the other person.\n\n" +
                "1. Tap Speak and talk.\n" +
                "2. Pause, and the phone says it in $other.\n" +
                "3. The other person answers. No need to tap: the phone listens to them next."
        },
        names = mapOf("en" to "English", "es" to "Spanish"),
    ),
    "es" to SideText(
        speak = "Hablar", listening = "Escuchando… habla en español",
        othersTurn = "La otra persona está hablando", translating = "Traduciendo…", speaking = "Reproduciendo la traducción",
        loading = "Preparando…", idle = "Toca Hablar para empezar",
        howTo = { other ->
            "1. Toca Hablar y habla.\n" +
                "2. Haz una pausa y el teléfono lo dirá en $other.\n" +
                "3. La otra persona responde. No hace falta tocar: el teléfono la escucha a continuación."
        },
        names = mapOf("en" to "inglés", "es" to "español"),
    ),
)

/** Language names as the phone's owner (the English side) reads them. */
private fun ownerName(lang: String) = when (lang) {
    "en" -> "English"
    "es" -> "Español"
    else -> lang
}

/** About 1 GB is in use with every model loaded (measured in M6); warn below this much free memory. */
private const val MEMORY_NEEDED_BYTES = 1_000_000_000L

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
    val gender by app.settings.voiceGender.collectAsStateWithLifecycle()
    val running = state.phase != Phase.OFF
    val scope = rememberCoroutineScope()
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingSide by remember { mutableStateOf<Side?>(null) }
    var lowMemorySide by remember { mutableStateOf<Side?>(null) }
    var showHistory by remember { mutableStateOf(false) }

    // Are all packs installed? Checked again whenever the screen comes back (e.g. from Languages).
    var missing by remember { mutableStateOf<PackUnavailableException?>(null) }
    var checks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    LaunchedEffect(checks, gender, state.notice) {
        missing = withContext(Dispatchers.IO) {
            findMissingPack(
                app.packManager.packsDir, app.packManager.installedPacks,
                listOf(pipeline.lang(Side.NEAR), pipeline.lang(Side.FAR)), gender,
            )
        }
    }

    // The mic must not stay on in the background, and the screen should not sleep mid-conversation.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { pipeline.stop() }
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }
    // The halves face two people across a table, which only works in portrait. A phone lying flat
    // also rotates at random, which would flip the layout mid-conversation.
    DisposableEffect(Unit) {
        val activity = context as? Activity
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        val side = pendingSide
        pendingSide = null
        if (granted && side != null) pipeline.tap(side)
    }

    fun start(side: Side) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            permissionDenied = false
            pipeline.tap(side)
        } else {
            pendingSide = side
            askPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun onSpeak(side: Side) = when {
        pipeline.isRunning -> pipeline.tap(side)
        !pipeline.modelsLoaded && memoryIsLow(context) -> lowMemorySide = side
        else -> start(side)
    }

    val notReady = missing
    if (notReady != null && !running) {
        SetupCard(notReady, onOpenLanguages)
        return
    }

    Column(Modifier.fillMaxSize()) {
        // rotate(180f) turns drawing and touch together, so the top half works upside down.
        SideHalf(Side.FAR, pipeline.lang(Side.FAR), pipeline.lang(Side.NEAR), state, onSpeak = { onSpeak(Side.FAR) }, Modifier.weight(1f).rotate(180f))
        MiddleBar(
            state = state,
            permissionDenied = permissionDenied,
            onStop = pipeline::stop,
            onHistory = { showHistory = true },
            onOpenLanguages = onOpenLanguages,
            onOpenAppSettings = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            },
            onDemo = { scope.launch { runDemoConversation(app) } },
        )
        SideHalf(Side.NEAR, pipeline.lang(Side.NEAR), pipeline.lang(Side.FAR), state, onSpeak = { onSpeak(Side.NEAR) }, Modifier.weight(1f))
    }

    lowMemorySide?.let { side ->
        AlertDialog(
            onDismissRequest = { lowMemorySide = null },
            title = { Text("Memory is low") },
            text = {
                Text(
                    "A conversation needs about 1 GB of free memory, and this phone has less right now. " +
                        "Closing other apps helps. If you start anyway, the app may stop.",
                )
            },
            confirmButton = { TextButton(onClick = { lowMemorySide = null; start(side) }) { Text("Start anyway") } },
            dismissButton = { TextButton(onClick = { lowMemorySide = null }) { Text("Cancel") } },
        )
    }
    if (showHistory) {
        HistoryDialog(state, langOf = pipeline::lang, onClear = pipeline::clearHistory, onClose = { showHistory = false })
    }
}

private fun memoryIsLow(context: Context): Boolean {
    val info = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
    return info.lowMemory || info.availMem < MEMORY_NEEDED_BYTES
}

/** Shown instead of the conversation until every language it needs is installed. */
@Composable
private fun SetupCard(missing: PackUnavailableException, onOpenLanguages: () -> Unit) {
    val name = ownerName(missing.lang)
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Almost ready", style = MaterialTheme.typography.headlineMedium)
        Text(
            when (missing.reason) {
                PackUnavailableException.Reason.PACK_NOT_INSTALLED ->
                    "To translate a conversation, install English and Español first. $name is missing. " +
                        "Each language is a one-time download of a few hundred MB. After that, everything works offline."
                PackUnavailableException.Reason.PACK_OUTDATED ->
                    "$name needs an update before you can start. It is a one-time download; after that, everything works offline."
            },
            textAlign = TextAlign.Center,
        )
        Button(onClick = onOpenLanguages) { Text("Open Languages") }
    }
}

/** One person's half: the conversation in their language, newest at the bottom, and their Speak button. */
@Composable
private fun SideHalf(side: Side, lang: String, otherLang: String, state: ConversationState, onSpeak: () -> Unit, modifier: Modifier) {
    val text = sideTexts[lang] ?: sideTexts.getValue("en")
    val mine = state.listeningTo == side
    val status = when (state.phase) {
        Phase.OFF -> text.idle
        Phase.LOADING -> text.loading
        Phase.LISTENING -> if (mine) text.listening else text.othersTurn
        Phase.TRANSLATING -> text.translating
        Phase.SPEAKING -> text.speaking
    }
    val listening = mine && state.phase == Phase.LISTENING
    val background = if (listening) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface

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
        if (lines.isEmpty() && state.phase == Phase.OFF) {
            // First use: say how it works, in this person's language.
            Text(
                text.howTo(text.names[otherLang] ?: otherLang),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
            )
        } else {
            // reverseLayout keeps the newest line in view without scrolling code.
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true) {
                items(lines.asReversed()) { line -> LineText(line) }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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

/** Between the halves, for the phone's owner: Stop, History, problems, and the debug demo. */
@Composable
private fun MiddleBar(
    state: ConversationState,
    permissionDenied: Boolean,
    onStop: () -> Unit,
    onHistory: () -> Unit,
    onOpenLanguages: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onDemo: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.phase != Phase.OFF) OutlinedButton(onClick = onStop) { Text("Stop") }
            if (state.turns.isNotEmpty()) TextButton(onClick = onHistory) { Text("History") }
            if (BuildConfig.DEBUG && state.phase == Phase.OFF) TextButton(onClick = onDemo) { Text("Demo") }
        }
        val notice = when (val n = state.notice) {
            null -> null
            is Notice.MicTimedOut -> "Mic turned off after ${n.seconds} s of silence. Tap Speak to go on."
            is Notice.PackMissing -> {
                val name = ownerName(n.lang)
                if (n.outdated) "Update $name in Languages first." else "Install $name in Languages first."
            }
            is Notice.MicProblem -> "Could not use the microphone: ${n.detail}. Another app may be using it."
            Notice.LowMemory -> "The phone ran out of memory. Close other apps and tap Speak again."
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
    }
}
