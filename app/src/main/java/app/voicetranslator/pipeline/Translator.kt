package app.voicetranslator.pipeline

import android.util.Log
import app.voicetranslator.packs.InstalledPacks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Translates text between any two installed languages. Every model that has been used stays
 * loaded (about 40 MB each), so a conversation never waits for a reload when the speaker
 * changes. Runs on its own thread (CLAUDE.md rule 4).
 */
class Translator(
    private val packsDir: File,
    private val installed: InstalledPacks,
    private val createEngine: (TranslationFiles) -> TranslationEngine,
    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
    private val clock: () -> Long = System::nanoTime,
    private val log: (String) -> Unit = { Log.i("PIPE", it) },
) : TextTranslator {
    private val mutex = Mutex()
    private class Loaded(val key: String, val engine: TranslationEngine)

    /** Loaded engines by slot. The key includes the pack version, so an updated pack reloads. */
    private val engines = mutableMapOf<String, Loaded>()

    override suspend fun translate(text: String, from: String, to: String): String = mutex.withLock {
        withContext(dispatcher) {
            val t0 = clock()
            val route = TranslationFiles.route(packsDir, installed, from, to)
            val steps = route.map { engineFor(it) }
            val tLoaded = clock()
            val result = steps.fold(text) { current, engine -> dropRepeatedSentences(current, engine.translate(current)) }
            val tDone = clock()
            log("mt $from->$to chars=${text.length} steps=${steps.size} load=${ms(tLoaded - t0)}ms translate=${ms(tDone - tLoaded)}ms")
            result
        }
    }

    private fun engineFor(files: TranslationFiles): TranslationEngine {
        engines[files.slot]?.let { if (it.key == files.key) return it.engine }
        // Nothing loaded here yet, or a model from an older pack version: (re)load.
        engines.remove(files.slot)?.engine?.close()
        val t = clock()
        val engine = createEngine(files)
        engines[files.slot] = Loaded(files.key, engine)
        log("mt loaded ${files.key} in ${ms(clock() - t)}ms")
        return engine
    }

    /** Loads the models for [from] → [to] now, so the first translation is not delayed by them. */
    override suspend fun preload(from: String, to: String) = mutex.withLock {
        withContext(dispatcher) { TranslationFiles.route(packsDir, installed, from, to).forEach { engineFor(it) } }
    }

    override suspend fun keepOnly(langs: Set<String>) = mutex.withLock {
        withContext(dispatcher) {
            // A slot is "<pack language>/<component>", e.g. "es/mt_to_en".
            val gone = engines.keys.filter { it.substringBefore('/') !in langs }
            gone.forEach { engines.remove(it)?.engine?.close() }
            if (gone.isNotEmpty()) log("mt freed $gone")
        }
    }

    /** Frees every loaded model, e.g. after a pack is deleted. */
    suspend fun unloadAll() = mutex.withLock {
        withContext(dispatcher) {
            engines.values.forEach { it.engine.close() }
            engines.clear()
        }
    }

    private fun ms(nanos: Long) = nanos / 1_000_000
}
