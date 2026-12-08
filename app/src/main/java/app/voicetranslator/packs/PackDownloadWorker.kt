package app.voicetranslator.packs

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.voicetranslator.TranslatorApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Downloads and installs one language pack. WorkManager keeps it running after the app is
 * closed and restarts it after a reboot; the installer resumes partial files, so a restart
 * costs little.
 */
class PackDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val lang = inputData.getString(KEY_LANG) ?: return Result.failure()
        val manager = (applicationContext as TranslatorApp).packManager
        val catalog = manager.cachedCatalog() ?: return Result.failure(error(ERROR_CATALOG))
        val pack = catalog.pack(lang) ?: return Result.failure(error(ERROR_CATALOG))
        // Shared models it needs (Parakeet) first, then the pack, as one download for the user.
        val installedVersions = manager.installedPacks.read().associate { it.lang to it.version }
        val steps = catalog.sharedToInstall(pack, installedVersions) + pack
        val grandTotal = steps.sumOf { it.totalBytes }

        // Android 12+ only allows this while the app is visible. A retry that starts in the
        // background runs as normal background work instead: no notification, and the system
        // may pause it, but the installer resumes where it stopped.
        val inForeground = try {
            setForeground(foregroundInfo(pack.name, 0, grandTotal))
            true
        } catch (e: IllegalStateException) {
            Log.i(TAG, "downloading ${pack.lang} without a notification: ${e.message}")
            false
        }

        return withContext(Dispatchers.IO) {
            var lastUpdate = 0L
            try {
                var before = 0L // bytes of the steps already done
                for (step in steps) {
                    manager.installer.install(
                        step,
                        onProgress = { stepDone, _ ->
                            val done = before + stepDone
                            val total = grandTotal
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastUpdate >= 500 || done == total) {
                                lastUpdate = now
                                // Called from the IO thread; these WorkManager calls are quick.
                                runBlocking {
                                    setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
                                    if (inForeground) setForeground(foregroundInfo(pack.name, done, total))
                                }
                            }
                        },
                        isStopped = { isStopped },
                    )
                    before += step.totalBytes
                    Log.i(TAG, "installed ${step.lang} v${step.version}")
                }
                Result.success()
            } catch (e: NotEnoughStorageException) {
                Log.w(TAG, "install ${pack.lang}: ${e.message}")
                Result.failure(error(ERROR_STORAGE, e.neededBytes))
            } catch (e: ChecksumMismatchException) {
                // The bad file was deleted; one fresh download usually fixes a corrupted transfer.
                Log.w(TAG, "install ${pack.lang}: ${e.message}")
                if (runAttemptCount < 1) Result.retry() else Result.failure(error(ERROR_CHECKSUM))
            } catch (e: InstallStoppedException) {
                Result.retry() // WorkManager ignores this when it stopped the work itself.
            } catch (e: IOException) {
                Log.w(TAG, "install ${pack.lang}: ${e.message}")
                if (runAttemptCount < MAX_NETWORK_RETRIES) Result.retry() else Result.failure(error(ERROR_NETWORK))
            }
        }
    }

    private fun error(kind: String, bytes: Long = 0) = workDataOf(KEY_ERROR to kind, KEY_NEEDED to bytes)

    private fun foregroundInfo(name: String, done: Long, total: Long): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Language downloads", NotificationManager.IMPORTANCE_LOW),
        )
        val percent = if (total > 0) (done * 100 / total).toInt() else 0
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading $name")
            .setContentText("$percent%")
            .setProgress(100, percent, total == 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return ForegroundInfo(id.hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val TAG = "PackManager"
        const val KEY_LANG = "lang"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        const val KEY_NEEDED = "needed"
        const val ERROR_STORAGE = "storage"
        const val ERROR_CHECKSUM = "checksum"
        const val ERROR_NETWORK = "network"
        const val ERROR_CATALOG = "catalog"
        private const val CHANNEL = "pack_downloads"
        private const val MAX_NETWORK_RETRIES = 5
    }
}
