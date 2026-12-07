package app.voicetranslator

import android.app.Application
import app.voicetranslator.packs.PackManager
import app.voicetranslator.pipeline.Speaker
import app.voicetranslator.settings.AppSettings

/** Holds the app-wide objects. A tiny hand-written container instead of a DI library. */
class TranslatorApp : Application() {
    val packManager: PackManager by lazy { PackManager(this) }
    val settings: AppSettings by lazy { AppSettings(this) }
    val speaker: Speaker by lazy { Speaker(packManager.packsDir, packManager.installedPacks) }

    override fun onCreate() {
        super.onCreate()
        packManager.cleanUpInBackground()
    }
}
