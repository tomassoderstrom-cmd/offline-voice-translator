package app.voicetranslator.packs

import app.voicetranslator.packs.PackState.Status
import java.util.Locale

/*
 * Which packs the language pickers offer. Either person can speak any installed language,
 * English included; translations between two other languages go through English (PLAN.md
 * decision 1), which is why the English pack is always installed.
 */

/** Languages either person can speak right now: every installed one. */
fun installedChoices(packs: List<PackState>): List<PackState> =
    packs.filter { it.status is Status.Installed }

/** Languages the Add language list offers: not installed and not already downloading. */
fun addableChoices(packs: List<PackState>): List<PackState> =
    packs.filter { it.status == Status.NotInstalled || it.status is Status.Failed }

/** What the Languages screen lists: packs on the phone or on their way. */
fun managedPacks(packs: List<PackState>): List<PackState> =
    packs.filter { it.status != Status.NotInstalled }

/**
 * [lang]'s name in [inLang] ("de" in "en" is "German"; by default its own name, "Deutsch").
 * Java's locale data knows every language, so no table has to grow with the catalog.
 * [capitalized] false keeps the language's own casing, for use inside a sentence ("en alemán").
 */
fun languageName(lang: String, inLang: String = lang, capitalized: Boolean = true): String {
    val locale = Locale.forLanguageTag(inLang)
    val name = Locale.forLanguageTag(lang).getDisplayLanguage(locale)
    if (name.isBlank() || name == lang) return lang
    return if (capitalized) name.replaceFirstChar { it.titlecase(locale) } else name
}
