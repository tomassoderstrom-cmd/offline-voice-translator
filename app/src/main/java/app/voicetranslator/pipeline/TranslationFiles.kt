package app.voicetranslator.pipeline

import app.voicetranslator.packs.HUB_LANGUAGE
import app.voicetranslator.packs.InstalledPacks
import java.io.File

/** The three files of one Bergamot model, which translates in one direction only. */
data class TranslationFiles(
    val from: String,
    val to: String,
    val model: File,
    val vocab: File,
    val shortlist: File,
    /** Where the model lives, e.g. "es/mt_to_en". At most one engine per slot is kept loaded. */
    val slot: String,
    /** Changes whenever a different model would be loaded, so a cached engine can be reused safely. */
    val key: String,
) {
    companion object {
        const val TO_HUB = "mt_to_en"
        const val FROM_HUB = "mt_from_en"

        /**
         * The models needed to translate [from] → [to]. Models only exist to and from English, so
         * Spanish → English is one step, and a future French → Spanish would be two (fr→en, en→es).
         * Same language in and out needs no model at all.
         */
        fun route(packsDir: File, installed: InstalledPacks, from: String, to: String): List<TranslationFiles> {
            if (from == to) return emptyList()
            val versions = installed.read().associate { it.lang to it.version }
            for (lang in setOf(from, to)) {
                if (lang !in versions) throw PackUnavailableException(PackUnavailableException.Reason.PACK_NOT_INSTALLED, lang)
            }
            return buildList {
                // The models live in the non-English pack: es/mt_to_en and es/mt_from_en.
                if (from != HUB_LANGUAGE) add(resolve(packsDir, versions.getValue(from), from, HUB_LANGUAGE, from, TO_HUB))
                if (to != HUB_LANGUAGE) add(resolve(packsDir, versions.getValue(to), HUB_LANGUAGE, to, to, FROM_HUB))
            }
        }

        private fun resolve(packsDir: File, version: Int, from: String, to: String, packLang: String, component: String): TranslationFiles {
            val dir = File(packsDir, "$packLang/$component")
            // Mozilla names files after the pair, e.g. model.esen.intgemm.alphas.bin.
            fun find(prefix: String, suffix: String) = dir.listFiles()
                ?.singleOrNull { it.name.startsWith(prefix) && it.name.endsWith(suffix) }
                ?: throw PackUnavailableException(PackUnavailableException.Reason.PACK_OUTDATED, packLang)
            return TranslationFiles(
                from = from,
                to = to,
                model = find("model.", ".bin"),
                vocab = find("vocab.", ".spm"),
                shortlist = find("lex.", ".bin"),
                slot = "$packLang/$component",
                key = "$packLang-v$version-$component",
            )
        }
    }
}
