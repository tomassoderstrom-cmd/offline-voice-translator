package app.voicetranslator.pipeline

/** A pipeline stage needs files from a language pack that is missing or too old. */
class PackUnavailableException(val reason: Reason, val lang: String) :
    Exception("pack unavailable: $reason ($lang)") {
    enum class Reason { PACK_NOT_INSTALLED, PACK_OUTDATED }
}
