package app.voicetranslator

import android.app.Application
import app.voicetranslator.packs.PackManager
import app.voicetranslator.pipeline.BergamotEngine
import app.voicetranslator.pipeline.Speaker
import app.voicetranslator.pipeline.Translator
import app.voicetranslator.settings.AppSettings

/** Holds the app-wide objects. A tiny hand-written container instead of a DI library. */
class TranslatorApp : Application() {
    val packManager: PackManager by lazy { PackManager(this) }
    val settings: AppSettings by lazy { AppSettings(this) }
    val speaker: Speaker by lazy { Speaker(packManager.packsDir, packManager.installedPacks) }
    val translator: Translator by lazy {
        Translator(packManager.packsDir, packManager.installedPacks, createEngine = { BergamotEngine(this, it) })
    }

    override fun onCreate() {
        super.onCreate()
        packManager.cleanUpInBackground()
    }
}
