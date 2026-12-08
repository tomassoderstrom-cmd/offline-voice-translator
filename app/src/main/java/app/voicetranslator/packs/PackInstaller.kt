package app.voicetranslator.packs

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class NotEnoughStorageException(val neededBytes: Long, val freeBytes: Long) :
    IOException("Not enough storage: need $neededBytes bytes, $freeBytes free")

class ChecksumMismatchException(fileName: String) : IOException("Checksum mismatch for $fileName")

class InstallStoppedException : IOException("Install stopped")

/**
 * Downloads, checks and installs language packs into `packsDir/<lang>/<component>/<file>`.
 *
 * Layout under [packsDir]:
 * - `.staging/<lang>-v<version>/` files being downloaded. Kept between runs so a download
 *   can resume after the app or phone restarts.
 * - `<lang>/` an installed pack, only once it is listed in installed.json.
 * - `.trash/` folders on their way out, emptied by [cleanUp].
 *
 * A pack only appears in `<lang>/` through one folder rename after every file has passed its
 * sha256 check, so there is never a half-installed pack (CLAUDE.md rule 3).
 */
class PackInstaller(
    private val packsDir: File,
    private val installed: InstalledPacks,
    private val downloader: Downloader,
    private val freeBytes: () -> Long = { packsDir.apply { mkdirs() }.usableSpace },
    private val log: (String) -> Unit = {},
) {
    private val stagingRoot = File(packsDir, ".staging")
    private val trashRoot = File(packsDir, ".trash")
    private val lock = Any()

    /**
     * Installs [pack], resuming any earlier partial download.
     * [onProgress] receives (bytes done, total bytes). [isStopped] is polled while downloading.
     */
    fun install(
        pack: PackEntry,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        isStopped: () -> Boolean = { false },
    ) {
        val staging = File(stagingRoot, "${pack.lang}-v${pack.version}")
        // Partial downloads of an older catalog version of this pack can never be finished.
        stagingRoot.listFiles()
            ?.filter { it.name.startsWith("${pack.lang}-v") && it != staging }
            ?.forEach { it.deleteRecursively() }

        val files = pack.components.flatMap { (component, list) -> list.map { File(staging, component) to it } }
        fun unpackedMarker(dir: File, f: PackFile) = File(dir, ".${f.name}.unpacked")
        fun doneBytes() = files.sumOf { (dir, f) ->
            val target = File(dir, f.name)
            when {
                f.unzip && unpackedMarker(dir, f).exists() -> f.bytes
                target.exists() -> target.length()
                else -> File(dir, f.name + ".part").length()
            }
        }

        // An update usually changes one component; the others are copied from the installed
        // version instead of downloaded again (they passed their sha256 check when installed).
        val reusable = reusableComponents(pack, staging)
        val reuseBytes = reusable.keys.sumOf { pack.components.getValue(it).sumOf { f -> f.bytes } }

        val total = pack.totalBytes
        val remaining = total - doneBytes() - reuseBytes
        // Room for new and copied files plus a margin, so the phone is not filled to the last byte.
        val needed = remaining + reuseBytes + STORAGE_MARGIN
        val free = freeBytes()
        if (free < needed) throw NotEnoughStorageException(needed, free)

        for ((component, from) in reusable) {
            // Copy then rename, so an interrupted copy is never mistaken for a finished one.
            val tmp = File(staging, "$component.copying").apply { deleteRecursively() }
            from.copyRecursively(tmp)
            File(staging, component).deleteRecursively()
            if (!tmp.renameTo(File(staging, component))) throw IOException("could not copy $component")
        }

        var reported = doneBytes()
        onProgress(reported, total)
        for ((dir, f) in files) {
            dir.mkdirs()
            val target = File(dir, f.name)
            val marker = unpackedMarker(dir, f)
            if (f.unzip && marker.exists()) continue // unpacked on an earlier run
            // A target of the right size was checked before it was renamed, so it is not fetched again.
            if (!(target.exists() && target.length() == f.bytes)) {
                target.delete()
                val part = File(dir, f.name + ".part")
                downloadVerified(f, part, isStopped) { delta ->
                    reported += delta
                    onProgress(reported, total)
                }
                if (!part.renameTo(target)) throw IOException("could not rename ${part.name}")
            }
            if (f.unzip) {
                // If this is interrupted, the zip is still there and is unpacked again next time.
                unzip(target, dir)
                marker.createNewFile()
                target.delete()
            }
        }

        pack.writeTo(staging)

        // Locked: cleanUp() must not see the moved folder before installed.json lists it.
        synchronized(lock) {
            val finalDir = File(packsDir, pack.lang)
            if (finalDir.exists()) moveToTrash(finalDir) // an older version being updated
            if (!staging.renameTo(finalDir)) throw IOException("could not move ${pack.lang} into place")
            installed.put(InstalledPacks.Entry(pack.lang, pack.version))
            cleanUp()
        }
    }

    /**
     * Components of [pack] not yet in [staging] whose files (names, checksums, sizes) are already
     * on the phone, with the folder to copy them from. The installed version of the pack is
     * looked at first, then every other installed pack: when Swedish moved its recognizer into
     * the shared Parakeet model, the model was copied from the Swedish pack, not downloaded again.
     * Each installed `pack.json` says what is there.
     */
    private fun reusableComponents(pack: PackEntry, staging: File): Map<String, File> {
        val listed = installed.read().map { it.lang }
        val sources = (listOf(pack.lang) + listed).distinct().filter { it in listed }
            .mapNotNull { lang -> PackEntry.readFrom(File(packsDir, lang))?.let { lang to it } }
        val out = mutableMapOf<String, File>()
        for ((component, files) in pack.components) {
            if (File(staging, component).exists()) continue
            out[component] = sources.firstNotNullOfOrNull { (lang, entry) ->
                entry.components.entries.firstOrNull { (name, have) ->
                    sameFiles(have, files) == true && File(packsDir, "$lang/$name").isDirectory
                }?.let { File(packsDir, "$lang/${it.key}") }
            } ?: continue
        }
        return out
    }

    /** Removes an installed pack and frees its storage. English cannot be removed. */
    fun delete(lang: String) = synchronized(lock) {
        require(lang != HUB_LANGUAGE) { "English is the hub language and cannot be deleted" }
        // Unlist first: if the app dies halfway, the folder is then only an unlisted leftover.
        installed.remove(lang)
        File(packsDir, lang).takeIf { it.exists() }?.let(::moveToTrash)
        discardStaging(lang)
        cleanUp()
    }

    /** Throws away a partial download, for example when the user cancels it. */
    fun discardStaging(lang: String) {
        stagingRoot.listFiles()?.filter { it.name.startsWith("$lang-v") }?.forEach { it.deleteRecursively() }
    }

    /** Empties the trash and removes pack folders that installed.json does not list. */
    fun cleanUp() = synchronized(lock) {
        trashRoot.deleteRecursively()
        val listed = installed.read().map { it.lang }.toSet()
        packsDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name !in listed }
            ?.forEach { it.deleteRecursively() }
    }

    private fun moveToTrash(dir: File) {
        trashRoot.mkdirs()
        val dest = File(trashRoot, "${dir.name}-${System.nanoTime()}")
        if (!dir.renameTo(dest)) dir.deleteRecursively()
    }

    /** Unpacks [zip] into [dir], refusing any entry that would land outside [dir] ("zip slip"). */
    private fun unzip(zip: File, dir: File) {
        val root = dir.canonicalFile
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                val out = File(root, entry.name).canonicalFile
                if (!out.path.startsWith(root.path + File.separator)) {
                    throw IOException("zip entry ${entry.name} points outside the pack")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { input.copyTo(it) }
                }
            }
        }
    }

    /**
     * Downloads [f] into [part] and checks its sha256, trying each of its sources in turn
     * (the main link, then the mirrors). A source that is down or cut off moves on to the next,
     * which continues the partial file. A source that serves the wrong bytes has its file thrown
     * away. If no source works, the last error is thrown; the worker retries the pack later.
     */
    private fun downloadVerified(f: PackFile, part: File, isStopped: () -> Boolean, onBytes: (Long) -> Unit) {
        var lastError: IOException? = null
        for ((i, source) in f.sources.withIndex()) {
            if (i > 0) log("${f.name}: trying backup source $i of ${f.sources.size - 1} after: ${lastError?.message}")
            try {
                download(f, source, part, isStopped, onBytes)
                if (sha256(part) == f.sha256) return
                lastError = ChecksumMismatchException(f.name)
                onBytes(-part.length())
                part.delete()
            } catch (e: InstallStoppedException) {
                throw e
            } catch (e: IOException) {
                lastError = e
            }
        }
        throw lastError ?: IOException("${f.name} has no download source")
    }

    private fun download(f: PackFile, url: String, part: File, isStopped: () -> Boolean, onBytes: (Long) -> Unit) {
        var offset = part.length()
        if (offset >= f.bytes) {
            // Already full length but not yet checked (or too long): start over to be safe.
            onBytes(-offset)
            part.delete()
            offset = 0
        }
        downloader.open(url, offset).use { dl ->
            if (dl.startsAt != offset) {
                // The server did not resume, so the file starts over from byte 0.
                onBytes(-offset)
                offset = 0
            }
            FileOutputStream(part, offset > 0).use { out ->
                val buf = ByteArray(64 * 1024)
                var written = offset
                while (true) {
                    if (isStopped()) throw InstallStoppedException()
                    val n = dl.stream.read(buf)
                    if (n < 0) break
                    written += n
                    if (written > f.bytes) throw IOException("${f.name} is larger than the catalog says")
                    out.write(buf, 0, n)
                    onBytes(n.toLong())
                }
                if (written != f.bytes) throw IOException("${f.name} ended early ($written of ${f.bytes} bytes)")
            }
        }
    }

    companion object {
        const val STORAGE_MARGIN = 50L * 1024 * 1024

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
