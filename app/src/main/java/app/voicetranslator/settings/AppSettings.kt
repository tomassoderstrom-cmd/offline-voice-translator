package app.voicetranslator.settings

import android.content.Context
import app.voicetranslator.packs.Gender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** User preferences, saved in SharedPreferences (built into Android, so no extra library). */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _voiceGender = MutableStateFlow(
        Gender.entries.firstOrNull { it.id == prefs.getString(KEY_VOICE, null) } ?: Gender.FEMALE,
    )

    /** Which voice speaks translations. One choice for every language. */
    val voiceGender: StateFlow<Gender> = _voiceGender

    fun setVoiceGender(gender: Gender) {
        prefs.edit().putString(KEY_VOICE, gender.id).apply()
        _voiceGender.value = gender
    }

    private val _micTimeoutSeconds = MutableStateFlow(
        prefs.getInt(KEY_MIC_TIMEOUT, DEFAULT_MIC_TIMEOUT).takeIf { it in MIC_TIMEOUT_CHOICES } ?: DEFAULT_MIC_TIMEOUT,
    )

    /**
     * The mic turns itself off after this many seconds without speech, so it is not left on by
     * mistake. 0 means it stays on until turned off. Speech restarts the count, so it stays on
     * during an active conversation.
     */
    val micTimeoutSeconds: StateFlow<Int> = _micTimeoutSeconds

    fun setMicTimeoutSeconds(seconds: Int) {
        require(seconds in MIC_TIMEOUT_CHOICES) { "unsupported mic timeout $seconds" }
        prefs.edit().putInt(KEY_MIC_TIMEOUT, seconds).apply()
        _micTimeoutSeconds.value = seconds
    }

    companion object {
        private const val KEY_VOICE = "voice_gender"
        private const val KEY_MIC_TIMEOUT = "mic_timeout_seconds"
        const val DEFAULT_MIC_TIMEOUT = 10
        /** The choices offered in Settings; 0 is "Never". */
        val MIC_TIMEOUT_CHOICES = listOf(5, 10, 30, 60, 0)
    }
}
