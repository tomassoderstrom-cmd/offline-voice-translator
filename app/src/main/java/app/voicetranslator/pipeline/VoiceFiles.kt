package app.voicetranslator.pipeline

import app.voicetranslator.packs.Gender
import app.voicetranslator.packs.HUB_LANGUAGE
import app.voicetranslator.packs.InstalledPacks
import app.voicetranslator.packs.PackEntry
import java.io.File

class VoiceUnavailableException(val reason: Reason, val lang: String) :
    Exception("voice unavailable: $reason ($lang)") {
    enum class Reason { PACK_NOT_INSTALLED, PACK_OUTDATED }
}

/** Everything a Piper voice needs on disk, for one language and gender. */
data class VoiceFiles(
    val lang: String,
    val model: File,
    val tokens: File,
    /** Picks the voice inside a multi-speaker model (Spanish sharvard: 0 male, 1 female). */
    val speaker: Int,
    /** espeak-ng pronunciation data, shared by every voice and kept in the English pack. */
    val espeakData: File,
    /** Changes whenever a different model would be loaded, so a cached engine can be reused safely. */
    val key: String,
) {
    companion object {
        fun resolve(packsDir: File, installed: InstalledPacks, lang: String, gender: Gender): VoiceFiles {
            val versions = installed.read().associate { it.lang to it.version }
            // The pack the voice comes from, and the English pack for the espeak data.
            for (needed in setOf(lang, HUB_LANGUAGE)) {
                if (needed !in versions) throw VoiceUnavailableException(VoiceUnavailableException.Reason.PACK_NOT_INSTALLED, needed)
            }
            val packDir = File(packsDir, lang)
            val pack = PackEntry.readFrom(packDir)
            val voice = pack?.voice(gender)
            val espeak = File(packsDir, "$HUB_LANGUAGE/espeak/espeak-ng-data")
            // Packs installed before voice choice (no voices list, no espeak data) need an update.
            if (voice == null) throw VoiceUnavailableException(VoiceUnavailableException.Reason.PACK_OUTDATED, lang)
            if (!espeak.isDirectory) throw VoiceUnavailableException(VoiceUnavailableException.Reason.PACK_OUTDATED, HUB_LANGUAGE)
            return VoiceFiles(
                lang = lang,
                model = File(packDir, voice.modelPath),
                tokens = File(packDir, "${voice.component}/tokens.txt"),
                speaker = voice.speaker,
                espeakData = espeak,
                key = "$lang-v${versions.getValue(lang)}-${voice.modelPath}",
            )
        }
    }
}
