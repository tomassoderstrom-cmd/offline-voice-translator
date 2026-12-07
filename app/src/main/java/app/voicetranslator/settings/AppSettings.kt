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

    private companion object {
        const val KEY_VOICE = "voice_gender"
    }
}
