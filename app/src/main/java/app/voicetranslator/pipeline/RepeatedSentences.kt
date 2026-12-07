package app.voicetranslator.pipeline

/**
 * Removes a sentence the translation model repeated by mistake. The Firefox en→es model turns
 * "Thank you." into "Gracias. Gracias." every time (found in M6), a habit picked up from its
 * training data. When the output has the same sentence twice in a row but the [source] has no
 * sentence twice in a row, one copy is kept. If the source really repeats itself, the output is
 * left alone.
 */
fun dropRepeatedSentences(source: String, output: String): String {
    if (hasAdjacentRepeat(sentences(source))) return output
    val parts = sentences(output)
    if (!hasAdjacentRepeat(parts)) return output
    val kept = parts.filterIndexed { i, s -> i == 0 || key(s) != key(parts[i - 1]) }
    return kept.joinToString(" ")
}

/** Sentences with their end punctuation, split after . ! ? (and …) followed by a space. */
private fun sentences(text: String): List<String> =
    text.trim().split(Regex("(?<=[.!?…])\\s+")).filter { it.isNotBlank() }

private fun hasAdjacentRepeat(parts: List<String>) = parts.zipWithNext().any { (a, b) -> key(a) == key(b) }

private fun key(sentence: String) = sentence.trim().lowercase()
