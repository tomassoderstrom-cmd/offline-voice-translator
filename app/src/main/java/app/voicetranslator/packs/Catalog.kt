package app.voicetranslator.packs

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The list of downloadable language packs, read from catalog.json (format in PLAN.md). */
@Serializable
data class Catalog(
    val version: Int,
    val packs: List<PackEntry>,
) {
    fun pack(lang: String): PackEntry? = packs.firstOrNull { it.lang == lang }

    companion object {
        // ignoreUnknownKeys: an older app must still read a newer catalog that has extra fields.
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): Catalog = json.decodeFromString(serializer(), text).also { it.validate() }
    }

    private fun validate() {
        val sha256 = Regex("[0-9a-f]{64}")
        // A file name ends up as a path on disk, so it must not be able to escape the pack folder.
        val safeName = Regex("[A-Za-z0-9._-]+")
        for (pack in packs) {
            require(pack.lang.matches(Regex("[a-z]{2,3}"))) { "bad language code: ${pack.lang}" }
            for ((component, files) in pack.components) {
                require(component.matches(safeName)) { "bad component name: $component" }
                for (f in files) {
                    require(f.name.matches(safeName) && f.name != "." && f.name != "..") { "bad file name: ${f.name}" }
                    require(f.sha256.matches(sha256)) { "bad sha256 for ${f.name}" }
                    require(f.bytes > 0) { "bad size for ${f.name}" }
                    require(f.url.startsWith("https://")) { "file ${f.name} must use https" }
                }
            }
        }
    }
}

@Serializable
data class PackEntry(
    val lang: String,
    val name: String,
    val version: Int,
    /** Component name ("asr", "mt_to_en", "mt_from_en", "tts") to the files it is made of. */
    val components: Map<String, List<PackFile>>,
) {
    val totalBytes: Long get() = components.values.sumOf { files -> files.sumOf { it.bytes } }

    /** English is the translation hub (PLAN.md decision 1), so it can never be deleted. */
    val isRemovable: Boolean get() = lang != HUB_LANGUAGE
}

@Serializable
data class PackFile(
    val name: String,
    val url: String,
    val sha256: String,
    val bytes: Long,
)

const val HUB_LANGUAGE = "en"
