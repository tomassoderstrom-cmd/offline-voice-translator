package app.voicetranslator.packs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CatalogLoaderTest {
    private val hash = "a".repeat(64)

    /** A catalog whose English pack has version [v], so the newest is easy to tell apart. */
    private fun catalog(v: Int) = """
        {"version": 1, "packs": [{"lang": "en", "name": "English", "version": $v, "components": {
          "asr": [{"name": "tokens.txt", "url": "https://x/t", "sha256": "$hash", "bytes": 5}]}}]}
    """.trimIndent()

    private val urls = listOf("https://main/catalog.json", "https://backup/catalog.json")
    private val served = mutableMapOf<String, String>()
    private val asked = mutableListOf<String>()
    private var saved: String? = null
    private var bundled: String? = null
    private val written = mutableListOf<String>()

    private fun loader() = CatalogLoader(
        urls = urls,
        fetch = { url -> asked += url; served[url] ?: throw IOException("HTTP 503") },
        readSaved = { saved },
        readBundled = { bundled },
        save = { written += it },
    )

    private fun CatalogLoader.Result?.enVersion() = this!!.catalog.pack("en")!!.version

    @Test
    fun usesTheMainAddressAndSavesWhatItGot() {
        served[urls[0]] = catalog(2)
        served[urls[1]] = catalog(2)
        val r = loader().load()
        assertEquals(2, r.enVersion())
        assertFalse(r!!.offline)
        assertEquals(listOf(urls[0]), asked) // the backup is not asked when the main address works
        assertEquals(listOf(catalog(2)), written)
    }

    @Test
    fun usesTheBackupAddressWhenTheMainOneIsDown() {
        served[urls[1]] = catalog(2)
        val r = loader().load()
        assertEquals(2, r.enVersion())
        assertFalse(r!!.offline)
        assertEquals(urls, asked)
    }

    @Test
    fun aBrokenFileCountsAsDownAndTheBackupIsTried() {
        served[urls[0]] = "<html>Service unavailable</html>"
        served[urls[1]] = catalog(2)
        assertEquals(2, loader().load().enVersion())
    }

    @Test
    fun withNoAddressReachableTheSavedCopyIsUsed() {
        saved = catalog(2)
        bundled = catalog(1)
        val r = loader().load()
        assertEquals(2, r.enVersion())
        assertTrue(r!!.offline)
        assertTrue(written.isEmpty())
    }

    @Test
    fun aFreshInstallWithNoNetworkUsesTheCopyBuiltIntoTheApp() {
        bundled = catalog(1)
        val r = loader().load()
        assertEquals(1, r.enVersion())
        assertTrue(r!!.offline)
        // Saved, so the download worker finds the same list the screen showed.
        assertEquals(listOf(catalog(1)), written)
    }

    @Test
    fun theBuiltInCopyWinsOverAnOlderSavedOne() {
        saved = catalog(1) // saved by an older version of the app
        bundled = catalog(3)
        assertEquals(3, loader().load().enVersion())
        assertEquals(listOf(catalog(3)), written)
    }

    @Test
    fun aDownloadedCopyThatIsBehindDoesNotReplaceANewerOne() {
        // e.g. the backup CDN still serving yesterday's file.
        served[urls[1]] = catalog(2)
        saved = catalog(3)
        val r = loader().load()
        assertEquals(3, r.enVersion())
        assertFalse(r!!.offline)
        assertTrue(written.isEmpty())
    }

    @Test
    fun aDamagedSavedCopyIsIgnored() {
        saved = "{ half a file"
        bundled = catalog(1)
        assertEquals(1, loader().load().enVersion())
    }

    @Test
    fun nothingAtAllGivesNull() {
        assertNull(loader().load())
    }

    @Test
    fun cachedPrefersTheNewestCopyOnTheDevice() {
        saved = catalog(2)
        bundled = catalog(1)
        assertEquals(2, loader().cached()!!.pack("en")!!.version)
        saved = null
        assertEquals(1, loader().cached()!!.pack("en")!!.version)
        assertTrue(asked.isEmpty()) // never touches the network
    }
}
