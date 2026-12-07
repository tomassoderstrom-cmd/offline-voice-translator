package app.voicetranslator.packs

import app.voicetranslator.packs.PackState.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class SetupDownloadTest {
    private val langs = listOf("en", "es")
    private fun en(s: Status) = PackState("en", "English", 200, false, s)
    private fun es(s: Status) = PackState("es", "Español", 300, true, s)

    @Test
    fun nothingInstalledOffersBothInOneDownload() {
        val d = setupDownload(listOf(en(Status.NotInstalled), es(Status.NotInstalled)), langs)
        assertEquals(SetupDownload.Ready(listOf("en", "es"), listOf("English", "Español"), 500, update = false), d)
    }

    @Test
    fun onlyWhatIsMissingOrOutdatedIsOffered() {
        val d = setupDownload(listOf(en(Status.Installed(false)), es(Status.Installed(updateAvailable = true))), langs)
        assertEquals(SetupDownload.Ready(listOf("es"), listOf("Español"), 300, update = true), d)
        val d2 = setupDownload(listOf(en(Status.Installed(false)), es(Status.NotInstalled)), langs)
        assertEquals(SetupDownload.Ready(listOf("es"), listOf("Español"), 300, update = false), d2)
    }

    @Test
    fun anUpdateShowsOnlyWhatWillBeDownloaded() {
        val update = es(Status.Installed(updateAvailable = true)).copy(downloadBytes = 100)
        val d = setupDownload(listOf(en(Status.Installed(false)), update), langs)
        assertEquals(SetupDownload.Ready(listOf("es"), listOf("Español"), 100, update = true), d)
    }

    @Test
    fun progressIsCombinedOverEveryPackBeingFetched() {
        val d = setupDownload(listOf(en(Status.Downloading(50, 200)), es(Status.WaitingForNetwork)), langs)
        assertEquals(SetupDownload.InProgress(done = 50, total = 500, waitingForNetwork = false), d)
        // An installed pack does not count towards the total.
        val d2 = setupDownload(listOf(en(Status.Installed(false)), es(Status.Downloading(30, 300))), langs)
        assertEquals(SetupDownload.InProgress(done = 30, total = 300, waitingForNetwork = false), d2)
    }

    @Test
    fun waitingOnlyWhenNothingIsDownloading() {
        val d = setupDownload(listOf(en(Status.WaitingForNetwork), es(Status.WaitingForNetwork)), langs)
        assertEquals(SetupDownload.InProgress(done = 0, total = 500, waitingForNetwork = true), d)
    }

    @Test
    fun aFailureIsShownOnceNothingIsRunningAndRetryFetchesEverythingStillMissing() {
        val failed = Status.Failed(PackDownloadWorker.ERROR_NETWORK, 0)
        assertEquals(
            SetupDownload.InProgress(done = 10, total = 500, waitingForNetwork = false),
            setupDownload(listOf(en(Status.Downloading(10, 200)), es(failed)), langs),
        )
        assertEquals(
            SetupDownload.Failed(listOf("en", "es"), PackDownloadWorker.ERROR_NETWORK, 0),
            setupDownload(listOf(en(Status.NotInstalled), es(failed)), langs),
        )
    }

    @Test
    fun everythingInstalledIsDone() {
        assertEquals(SetupDownload.Done, setupDownload(listOf(en(Status.Installed(false)), es(Status.Installed(false))), langs))
    }

    @Test
    fun aLanguageTheListDoesNotHaveIsUnavailable() {
        assertEquals(SetupDownload.Unavailable, setupDownload(listOf(en(Status.NotInstalled)), langs))
        assertEquals(SetupDownload.Unavailable, setupDownload(emptyList(), langs))
    }
}
