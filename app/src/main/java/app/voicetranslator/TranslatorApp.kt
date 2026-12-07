package app.voicetranslator

import android.app.Application
import app.voicetranslator.packs.PackManager
import app.voicetranslator.audio.MicRecorder
import app.voicetranslator.pipeline.BergamotEngine
import app.voicetranslator.pipeline.Listener
import app.voicetranslator.pipeline.SherpaAsrEngine
import app.voicetranslator.pipeline.SileroPauseDetector
import app.voicetranslator.pipeline.Speaker
import app.voicetranslator.pipeline.Translator
import app.voicetranslator.settings.AppSettings

/** Holds the app-wide objects. A tiny hand-written container instead of a DI library. */
class TranslatorApp : Application() {
    val packManager: PackManager by lazy { PackManager(this) }
    val settings: AppSettings by lazy { AppSettings(this) }
    val speaker: Speaker by lazy { Speaker(packManager.packsDir, packManager.installedPacks) }
    val listener: Listener by lazy {
        Listener(
            packManager.packsDir,
            packManager.installedPacks,
            createEngine = { SherpaAsrEngine(it) },
            createPauseDetector = { SileroPauseDetector(it) },
        )
    }
    val mic: MicRecorder by lazy { MicRecorder() }
    val translator: Translator by lazy {
        Translator(packManager.packsDir, packManager.installedPacks, createEngine = { BergamotEngine(this, it) })
    }

    override fun onCreate() {
        super.onCreate()
        packManager.cleanUpInBackground()
    }
}
