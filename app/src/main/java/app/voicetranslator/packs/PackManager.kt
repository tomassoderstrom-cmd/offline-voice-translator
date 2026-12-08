package app.voicetranslator.packs

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.voicetranslator.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** What the Languages screen shows for one pack. */
data class PackState(
    val lang: String,
    val name: String,
    val bytes: Long,
    val isRemovable: Boolean,
    val status: Status,
    /** What installing or updating would download; less than [bytes] for most updates. */
    val downloadBytes: Long = bytes,
    /** False for a language without speech recognition: its speaker types. */
    val canHear: Boolean = true,
) {
    sealed interface Status {
        data object NotInstalled : Status
        data object WaitingForNetwork : Status
        data class Downloading(val done: Long, val total: Long) : Status
        data class Installed(val updateAvailable: Boolean) : Status
        data class Failed(val kind: String, val neededBytes: Long) : Status
    }
}

sealed interface CatalogState {
    data object Loading : CatalogState
    /** [offline] means the copy saved from the last successful download is shown. */
    data class Loaded(val catalog: Catalog, val offline: Boolean) : CatalogState
    data object Unavailable : CatalogState
}

/** Front door for everything about language packs: catalog, installs and deletes. */
class PackManager(private val context: Context) {
    val packsDir = File(context.filesDir, "packs")
    private val catalogFile = File(context.filesDir, "catalog.json")
    private val workManager = WorkManager.getInstance(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val installedPacks = InstalledPacks(packsDir)
    val installer = PackInstaller(packsDir, installedPacks, HttpDownloader(), log = { Log.i(PackDownloadWorker.TAG, it) })

    private val _catalog = MutableStateFlow<CatalogState>(CatalogState.Loading)
    val catalog: StateFlow<CatalogState> = _catalog

    /** Bumped after a delete, so the pack list reads installed.json again. */
    private val changes = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val packs: Flow<List<PackState>> = _catalog.flatMapLatest { state ->
        val catalog = (state as? CatalogState.Loaded)?.catalog ?: return@flatMapLatest flowOf(emptyList())
        val works = catalog.packs.map { p ->
            workManager.getWorkInfosForUniqueWorkFlow(workName(p.lang))
        }
        combine(works + changes) { array ->
            val installed = installedPacks.read().associate { it.lang to it.version }
            catalog.packs.mapIndexed { i, p ->
                @Suppress("UNCHECKED_CAST")
                val info = (array[i] as List<WorkInfo>).firstOrNull()
                val onPhone = if (p.lang in installed) PackEntry.readFrom(File(packsDir, p.lang)) else null
                // A shared model it needs that is missing or outdated counts as an update of the pack.
                val shared = catalog.sharedToInstall(p, installed)
                val sharedBytes = shared.sumOf { s ->
                    s.downloadBytesFrom(if (s.lang in installed) PackEntry.readFrom(File(packsDir, s.lang)) else null)
                }
                val status = status(p, installed[p.lang], info).let {
                    if (it is PackState.Status.Installed && shared.isNotEmpty()) PackState.Status.Installed(updateAvailable = true) else it
                }
                PackState(
                    p.lang, p.name, p.totalBytes + p.needs.mapNotNull(catalog::shared).sumOf { it.totalBytes },
                    p.isRemovable, status,
                    downloadBytes = (if (p.lang in installed && installed.getValue(p.lang) >= p.version) 0 else p.downloadBytesFrom(onPhone)) + sharedBytes,
                    canHear = p.recognizer != PackEntry.NONE,
                )
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun status(pack: PackEntry, installedVersion: Int?, info: WorkInfo?): PackState.Status {
        if (info != null && !info.state.isFinished) {
            val done = info.progress.getLong(PackDownloadWorker.KEY_DONE, -1)
            val total = info.progress.getLong(PackDownloadWorker.KEY_TOTAL, pack.totalBytes)
            return when {
                info.state == WorkInfo.State.RUNNING && done >= 0 -> PackState.Status.Downloading(done, total)
                info.state == WorkInfo.State.RUNNING -> PackState.Status.Downloading(0, pack.totalBytes)
                else -> PackState.Status.WaitingForNetwork
            }
        }
        if (installedVersion != null) return PackState.Status.Installed(updateAvailable = installedVersion < pack.version)
        if (info?.state == WorkInfo.State.FAILED) {
            return PackState.Status.Failed(
                info.outputData.getString(PackDownloadWorker.KEY_ERROR) ?: PackDownloadWorker.ERROR_NETWORK,
                info.outputData.getLong(PackDownloadWorker.KEY_NEEDED, 0),
            )
        }
        return PackState.Status.NotInstalled
    }

    private val catalogLoader = CatalogLoader(
        urls = BuildConfig.CATALOG_URLS.split(","),
        fetch = ::fetch,
        readSaved = { runCatching { catalogFile.readText() }.getOrNull() },
        readBundled = { runCatching { context.assets.open("catalog.json").bufferedReader().use { it.readText() } }.getOrNull() },
        save = ::saveCatalog,
        log = { Log.w(PackDownloadWorker.TAG, it) },
    )

    /** Loads the latest catalog, from a backup address or a copy on the phone if need be. */
    suspend fun refreshCatalog() = withContext(Dispatchers.IO) {
        if (_catalog.value !is CatalogState.Loaded) _catalog.value = CatalogState.Loading
        _catalog.value = catalogLoader.load()?.let { CatalogState.Loaded(it.catalog, it.offline) }
            ?: CatalogState.Unavailable
    }

    /** The newest catalog on the phone (saved or built in), without using the network. */
    fun cachedCatalog(): Catalog? = catalogLoader.cached()

    fun install(lang: String) {
        val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
            .setInputData(workDataOf(PackDownloadWorker.KEY_LANG to lang))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        // KEEP: tapping Install twice does not start a second download of the same pack.
        workManager.enqueueUniqueWork(workName(lang), ExistingWorkPolicy.KEEP, request)
    }

    /** Stops a download and throws away what was downloaded so far. */
    fun cancel(lang: String) {
        scope.launch {
            workManager.cancelUniqueWork(workName(lang))
            // Wait until the worker has really stopped writing before deleting its files.
            workManager.getWorkInfosForUniqueWorkFlow(workName(lang)).first { infos -> infos.all { it.state.isFinished } }
            installer.discardStaging(lang)
        }
    }

    suspend fun delete(lang: String) = withContext(Dispatchers.IO) {
        installer.delete(lang)
        // A shared model (Parakeet) goes with the last language that used it.
        val sharedIds = cachedCatalog()?.shared?.map { it.lang }.orEmpty()
        val installed = installedPacks.read().map { it.lang }
        val needs = installed.filter { it !in sharedIds }.map { PackEntry.readFrom(File(packsDir, it))?.needs.orEmpty() }
        for (id in unneededShared(installed, sharedIds, needs)) {
            Log.i(PackDownloadWorker.TAG, "deleting shared $id: no language needs it")
            installer.delete(id)
        }
        changes.value++
    }

    fun cleanUpInBackground() {
        scope.launch { runCatching { installer.cleanUp() } }
    }

    private fun saveCatalog(text: String) {
        val tmp = File(catalogFile.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(catalogFile)) {
            catalogFile.delete()
            tmp.renameTo(catalogFile)
        }
    }

    private fun fetch(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.useCaches = false
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun workName(lang: String) = "install-pack-$lang"
}
