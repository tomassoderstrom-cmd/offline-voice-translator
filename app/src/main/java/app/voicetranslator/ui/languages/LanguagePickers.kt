package app.voicetranslator.ui.languages

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.voicetranslator.TranslatorApp
import app.voicetranslator.packs.CatalogState
import app.voicetranslator.packs.PackState
import app.voicetranslator.packs.addableChoices
import app.voicetranslator.packs.installedChoices

/** Starts a pack download, first asking (Android 13+) to show its progress notification. */
@Composable
fun rememberInstall(): (String) -> Unit {
    val packManager = (LocalContext.current.applicationContext as TranslatorApp).packManager
    // The download works whether or not the notification is allowed.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return { lang ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        packManager.install(lang)
    }
}

/** Every pack in the catalog, with its state; empty until the catalog has loaded. */
@Composable
private fun catalogPacks(): Pair<CatalogState, List<PackState>> {
    val packManager = (LocalContext.current.applicationContext as TranslatorApp).packManager
    val catalog by packManager.catalog.collectAsStateWithLifecycle()
    val packs by packManager.packs.collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(Unit) { if (catalog !is CatalogState.Loaded) packManager.refreshCatalog() }
    return catalog to packs
}

/** The Add language list: every language that can be downloaded, with its size. */
@Composable
fun AddLanguageDialog(onPick: (String) -> Unit, onClose: () -> Unit) {
    val (catalog, packs) = catalogPacks()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add language") },
        text = {
            LazyColumn {
                when {
                    catalog == CatalogState.Unavailable -> item { Text("Can't load the list of languages. Connect to the internet and try again.") }
                    catalog !is CatalogState.Loaded -> item { Loading() }
                    else -> {
                        val addable = addableChoices(packs)
                        if (addable.isEmpty()) item { Text("Every available language is on this phone.") }
                        items(addable, key = { it.lang }) { pack ->
                            ListItem(
                                headlineContent = { Text(pack.name) },
                                supportingContent = { Text(downloadLine(pack)) },
                                modifier = Modifier.clickable { onPick(pack.lang) },
                            )
                        }
                        item { MoreLanguagesNote() }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

/**
 * Picks one person's language: the installed ones, then the ones that can be downloaded.
 * [otherSide] is what the other person speaks; picking it swaps the two languages.
 * [onChoose] gets the language and whether it still has to be downloaded.
 */
@Composable
fun LanguageDialog(
    title: String,
    current: String,
    otherSide: String,
    onChoose: (lang: String, download: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val (catalog, packs) = catalogPacks()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            LazyColumn {
                val installed = installedChoices(packs)
                items(installed, key = { it.lang }) { pack ->
                    ListItem(
                        headlineContent = { Text(pack.name) },
                        supportingContent = when {
                            pack.lang == otherSide -> { { Text("The other person's language. Choosing it swaps the two.") } }
                            !pack.canHear -> { { Text(TYPED) } }
                            else -> null
                        },
                        leadingContent = { RadioButton(selected = pack.lang == current, onClick = null) },
                        modifier = Modifier.clickable { onChoose(pack.lang, false) },
                    )
                }
                item {
                    Text(
                        "Add a language",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                }
                when {
                    catalog == CatalogState.Unavailable -> item { Text("Can't load the list of languages. Connect to the internet and try again.") }
                    catalog !is CatalogState.Loaded -> item { Loading() }
                    else -> {
                        val addable = addableChoices(packs)
                        if (addable.isEmpty()) item { Text("Every available language is on this phone.") }
                        items(addable, key = { "add-" + it.lang }) { pack ->
                            ListItem(
                                headlineContent = { Text(pack.name) },
                                supportingContent = { Text(downloadLine(pack)) },
                                leadingContent = { RadioButton(selected = pack.lang == current, onClick = null) },
                                modifier = Modifier.clickable { onChoose(pack.lang, true) },
                            )
                        }
                        item { MoreLanguagesNote() }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

/** For languages the app can't hear yet: their speaker types instead. */
private const val TYPED = "Typed: the app can't hear this language yet, so its speaker types"

private fun downloadLine(pack: PackState) =
    "Download ${megabytes(pack.downloadBytes)}" + if (pack.canHear) "" else " · typed, not spoken"

@Composable
private fun Loading() = Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun MoreLanguagesNote() = Text(
    "In some languages, such as Swedish, the words appear after each sentence rather than while the person " +
        "speaks. Languages marked typed have no offline speech recognition yet: that person types, and the " +
        "phone speaks their words aloud.",
    style = MaterialTheme.typography.bodySmall,
    modifier = Modifier.padding(top = 12.dp),
)
