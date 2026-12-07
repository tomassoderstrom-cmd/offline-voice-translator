package app.voicetranslator

import android.annotation.SuppressLint
import android.app.Application
import app.voicetranslator.pipeline.ConversationPipeline
import app.voicetranslator.pipeline.Side
import kotlinx.coroutines.MainScope
import app.voicetranslator.packs.HUB_LANGUAGE
import app.voicetranslator.packs.PackManager
import app.voicetranslator.audio.MicRecorder
import app.voicetranslator.pipeline.BergamotEngine
import app.voicetranslator.pipeline.Listener
import app.voicetranslator.pipeline.SentenceAsrEngine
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
            createEngine = { if (it.perSentence) SentenceAsrEngine(it) else SherpaAsrEngine(it) },
            // Read for each new turn, so a change in Settings applies from the next sentence.
            createPauseDetector = { SileroPauseDetector(it, settings.pauseSeconds.value) },
        )
    }
    val mic: MicRecorder by lazy { MicRecorder() }
    val translator: Translator by lazy {
        Translator(packManager.packsDir, packManager.installedPacks, createEngine = { BergamotEngine(this, it) })
    }

    /**
     * The conversation lives here rather than in the screen, so turning the phone does not end it.
     * Its coroutines run on the main thread only to update state; the engines use their own threads.
     */
    @get:SuppressLint("MissingPermission") // the screen asks for the mic before starting
    val conversation: ConversationPipeline by lazy {
        ConversationPipeline(
            languages = mapOf(Side.NEAR to HUB_LANGUAGE, Side.FAR to settings.otherLanguage.value),
            input = listener,
            translator = translator,
            output = speaker,
            audioSource = { mic.frames() },
            gender = { settings.voiceGender.value },
            speed = { settings.speechSpeed.value },
            pauseSeconds = { settings.pauseSeconds.value },
            autoDetect = { settings.autoDetect.value },
            silenceTimeoutSeconds = { settings.micTimeoutSeconds.value },
            scope = MainScope(),
        )
    }

    /** Saves the other person's language and switches the conversation to it. */
    fun chooseOtherLanguage(lang: String) {
        settings.setOtherLanguage(lang)
        conversation.setLanguage(Side.FAR, lang)
    }

    override fun onCreate() {
        super.onCreate()
        packManager.cleanUpInBackground()
    }
}
