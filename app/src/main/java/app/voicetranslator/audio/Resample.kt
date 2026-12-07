package app.voicetranslator.audio

/**
 * Changes the sample rate by linear interpolation. Good enough for feeding synthesized speech to
 * the recognizer in the self-test; not meant for audio people listen to.
 */
fun resampleLinear(samples: FloatArray, fromRate: Int, toRate: Int): FloatArray {
    if (fromRate == toRate || samples.isEmpty()) return samples
    val outSize = (samples.size.toLong() * toRate / fromRate).toInt()
    val step = fromRate.toDouble() / toRate
    return FloatArray(outSize) { i ->
        val pos = i * step
        val left = pos.toInt().coerceAtMost(samples.size - 1)
        val right = (left + 1).coerceAtMost(samples.size - 1)
        val frac = (pos - left).toFloat()
        samples[left] * (1 - frac) + samples[right] * frac
    }
}
