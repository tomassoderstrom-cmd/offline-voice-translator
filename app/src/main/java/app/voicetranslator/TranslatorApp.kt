package app.voicetranslator

import android.app.Application
import app.voicetranslator.packs.PackManager

/** Holds the app-wide objects. A tiny hand-written container instead of a DI library. */
class TranslatorApp : Application() {
    val packManager: PackManager by lazy { PackManager(this) }

    override fun onCreate() {
        super.onCreate()
        packManager.cleanUpInBackground()
    }
}
