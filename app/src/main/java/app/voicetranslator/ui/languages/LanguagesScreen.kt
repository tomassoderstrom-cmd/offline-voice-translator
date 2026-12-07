package app.voicetranslator.ui.languages

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranslator.TranslatorApp
import app.voicetranslator.packs.CatalogState
import app.voicetranslator.packs.PackDownloadWorker
import app.voicetranslator.packs.PackState
import app.voicetranslator.packs.PackState.Status

@Composable
fun LanguagesScreen() {
    val app = LocalContext.current.applicationContext as TranslatorApp
    val vm: LanguagesViewModel = viewModel { LanguagesViewModel(app.packManager) }
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf<PackState?>(null) }

    // Android 13+ asks before showing the download notification. The download works either way.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun install(lang: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        vm.install(lang)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Languages", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(vertical = 16.dp))
        when (val c = catalog) {
            CatalogState.Loading -> Box { CircularProgressIndicator() }
            CatalogState.Unavailable -> Column {
                Text("Can't load the list of languages. Connect to the internet and try again.")
                Spacer(Modifier.height(8.dp))
                Button(onClick = vm::refresh) { Text("Try again") }
            }
            is CatalogState.Loaded -> {
                if (c.offline) {
                    Text(
                        "Offline: showing the saved list.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(items, key = { it.lang }) { pack ->
                        PackCard(pack, onInstall = { install(pack.lang) }, onCancel = { vm.cancel(pack.lang) }, onDelete = { confirmDelete = pack })
                    }
                }
            }
        }
    }

    confirmDelete?.let { pack ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${pack.name}?") },
            text = { Text("This frees ${megabytes(pack.bytes)}. You can install it again later.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(pack.lang); confirmDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Box(content: @Composable () -> Unit) =
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { content() }

@Composable
private fun PackCard(pack: PackState, onInstall: () -> Unit, onCancel: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(pack.name, style = MaterialTheme.typography.titleLarge)
                    Text(subtitle(pack), style = MaterialTheme.typography.bodyMedium)
                }
                when (val s = pack.status) {
                    Status.NotInstalled -> Button(onClick = onInstall) { Text("Install") }
                    is Status.Failed -> Button(onClick = onInstall) { Text("Retry") }
                    Status.WaitingForNetwork, is Status.Downloading -> OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    is Status.Installed -> when {
                        s.updateAvailable -> Button(onClick = onInstall) { Text("Update") }
                        pack.isRemovable -> OutlinedButton(onClick = onDelete) { Text("Delete") }
                        else -> {}
                    }
                }
            }
            when (val s = pack.status) {
                is Status.Downloading -> {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { if (s.total > 0) s.done.toFloat() / s.total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is Status.Failed -> Text(
                    failureText(s),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                else -> {}
            }
        }
    }
}

private fun subtitle(pack: PackState): String = when (val s = pack.status) {
    is Status.Downloading -> "Downloading ${megabytes(s.done)} of ${megabytes(s.total)}"
    Status.WaitingForNetwork -> "Waiting for internet…"
    is Status.Installed -> if (pack.isRemovable) "Installed · ${megabytes(pack.bytes)}" else "Installed · always needed"
    else -> if (pack.isRemovable) megabytes(pack.bytes) else "${megabytes(pack.bytes)} · always needed"
}

private fun failureText(s: Status.Failed): String = failureText(s.kind, s.neededBytes)

internal fun failureText(kind: String, neededBytes: Long): String = when (kind) {
    PackDownloadWorker.ERROR_STORAGE -> "Not enough storage. Free up ${megabytes(neededBytes)} and try again."
    PackDownloadWorker.ERROR_CHECKSUM -> "The download was damaged. Try again."
    PackDownloadWorker.ERROR_CATALOG -> "The language list is out of date. Try again."
    else -> "Download failed. Check your internet connection and try again."
}

internal fun megabytes(bytes: Long) = "%.0f MB".format(bytes / 1_000_000.0)
