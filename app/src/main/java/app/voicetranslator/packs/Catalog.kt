package app.voicetranslator.packs

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** The list of downloadable language packs, read from catalog.json (format in PLAN.md). */
@Serializable
data class Catalog(
    val version: Int,
    val packs: List<PackEntry>,
) {
    fun pack(lang: String): PackEntry? = packs.firstOrNull { it.lang == lang }

    /**
     * How up to date this catalog is. [version] is the file format and does not change, but
     * pack versions only go up and packs are only added, so a newer catalog has a larger sum.
     */
    val freshness: Int get() = packs.sumOf { it.version }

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
                    require(f.sources.all { it.startsWith("https://") }) { "file ${f.name} must use https" }
                }
            }
            for (v in pack.voices) {
                require(v.gender in Gender.entries.map { it.id }) { "bad gender: ${v.gender}" }
                require(pack.components[v.component].orEmpty().any { it.name == v.model }) {
                    "voice ${v.component}/${v.model} is not a file in pack ${pack.lang}"
                }
                require(v.speaker >= 0) { "bad speaker id ${v.speaker}" }
            }
        }
    }
}

/** The most up-to-date of [candidates] (see [Catalog.freshness]); on a tie, the first one. */
fun newestCatalog(vararg candidates: Catalog?): Catalog? = candidates.filterNotNull().maxByOrNull { it.freshness }

enum class Gender(val id: String) { FEMALE("female"), MALE("male") }

/**
 * One speaking voice in a pack. [speaker] picks the voice inside a multi-speaker model
 * (Spanish `sharvard` holds both a male and a female voice in one file).
 */
@Serializable
data class Voice(
    val gender: String,
    val component: String,
    val model: String,
    val speaker: Int = 0,
) {
    /** Path of the model file relative to the pack folder. */
    val modelPath: String get() = "$component/$model"
}

@Serializable
data class PackEntry(
    val lang: String,
    val name: String,
    val version: Int,
    /** Component name ("asr", "mt_to_en", "mt_from_en", "tts") to the files it is made of. */
    val components: Map<String, List<PackFile>>,
    /** Speaking voices, one per gender. Empty in catalogs older than voice choice. */
    val voices: List<Voice> = emptyList(),
    /**
     * What kind of speech model the `asr` component is: [STREAMING] (Kroko, words appear while
     * the person speaks) or [PER_SENTENCE] (Parakeet, run once after each pause; used where no
     * streaming model exists, see docs/models.md). Missing in older catalogs, which were all streaming.
     */
    val recognizer: String = STREAMING,
) {
    val totalBytes: Long get() = components.values.sumOf { files -> files.sumOf { it.bytes } }

    fun voice(gender: Gender): Voice? = voices.firstOrNull { it.gender == gender.id }

    /**
     * Bytes to download to get from [installed] (the version on the phone, or null) to this one.
     * Components whose files are unchanged are copied instead (see PackInstaller), so an update
     * that adds one model only downloads that model.
     */
    fun downloadBytesFrom(installed: PackEntry?): Long = components
        .filter { (component, files) -> sameFiles(installed?.components?.get(component), files) != true }
        .values.sumOf { files -> files.sumOf { it.bytes } }

    /** Saves this description as `pack.json` inside an (installing) pack folder. */
    fun writeTo(packDir: File) {
        File(packDir, PACK_FILE).writeText(json.encodeToString(serializer(), this))
    }

    companion object {
        const val STREAMING = "streaming"
        const val PER_SENTENCE = "per_sentence"
        private const val PACK_FILE = "pack.json"
        private val json = Json { ignoreUnknownKeys = true }

        /** Reads the `pack.json` an installed pack was saved with, or null if it has none. */
        fun readFrom(packDir: File): PackEntry? =
            runCatching { json.decodeFromString(serializer(), File(packDir, PACK_FILE).readText()) }.getOrNull()
    }

    /** English is the translation hub (PLAN.md decision 1), so it can never be deleted. */
    val isRemovable: Boolean get() = lang != HUB_LANGUAGE
}

@Serializable
data class PackFile(
    val name: String,
    val url: String,
    val sha256: String,
    val bytes: Long,
    /** A zip archive to unpack into its component folder after the checksum passes. */
    val unzip: Boolean = false,
    /**
     * Backup copies of the same file, tried in order when [url] fails or serves something else.
     * The sha256 check applies to every copy, so a mirror cannot deliver a different file.
     */
    val mirrors: List<String> = emptyList(),
) {
    /** Where to download from: the main link first, then the mirrors. */
    val sources: List<String> get() = listOf(url) + mirrors
}

const val HUB_LANGUAGE = "en"

/**
 * True if two versions of a component hold the same files (name, checksum, size, unpacking).
 * The URL is not compared: it may change (a new mirror) without the file changing.
 */
fun sameFiles(a: List<PackFile>?, b: List<PackFile>?): Boolean? {
    if (a == null || b == null) return null
    fun content(files: List<PackFile>) = files.map { listOf(it.name, it.sha256, it.bytes, it.unzip) }.toSet()
    return content(a) == content(b)
}
