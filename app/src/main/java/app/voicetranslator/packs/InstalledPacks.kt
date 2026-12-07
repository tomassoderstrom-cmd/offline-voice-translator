package app.voicetranslator.packs

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Which packs are installed, stored in `packs/installed.json`.
 *
 * This file is the source of truth: a pack folder only counts once it is listed here, and the
 * list is only written after the folder is complete. Writes go to a temp file that is then
 * renamed, so a crash mid-write leaves the previous version, never a half-written file.
 */
class InstalledPacks(private val packsDir: File) {

    @Serializable
    data class Entry(val lang: String, val version: Int)

    @Serializable
    private data class Stored(val packs: List<Entry> = emptyList())

    private val file = File(packsDir, "installed.json")
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun read(): List<Entry> {
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString(Stored.serializer(), file.readText()).packs }
            .getOrDefault(emptyList())
            // A listed pack whose folder is gone (for example deleted by hand) is not installed.
            .filter { File(packsDir, it.lang).isDirectory }
    }

    @Synchronized
    fun put(entry: Entry) = write(read().filter { it.lang != entry.lang } + entry)

    @Synchronized
    fun remove(lang: String) = write(read().filter { it.lang != lang })

    private fun write(entries: List<Entry>) {
        packsDir.mkdirs()
        val tmp = File(packsDir, "installed.json.tmp")
        tmp.writeText(json.encodeToString(Stored.serializer(), Stored(entries.sortedBy { it.lang })))
        if (!tmp.renameTo(file)) {
            // On some file systems rename does not replace an existing file.
            file.delete()
            check(tmp.renameTo(file)) { "could not write installed.json" }
        }
    }
}
