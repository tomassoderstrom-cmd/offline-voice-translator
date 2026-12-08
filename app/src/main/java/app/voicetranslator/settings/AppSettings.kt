package app.voicetranslator.settings

import android.content.Context
import app.voicetranslator.packs.Gender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** User preferences, saved in SharedPreferences (built into Android, so no extra library). */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun savedGender(key: String, default: Gender) =
        Gender.entries.firstOrNull { it.id == prefs.getString(key, null) } ?: default

    private val _myVoice = MutableStateFlow(savedGender(KEY_VOICE, Gender.FEMALE))

    /**
     * The voice that speaks the phone owner's words in the other person's language. Each person
     * has their own, so a man's words can be spoken by a male voice and a woman's by a female one.
     */
    val myVoice: StateFlow<Gender> = _myVoice

    // Before each person had a voice, one choice applied to both; it stays the starting point.
    private val _otherVoice = MutableStateFlow(savedGender(KEY_OTHER_VOICE, _myVoice.value))

    /** The voice that speaks the other person's words in the owner's language. */
    val otherVoice: StateFlow<Gender> = _otherVoice

    fun setMyVoice(gender: Gender) {
        prefs.edit().putString(KEY_VOICE, gender.id).apply()
        _myVoice.value = gender
    }

    fun setOtherVoice(gender: Gender) {
        prefs.edit().putString(KEY_OTHER_VOICE, gender.id).apply()
        _otherVoice.value = gender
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

    private val _textScale = MutableStateFlow(
        prefs.getFloat(KEY_TEXT_SCALE, 1f).takeIf { it in TEXT_SCALE_CHOICES } ?: 1f,
    )

    /** Multiplies every text size in the app, on top of the phone's own font size. */
    val textScale: StateFlow<Float> = _textScale

    fun setTextScale(scale: Float) {
        require(scale in TEXT_SCALE_CHOICES) { "unsupported text scale $scale" }
        prefs.edit().putFloat(KEY_TEXT_SCALE, scale).apply()
        _textScale.value = scale
    }

    private val _speechSpeed = MutableStateFlow(
        prefs.getFloat(KEY_SPEECH_SPEED, 1f).takeIf { it in SPEECH_SPEED_CHOICES } ?: 1f,
    )

    /** How fast translations are spoken. Above 1 is faster. */
    val speechSpeed: StateFlow<Float> = _speechSpeed

    fun setSpeechSpeed(speed: Float) {
        require(speed in SPEECH_SPEED_CHOICES) { "unsupported speech speed $speed" }
        prefs.edit().putFloat(KEY_SPEECH_SPEED, speed).apply()
        _speechSpeed.value = speed
    }

    private val _pauseSeconds = MutableStateFlow(
        prefs.getFloat(KEY_PAUSE, PAUSE_CHOICES[0]).takeIf { it in PAUSE_CHOICES } ?: PAUSE_CHOICES[0],
    )

    /**
     * How long a silence means the speaker has finished. Longer lets people stop to think
     * without being cut off, but every extra second is a second more before the translation.
     */
    val pauseSeconds: StateFlow<Float> = _pauseSeconds

    fun setPauseSeconds(seconds: Float) {
        require(seconds in PAUSE_CHOICES) { "unsupported pause $seconds" }
        prefs.edit().putFloat(KEY_PAUSE, seconds).apply()
        _pauseSeconds.value = seconds
    }

    private val _autoDetect = MutableStateFlow(prefs.getBoolean(KEY_AUTO_DETECT, true))

    /**
     * Work out which language each sentence is in (M7), so it does not matter who speaks next.
     * Off: the app expects the other person to answer, as before.
     */
    val autoDetect: StateFlow<Boolean> = _autoDetect

    fun setAutoDetect(on: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DETECT, on).apply()
        _autoDetect.value = on
    }

    private val _myLanguage = MutableStateFlow(prefs.getString(KEY_MY_LANGUAGE, null) ?: DEFAULT_MY_LANGUAGE)

    /** The language of the person holding the phone (the bottom half). */
    val myLanguage: StateFlow<String> = _myLanguage

    private val _otherLanguage = MutableStateFlow(
        (prefs.getString(KEY_OTHER_LANGUAGE, null) ?: DEFAULT_OTHER_LANGUAGE).let { saved ->
            // Never the same as the owner's language; English is always installed, so it is the fallback.
            if (saved != _myLanguage.value) saved else if (saved != DEFAULT_MY_LANGUAGE) DEFAULT_MY_LANGUAGE else DEFAULT_OTHER_LANGUAGE
        },
    )

    /** The language of the person across the table (the top half). */
    val otherLanguage: StateFlow<String> = _otherLanguage

    /** Saves both languages at once, e.g. after a swap. They must differ. */
    fun setLanguages(mine: String, other: String) {
        require(mine != other) { "both sides speak $mine" }
        prefs.edit().putString(KEY_MY_LANGUAGE, mine).putString(KEY_OTHER_LANGUAGE, other).apply()
        _myLanguage.value = mine
        _otherLanguage.value = other
    }

    companion object {
        private const val KEY_MY_LANGUAGE = "my_language"
        private const val KEY_OTHER_LANGUAGE = "other_language"
        /** Before 2026-12-08 the owner's side was always English, so older installs keep it. */
        const val DEFAULT_MY_LANGUAGE = "en"
        const val DEFAULT_OTHER_LANGUAGE = "es"
        private const val KEY_AUTO_DETECT = "auto_detect"
        private const val KEY_PAUSE = "pause_seconds"
        /** Short (the M5 default), Medium, Long. */
        val PAUSE_CHOICES = listOf(0.5f, 0.8f, 1.2f)
        private const val KEY_VOICE = "voice_gender"
        private const val KEY_OTHER_VOICE = "other_voice_gender"
        private const val KEY_MIC_TIMEOUT = "mic_timeout_seconds"
        private const val KEY_TEXT_SCALE = "text_scale"
        private const val KEY_SPEECH_SPEED = "speech_speed"
        /** Normal, Large, Largest. */
        val TEXT_SCALE_CHOICES = listOf(1f, 1.25f, 1.5f)
        /** Slower, Normal, Faster. */
        val SPEECH_SPEED_CHOICES = listOf(0.8f, 1f, 1.2f)
        const val DEFAULT_MIC_TIMEOUT = 10
        /** The choices offered in Settings; 0 is "Never". */
        val MIC_TIMEOUT_CHOICES = listOf(5, 10, 30, 60, 0)
    }
}
