package app.voicetranslator.packs

/**
 * Finds the language list, trying in turn:
 * 1. each address in [urls] (the main one, then backups),
 * 2. the copy saved by the last successful load,
 * 3. the copy built into the APK.
 *
 * When copies disagree, the newest one wins ([newestCatalog]), so a backup address that is a
 * day behind, or a saved copy from an older app version, never hides a newer list.
 * Whatever wins is [save]d, so the download worker reads the same list the screen showed.
 */
class CatalogLoader(
    private val urls: List<String>,
    private val fetch: (String) -> String,
    private val readSaved: () -> String?,
    private val readBundled: () -> String?,
    private val save: (String) -> Unit,
    private val log: (String) -> Unit = {},
) {
    /** [offline] means no address could be reached and a copy on the phone is used. */
    class Result(val catalog: Catalog, val offline: Boolean)

    private class Copy(val text: String, val catalog: Catalog)

    /** The newest list available, or null if there is none at all. */
    fun load(): Result? {
        val fetched = fetchFirst()
        val saved = parse(readSaved())
        val bundled = parse(readBundled())
        val best = listOfNotNull(fetched, saved, bundled).maxByOrNull { it.catalog.freshness } ?: return null
        if (best !== saved && best.text != saved?.text) save(best.text)
        return Result(best.catalog, offline = fetched == null)
    }

    /** The newest list already on the phone, without using the network. */
    fun cached(): Catalog? = newestCatalog(parse(readSaved())?.catalog, parse(readBundled())?.catalog)

    private fun fetchFirst(): Copy? {
        for (url in urls) {
            try {
                val text = fetch(url)
                return Copy(text, Catalog.parse(text))
            } catch (e: Exception) {
                // A file that does not parse (an error page, a cut-off download) counts as down too.
                log("catalog from $url failed: ${e.message}")
            }
        }
        return null
    }

    private fun parse(text: String?): Copy? =
        text?.let { runCatching { Copy(it, Catalog.parse(it)) }.getOrNull() }
}
