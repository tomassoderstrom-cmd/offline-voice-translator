package app.voicetranslator.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ResampleTest {
    @Test
    fun sameRateIsUnchanged() {
        val s = floatArrayOf(1f, 2f)
        assertSame(s, resampleLinear(s, 16_000, 16_000))
    }

    @Test
    fun lengthFollowsTheRatio() {
        assertEquals(16_000, resampleLinear(FloatArray(22_050), 22_050, 16_000).size)
    }

    @Test
    fun halvingTheRateKeepsEverySecondSample() {
        assertArrayEquals(floatArrayOf(0f, 2f, 4f), resampleLinear(floatArrayOf(0f, 1f, 2f, 3f, 4f, 5f), 2, 1), 1e-6f)
    }

    @Test
    fun doublingTheRateInterpolates() {
        assertArrayEquals(floatArrayOf(0f, 0.5f, 1f, 1f), resampleLinear(floatArrayOf(0f, 1f), 1, 2), 1e-6f)
    }
}
