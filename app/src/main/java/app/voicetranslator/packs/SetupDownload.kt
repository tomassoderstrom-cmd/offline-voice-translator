package app.voicetranslator.packs

import app.voicetranslator.packs.PackState.Status

/**
 * The one-button download on the Conversation screen: every pack a conversation needs,
 * shown as a single download instead of one card per language.
 */
sealed interface SetupDownload {
    /** Nothing running; one press fetches [langs] (names and combined size for the button). */
    data class Ready(val langs: List<String>, val names: List<String>, val bytes: Long, val update: Boolean) : SetupDownload

    /** At least one pack is downloading or queued. Progress is over all packs being fetched. */
    data class InProgress(val done: Long, val total: Long, val waitingForNetwork: Boolean) : SetupDownload

    /** A download failed and nothing else is running; Retry fetches [langs] again. */
    data class Failed(val langs: List<String>, val kind: String, val neededBytes: Long) : SetupDownload

    data object Done : SetupDownload

    /** The language list does not have every language needed (or has not loaded). */
    data object Unavailable : SetupDownload
}

fun setupDownload(packs: List<PackState>, langs: List<String>): SetupDownload {
    val needed = langs.distinct().map { lang -> packs.firstOrNull { it.lang == lang } ?: return SetupDownload.Unavailable }
    val toFetch = needed.filter { val s = it.status; !(s is Status.Installed && !s.updateAvailable) }
    if (toFetch.isEmpty()) return SetupDownload.Done

    val running = toFetch.filter { it.status is Status.Downloading || it.status == Status.WaitingForNetwork }
    if (running.isNotEmpty()) {
        var done = 0L
        var total = 0L
        for (p in toFetch) {
            val s = p.status
            if (s is Status.Downloading) { done += s.done; total += s.total } else total += p.downloadBytes
        }
        return SetupDownload.InProgress(done, total, waitingForNetwork = running.none { it.status is Status.Downloading })
    }

    val failed = toFetch.firstNotNullOfOrNull { it.status as? Status.Failed }
    if (failed != null) return SetupDownload.Failed(toFetch.map { it.lang }, failed.kind, failed.neededBytes)

    return SetupDownload.Ready(
        langs = toFetch.map { it.lang },
        names = toFetch.map { it.name },
        bytes = toFetch.sumOf { it.downloadBytes },
        update = toFetch.all { it.status is Status.Installed },
    )
}
