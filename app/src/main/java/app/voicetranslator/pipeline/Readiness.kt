package app.voicetranslator.pipeline

import app.voicetranslator.packs.Gender
import app.voicetranslator.packs.HUB_LANGUAGE
import app.voicetranslator.packs.InstalledPacks
import java.io.File

/**
 * Checks that every file a conversation between [langs] needs is installed: speech
 * recognition, the pause detector, translation both ways and the voice. Only looks for files,
 * so it is fast and works offline. Returns the first problem, or null if all is ready.
 *
 * The Conversation screen runs this before showing the Speak buttons, so a new user is told to
 * install a language instead of finding out after tapping.
 */
fun findMissingPack(
    packsDir: File,
    installed: InstalledPacks,
    langs: List<String>,
    /** The voices in use (each person's); a language with one voice uses it for both. */
    genders: Collection<Gender>,
    /** Automatic language detection is on, so its model (English pack, M7) is needed too. */
    detection: Boolean = false,
): PackUnavailableException? =
    try {
        SileroPauseDetector.modelFile(packsDir, installed)
        if (detection && WhisperLanguageDetector.modelDir(packsDir, installed) == null) {
            throw PackUnavailableException(PackUnavailableException.Reason.PACK_OUTDATED, HUB_LANGUAGE)
        }
        for (lang in langs) {
            // A language whose speaker types has no recognizer to check.
            if (AsrFiles.canHear(packsDir, lang)) AsrFiles.resolve(packsDir, installed, lang)
            for (gender in genders) VoiceFiles.resolve(packsDir, installed, lang, gender)
        }
        for (from in langs) for (to in langs) if (from != to) TranslationFiles.route(packsDir, installed, from, to)
        null
    } catch (e: PackUnavailableException) {
        e
    }
