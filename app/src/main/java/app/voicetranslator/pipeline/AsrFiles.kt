package app.voicetranslator.pipeline

import app.voicetranslator.packs.InstalledPacks
import app.voicetranslator.packs.PackEntry
import java.io.File

/**
 * The files of one language's speech model: encoder, decoder, joiner and tokens. Either a
 * streaming Zipformer (Kroko) or, when [perSentence], a Parakeet model that runs once per
 * sentence (languages with no streaming model, such as Swedish; see docs/models.md).
 */
data class AsrFiles(
    val lang: String,
    val encoder: File,
    val decoder: File,
    val joiner: File,
    val tokens: File,
    /** Changes whenever a different model would be loaded, so a cached engine can be reused safely. */
    val key: String,
    val perSentence: Boolean = false,
) {
    companion object {
        const val COMPONENT = "asr"

        fun resolve(packsDir: File, installed: InstalledPacks, lang: String): AsrFiles {
            val version = installed.read().firstOrNull { it.lang == lang }?.version
                ?: throw PackUnavailableException(PackUnavailableException.Reason.PACK_NOT_INSTALLED, lang)
            // pack.json tells the kind of model; packs installed before it existed are all streaming.
            val recognizer = PackEntry.readFrom(File(packsDir, lang))?.recognizer ?: PackEntry.STREAMING
            // A kind this app does not know (a newer catalog): the app must be updated first.
            val suffix = when (recognizer) {
                PackEntry.STREAMING -> ".onnx"
                PackEntry.PER_SENTENCE -> ".int8.onnx"
                else -> throw PackUnavailableException(PackUnavailableException.Reason.PACK_OUTDATED, lang)
            }
            val dir = File(packsDir, "$lang/$COMPONENT")
            val files = AsrFiles(
                lang = lang,
                encoder = File(dir, "encoder$suffix"),
                decoder = File(dir, "decoder$suffix"),
                joiner = File(dir, "joiner$suffix"),
                tokens = File(dir, "tokens.txt"),
                key = "$lang-v$version-$COMPONENT",
                perSentence = recognizer == PackEntry.PER_SENTENCE,
            )
            if (listOf(files.encoder, files.decoder, files.joiner, files.tokens).any { !it.isFile }) {
                throw PackUnavailableException(PackUnavailableException.Reason.PACK_OUTDATED, lang)
            }
            return files
        }
    }
}
