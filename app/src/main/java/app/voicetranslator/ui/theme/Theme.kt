package app.voicetranslator.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

private val Light = lightColorScheme(primary = Color(0xFF1F6F5C), secondary = Color(0xFF4A635B))
private val Dark = darkColorScheme(primary = Color(0xFF8BD5BF), secondary = Color(0xFFB1CCC2))

/**
 * Material 3 theme. Uses the phone's wallpaper colors on Android 12+. [textScale] is the app's
 * large-text setting: it multiplies the phone's own font scale, so every `sp` size grows and
 * layouts sized in `dp` stay put.
 */
@Composable
fun TranslatorTheme(textScale: Float = 1f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * textScale)) {
        ThemedColors(content)
    }
}

@Composable
private fun ThemedColors(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = colors, content = content)
}
