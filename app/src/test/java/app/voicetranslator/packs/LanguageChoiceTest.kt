package app.voicetranslator.packs

import app.voicetranslator.packs.PackState.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageChoiceTest {
    private fun pack(lang: String, status: Status) = PackState(lang, lang.uppercase(), 100, lang != "en", status)

    private val packs = listOf(
        pack("en", Status.Installed(false)),
        pack("es", Status.Installed(updateAvailable = true)),
        pack("de", Status.NotInstalled),
        pack("fr", Status.Downloading(10, 100)),
        pack("it", Status.Failed(PackDownloadWorker.ERROR_NETWORK, 0)),
    )

    @Test
    fun theOtherPersonCanSpeakAnyInstalledLanguageButEnglish() {
        // English is the owner's side; an outdated pack still counts (the conversation offers the update).
        assertEquals(listOf("es"), installedChoices(packs).map { it.lang })
    }

    @Test
    fun addingOffersWhatIsNeitherInstalledNorOnItsWay() {
        // A failed download is offered again; one still downloading is not.
        assertEquals(listOf("de", "it"), addableChoices(packs).map { it.lang })
    }

    @Test
    fun theLanguagesListShowsWhatIsOnThePhoneOrOnItsWay() {
        assertEquals(listOf("en", "es", "fr", "it"), managedPacks(packs).map { it.lang })
    }

    @Test
    fun languagesAreNamedInTheirOwnLanguageOrInAnother() {
        assertEquals("Deutsch", languageName("de"))
        assertEquals("Français", languageName("fr"))
        assertEquals("German", languageName("de", "en"))
        assertEquals("Alemán", languageName("de", "es"))
    }
}
