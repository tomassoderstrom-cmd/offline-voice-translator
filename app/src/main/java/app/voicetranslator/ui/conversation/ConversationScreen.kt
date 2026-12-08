package app.voicetranslator.ui.conversation

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voicetranslator.BuildConfig
import app.voicetranslator.TranslatorApp
import app.voicetranslator.packs.CatalogState
import app.voicetranslator.packs.HUB_LANGUAGE
import app.voicetranslator.packs.PackEntry
import app.voicetranslator.packs.SetupDownload
import app.voicetranslator.packs.setupDownload
import app.voicetranslator.packs.languageName
import app.voicetranslator.ui.languages.LanguageDialog
import app.voicetranslator.ui.languages.failureText
import app.voicetranslator.ui.languages.rememberInstall
import app.voicetranslator.ui.languages.megabytes
import app.voicetranslator.pipeline.AsrFiles
import app.voicetranslator.pipeline.ConversationState
import app.voicetranslator.pipeline.Notice
import app.voicetranslator.pipeline.PackUnavailableException
import app.voicetranslator.pipeline.Phase
import app.voicetranslator.pipeline.Side
import app.voicetranslator.pipeline.findMissingPack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What each half says, in that person's own language. */
internal class SideText(
    val speak: String,
    /** The Speak button while this person talks: translate now, without waiting for a pause. */
    val translate: String,
    val listening: String,
    val othersTurn: String,
    val translating: String,
    val speaking: String,
    val loading: String,
    val idle: String,
    /** First-use instructions; the argument is the other person's language, named in this one. */
    val howTo: (String) -> String,
    // For a language without speech recognition, whose speaker types (null: the English text).
    val write: String? = null,
    val send: String? = null,
    val idleWrite: String? = null,
    val howToWrite: ((String) -> String)? = null,
)

private val sideTexts: Map<String, SideText> get() = firstSideTexts + moreSideTexts

private val firstSideTexts = mapOf(
    "en" to SideText(
        speak = "Speak", translate = "Translate", listening = "Listening… speak English",
        othersTurn = "The other person is speaking", translating = "Translating…", speaking = "Playing the translation",
        loading = "Getting ready…", idle = "Tap Speak to start",
        howTo = { other ->
            "Lay the phone between you, with the upside-down half facing the other person.\n\n" +
                "1. Tap Speak and talk.\n" +
                "2. Pause, or tap Translate, and the phone says it in $other.\n" +
                "3. The other person answers. No need to tap: the phone listens to them next."
        },
        write = "Write", send = "Send", idleWrite = "Tap Write to start",
        howToWrite = { other ->
            "1. Tap Write and type what you want to say.\n" +
                "2. Tap Send, and the phone says it in $other.\n" +
                "3. The other person's answer appears here, in English."
        },
    ),
    "es" to SideText(
        speak = "Hablar", translate = "Traducir", listening = "Escuchando… habla en español",
        othersTurn = "La otra persona está hablando", translating = "Traduciendo…", speaking = "Reproduciendo la traducción",
        loading = "Preparando…", idle = "Toca Hablar para empezar",
        howTo = { other ->
            "1. Toca Hablar y habla.\n" +
                "2. Haz una pausa, o toca Traducir, y el teléfono lo dirá en $other.\n" +
                "3. La otra persona responde. No hace falta tocar: el teléfono la escucha a continuación."
        },
    ),
    "de" to SideText(
        speak = "Sprechen", translate = "Übersetzen", listening = "Ich höre zu… sprechen Sie Deutsch",
        othersTurn = "Die andere Person spricht", translating = "Wird übersetzt…", speaking = "Die Übersetzung wird abgespielt",
        loading = "Wird vorbereitet…", idle = "Tippen Sie auf Sprechen, um zu beginnen",
        howTo = { other ->
            "1. Tippen Sie auf Sprechen und sprechen Sie.\n" +
                "2. Machen Sie eine Pause oder tippen Sie auf Übersetzen, und das Telefon sagt es auf $other.\n" +
                "3. Die andere Person antwortet. Sie müssen nicht tippen: Das Telefon hört ihr als Nächstes zu."
        },
    ),
    "fr" to SideText(
        speak = "Parler", translate = "Traduire", listening = "J'écoute… parlez français",
        othersTurn = "L'autre personne parle", translating = "Traduction…", speaking = "Lecture de la traduction",
        loading = "Préparation…", idle = "Touchez Parler pour commencer",
        howTo = { other ->
            "1. Touchez Parler et parlez.\n" +
                "2. Faites une pause, ou touchez Traduire, et le téléphone le dira en $other.\n" +
                "3. L'autre personne répond. Inutile de toucher : le téléphone l'écoute ensuite."
        },
    ),
    "sv" to SideText(
        speak = "Tala", translate = "Översätt", listening = "Jag lyssnar… tala svenska",
        othersTurn = "Den andra personen talar", translating = "Översätter…", speaking = "Spelar upp översättningen",
        loading = "Förbereder…", idle = "Tryck på Tala för att börja",
        howTo = { other ->
            "1. Tryck på Tala och prata.\n" +
                "2. Gör en paus, eller tryck på Översätt, så säger telefonen det på $other.\n" +
                "3. Den andra personen svarar. Du behöver inte trycka: telefonen lyssnar på hen sedan.\n\n" +
                "Texten visas när du har pratat klart, inte medan du talar."
        },
    ),
)

/** "A", "A and B", "A, B and C". */
private fun listOfNames(names: List<String>) =
    if (names.size <= 1) names.joinToString() else names.dropLast(1).joinToString(", ") + " and " + names.last()

/** Language names as the phone's owner reads them: each in its own language, as in the catalog. */
private fun ownerName(lang: String) = languageName(lang)

/** About 1 GB is in use with every model loaded (measured in M6); warn below this much free memory. */
private const val MEMORY_NEEDED_BYTES = 1_000_000_000L

/** With a per-sentence language (Swedish, Parakeet) it is about 1.7 GB (measured 2026-12-08). */
private const val MEMORY_NEEDED_PER_SENTENCE_BYTES = 1_700_000_000L

/** Free memory a conversation between [langs] needs, by the kind of speech model their packs have. */
private fun memoryNeeded(app: TranslatorApp, langs: List<String>): Long =
    if (langs.any { PackEntry.readFrom(File(app.packManager.packsDir, it))?.recognizer == PackEntry.PER_SENTENCE }) {
        MEMORY_NEEDED_PER_SENTENCE_BYTES
    } else {
        MEMORY_NEEDED_BYTES
    }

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
    val myVoice by app.settings.myVoice.collectAsStateWithLifecycle()
    val otherVoice by app.settings.otherVoice.collectAsStateWithLifecycle()
    val running = state.phase != Phase.OFF
    val scope = rememberCoroutineScope()
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingSide by remember { mutableStateOf<Side?>(null) }
    var lowMemorySide by remember { mutableStateOf<Side?>(null) }
    /** Whose typing box is open, if any. */
    var writing by remember { mutableStateOf<Side?>(null) }
    var pendingTyped by remember { mutableStateOf<Pair<Side, String>?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    /** Whose language is being chosen, if any. */
    var choosingLanguage by remember { mutableStateOf<Side?>(null) }
    val languages by pipeline.languages.collectAsStateWithLifecycle()
    val near = languages.getValue(Side.NEAR)
    val far = languages.getValue(Side.FAR)
    val install = rememberInstall()

    // Are all packs installed? Checked again whenever the screen comes back (e.g. from Languages).
    var missing by remember { mutableStateOf<PackUnavailableException?>(null) }
    var checks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    val autoDetect by app.settings.autoDetect.collectAsStateWithLifecycle()
    LaunchedEffect(checks, myVoice, otherVoice, autoDetect, state.notice, languages) {
        missing = withContext(Dispatchers.IO) {
            findMissingPack(
                app.packManager.packsDir, app.packManager.installedPacks,
                listOf(near, far), setOf(myVoice, otherVoice), detection = autoDetect,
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
        val typed = pendingTyped
        pendingTyped = null
        if (granted && typed != null) pipeline.type(typed.first, typed.second)
    }

    // Which languages the mic can hear; a language without a recognizer is typed (read from pack.json).
    val canHear = remember(languages, checks) { languages.mapValues { (_, l) -> AsrFiles.canHear(app.packManager.packsDir, l) } }

    /** Typed text starts the conversation, which then listens for the answer, so it needs the mic too. */
    fun type(side: Side, text: String) {
        val needsMic = canHear.values.any { it }
        if (pipeline.isRunning || !needsMic ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            pipeline.type(side, text)
        } else {
            pendingTyped = side to text
            askPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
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
        !pipeline.modelsLoaded && memoryIsLow(context, memoryNeeded(app, listOf(near, far))) -> lowMemorySide = side
        else -> start(side)
    }

    choosingLanguage?.let { side ->
        LanguageDialog(
            title = if (side == Side.NEAR) "I speak" else "The other person speaks",
            current = languages.getValue(side),
            otherSide = languages.getValue(side.other),
            onChoose = { lang, download ->
                if (download) install(lang)
                app.chooseLanguage(side, lang)
                choosingLanguage = null
            },
            onClose = { choosingLanguage = null },
        )
    }

    val notReady = missing
    if (notReady != null && !running) {
        // English is needed even when neither person speaks it: it has the pause detector, the language
        // detector and the voices' pronunciation data, and translations between other languages go through it.
        SetupCard(listOf(HUB_LANGUAGE, near, far).distinct(), onOpenLanguages, onChooseLanguage = { choosingLanguage = Side.FAR }, onInstalled = { checks++ })
        return
    }

    Column(Modifier.fillMaxSize()) {
        // rotate(180f) turns drawing and touch together, so the top half works upside down.
        SideHalf(
            Side.FAR, far, near, state, canHear.getValue(Side.FAR),
            onSpeak = { onSpeak(Side.FAR) }, onWrite = { writing = Side.FAR }, Modifier.weight(1f).rotate(180f),
        )
        MiddleBar(
            state = state,
            permissionDenied = permissionDenied,
            languages = languages,
            onChooseLanguage = { choosingLanguage = it },
            onSwap = app::swapLanguages,
            onStop = pipeline::stop,
            onHistory = { showHistory = true },
            onOpenLanguages = onOpenLanguages,
            onOpenAppSettings = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            },
            onDemo = { scope.launch { runDemoConversation(app) } },
        )
        SideHalf(
            Side.NEAR, near, far, state, canHear.getValue(Side.NEAR),
            onSpeak = { onSpeak(Side.NEAR) }, onWrite = { writing = Side.NEAR }, Modifier.weight(1f),
        )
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
    writing?.let { side ->
        // A dialog is its own window and is never upside down: the person turns the phone to type.
        WriteDialog(languages.getValue(side), onSend = { type(side, it); writing = null }, onClose = { writing = null })
    }
    if (showHistory) {
        HistoryDialog(state, langOf = pipeline::lang, onClear = pipeline::clearHistory, onClose = { showHistory = false })
    }
}

private fun memoryIsLow(context: Context, needed: Long): Boolean {
    val info = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
    return info.lowMemory || info.availMem < needed
}

/**
 * Shown instead of the conversation until every language it needs is installed: one button
 * downloads everything missing, with combined progress. [onInstalled] runs when all is in place.
 */
@Composable
private fun SetupCard(langs: List<String>, onOpenLanguages: () -> Unit, onChooseLanguage: () -> Unit, onInstalled: () -> Unit) {
    val packManager = (LocalContext.current.applicationContext as TranslatorApp).packManager
    val scope = rememberCoroutineScope()
    val catalog by packManager.catalog.collectAsStateWithLifecycle()
    val packs by packManager.packs.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(Unit) { packManager.refreshCatalog() }

    val download = packs?.takeIf { catalog is CatalogState.Loaded }?.let { setupDownload(it, langs) }
    LaunchedEffect(download == SetupDownload.Done) { if (download == SetupDownload.Done) onInstalled() }

    // Android 13+ asks before showing the download notification. The download works either way.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun installAll(langs: List<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        langs.forEach(packManager::install)
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Almost ready", style = MaterialTheme.typography.headlineMedium)
        when {
            catalog == CatalogState.Unavailable || download == SetupDownload.Unavailable -> {
                Text(
                    "Can't reach the download server. Connect to the internet and try again.",
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { scope.launch { packManager.refreshCatalog() } }) { Text("Try again") }
            }
            download == null -> CircularProgressIndicator()
            download is SetupDownload.Ready -> {
                val names = listOfNames(download.names)
                Text(
                    if (download.update) {
                        "$names needs an update before you can start. It is a one-time download; after that, everything works offline."
                    } else {
                        "To translate a conversation, this phone needs $names. It is a one-time download; " +
                            "after that, everything works offline. Wi-Fi is recommended."
                    },
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { installAll(download.langs) }) {
                    Text("${if (download.update) "Update" else "Download"} $names (${megabytes(download.bytes)})")
                }
            }
            download is SetupDownload.InProgress -> {
                Text(
                    if (download.waitingForNetwork) "Waiting for internet…"
                    else "Downloading ${megabytes(download.done)} of ${megabytes(download.total)}",
                    textAlign = TextAlign.Center,
                )
                LinearProgressIndicator(
                    progress = { if (download.total > 0) download.done.toFloat() / download.total else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "You can leave the app. The download carries on in the background.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
            download is SetupDownload.Failed -> {
                Text(failureText(download.kind, download.neededBytes), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                Button(onClick = { installAll(download.langs) }) { Text("Try again") }
            }
            // Installed, but the conversation still cannot start (checked again on return).
            else -> Text("Something is still missing. Open Languages to check.", textAlign = TextAlign.Center)
        }
        TextButton(onClick = onChooseLanguage) { Text("Choose another language") }
        TextButton(onClick = onOpenLanguages) { Text("Open Languages") }
    }
}

/** One person's half: the conversation in their language, newest at the bottom, and their Speak button. */
@Composable
private fun SideHalf(
    side: Side,
    lang: String,
    otherLang: String,
    state: ConversationState,
    /** False: this person types (no speech recognition for their language). */
    canHear: Boolean,
    onSpeak: () -> Unit,
    onWrite: () -> Unit,
    modifier: Modifier,
) {
    val text = sideTexts[lang] ?: sideTexts.getValue("en")
    val english = sideTexts.getValue("en")
    val mine = state.listeningTo == side
    val status = when (state.phase) {
        Phase.OFF -> if (canHear) text.idle else text.idleWrite ?: english.idleWrite!!
        Phase.LOADING -> text.loading
        Phase.LISTENING -> when {
            mine -> text.listening
            !canHear -> text.idleWrite ?: english.idleWrite!!
            else -> text.othersTurn
        }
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
            val otherName = languageName(otherLang, inLang = lang, capitalized = false)
            Text(
                if (canHear) text.howTo(otherName) else (text.howToWrite ?: english.howToWrite!!)(otherName),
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
                onClick = if (canHear) onSpeak else onWrite,
                shape = CircleShape,
                modifier = Modifier.size(96.dp),
                contentPadding = PaddingValues(4.dp),
                colors = if (listening) ButtonDefaults.buttonColors()
                else ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                val label = when {
                    !canHear -> text.write ?: english.write!!
                    // Words are coming in: pressing now translates them without waiting for a pause.
                    listening && state.partial.isNotBlank() -> text.translate
                    listening -> "●"
                    else -> text.speak
                }
                Text(label, maxLines = 1)
            }
        }
    }
}

private data class Line(val text: String, val own: Boolean, val live: Boolean)

/** A box to type a sentence in [lang], for a person whose language the app cannot hear. */
@Composable
private fun WriteDialog(lang: String, onSend: (String) -> Unit, onClose: () -> Unit) {
    val text = sideTexts[lang] ?: sideTexts.getValue("en")
    val english = sideTexts.getValue("en")
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(languageName(lang)) },
        text = {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSend(typed) }, enabled = typed.isNotBlank()) { Text(text.send ?: english.send!!) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("✕") } },
    )
}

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
    languages: Map<Side, String>,
    onChooseLanguage: (Side) -> Unit,
    onSwap: () -> Unit,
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
        // Changing a language ends the conversation, so it is only offered while it is off.
        // The other person's language first: their half is the top one.
        if (state.phase == Phase.OFF) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onChooseLanguage(Side.FAR) }) { Text("${ownerName(languages.getValue(Side.FAR))} ▾") }
                TextButton(onClick = onSwap, modifier = Modifier.semantics { contentDescription = "Swap languages" }) { Text("⇅") }
                TextButton(onClick = { onChooseLanguage(Side.NEAR) }) { Text("${ownerName(languages.getValue(Side.NEAR))} ▾") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.phase != Phase.OFF) OutlinedButton(onClick = onStop) { Text("Stop") }
            if (state.turns.isNotEmpty()) TextButton(onClick = onHistory) { Text("History") }
            // The demo has sentences for a few languages only.
            if (BuildConfig.DEBUG && state.phase == Phase.OFF && demoLanguages.containsAll(languages.values)) {
                TextButton(onClick = onDemo) { Text("Demo") }
            }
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
