package app.voicetranslator.pipeline

import android.content.Context
import com.duckduckgo.translatekit.ModelSpec
import com.duckduckgo.translatekit.TranslateKit

/** Mozilla's Bergamot translator, through the prebuilt translate-kit library (docs/models.md). */
class BergamotEngine(context: Context, files: TranslationFiles) : TranslationEngine {
    private val model = run {
        // Loads the native library once; later calls return at once.
        TranslateKit.init(context.applicationContext)
        TranslateKit.loadModel(
            ModelSpec(
                sourceLang = files.from,
                targetLang = files.to,
                modelPath = files.model.path,
                vocabPaths = listOf(files.vocab.path),
                shortlistPath = files.shortlist.path,
            ),
        )
    }

    override fun translate(text: String): String = model.translate(text, isHtml = false).text

    override fun close() = model.close()
}
