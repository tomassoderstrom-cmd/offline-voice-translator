package app.voicetranslator.pipeline

/** Translates text in one direction (for example Spanish to English). Calls block. */
interface TranslationEngine : AutoCloseable {
    fun translate(text: String): String
}
