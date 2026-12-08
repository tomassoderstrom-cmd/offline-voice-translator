package app.voicetranslator

import android.annotation.SuppressLint
import android.app.Application
import app.voicetranslator.pipeline.ConversationPipeline
import app.voicetranslator.pipeline.Side
import kotlinx.coroutines.MainScope
import app.voicetranslator.packs.PackManager
import app.voicetranslator.audio.MicRecorder
import app.voicetranslator.pipeline.AsrFiles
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
            languages = mapOf(Side.NEAR to settings.myLanguage.value, Side.FAR to settings.otherLanguage.value),
            input = listener,
            translator = translator,
            output = speaker,
            audioSource = { mic.frames() },
            gender = { side -> if (side == Side.NEAR) settings.myVoice.value else settings.otherVoice.value },
            speed = { settings.speechSpeed.value },
            pauseSeconds = { settings.pauseSeconds.value },
            autoDetect = { settings.autoDetect.value },
            canHear = { AsrFiles.canHear(packManager.packsDir, it) },
            silenceTimeoutSeconds = { settings.micTimeoutSeconds.value },
            scope = MainScope(),
        )
    }

    /**
     * Saves [side]'s new language and switches the conversation to it. Choosing the language the
     * other side already speaks swaps the two, since both people can't speak the same language.
     */
    fun chooseLanguage(side: Side, lang: String) {
        val now = conversation.languages.value
        val pair = if (now.getValue(side.other) == lang) mapOf(side to lang, side.other to now.getValue(side)) else now + (side to lang)
        if (pair == now) return
        settings.setLanguages(pair.getValue(Side.NEAR), pair.getValue(Side.FAR))
        conversation.setLanguages(pair)
    }

    /** The two people trade languages, e.g. when the phone is passed to the other person. */
    fun swapLanguages() = chooseLanguage(Side.NEAR, conversation.lang(Side.FAR))

    override fun onCreate() {
        super.onCreate()
        packManager.cleanUpInBackground()
    }
}
