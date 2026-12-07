package app.voicetranslator.pipeline

import app.voicetranslator.packs.InstalledPacks
import java.io.File

/** The files of a streaming Zipformer model (encoder, decoder, joiner and tokens). */
data class AsrFiles(
    val lang: String,
    val encoder: File,
    val decoder: File,
    val joiner: File,
    val tokens: File,
    /** Changes whenever a different model would be loaded, so a cached engine can be reused safely. */
    val key: String,
) {
    companion object {
        const val COMPONENT = "asr"

        fun resolve(packsDir: File, installed: InstalledPacks, lang: String): AsrFiles {
            val version = installed.read().firstOrNull { it.lang == lang }?.version
                ?: throw PackUnavailableException(PackUnavailableException.Reason.PACK_NOT_INSTALLED, lang)
            val dir = File(packsDir, "$lang/$COMPONENT")
            val files = AsrFiles(
                lang = lang,
                encoder = File(dir, "encoder.onnx"),
                decoder = File(dir, "decoder.onnx"),
                joiner = File(dir, "joiner.onnx"),
                tokens = File(dir, "tokens.txt"),
                key = "$lang-v$version-$COMPONENT",
            )
            if (listOf(files.encoder, files.decoder, files.joiner, files.tokens).any { !it.isFile }) {
                throw PackUnavailableException(PackUnavailableException.Reason.PACK_OUTDATED, lang)
            }
            return files
        }
    }
}
