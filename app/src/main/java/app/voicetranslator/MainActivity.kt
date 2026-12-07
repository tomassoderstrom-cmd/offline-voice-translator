package app.voicetranslator

import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.voicetranslator.ui.conversation.ConversationScreen
import app.voicetranslator.ui.languages.LanguagesScreen
import app.voicetranslator.ui.settings.SettingsScreen
import app.voicetranslator.ui.theme.TranslatorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = (application as TranslatorApp).settings
        setContent {
            val textScale by settings.textScale.collectAsStateWithLifecycle()
            TranslatorTheme(textScale) { AppScaffold() }
        }
    }

    /**
     * Leaving the app (Home, Back, another app) ends the conversation and clears it, so opening
     * the app always shows a clear conversation. The conversation lives in [TranslatorApp], which
     * Android often keeps alive in the background, so it would otherwise still be there. Two
     * cases keep it: the screen turning off (the phone may dim mid-conversation) and rotation.
     */
    override fun onStop() {
        super.onStop()
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        if (!isChangingConfigurations && screenOn) (application as TranslatorApp).conversation.reset()
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Conversation("conversation", "Conversation", Icons.Filled.Home),
    Languages("languages", "Languages", Icons.AutoMirrored.Filled.List),
    Settings("settings", "Settings", Icons.Filled.Settings),
}

@Composable
private fun AppScaffold() {
    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    fun go(tab: Tab) = nav.navigate(tab.route) {
        // Standard bottom-bar behavior: one copy of each tab, and Back leaves the app from the first tab.
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = current?.destination?.route == tab.route,
                        onClick = { go(tab) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Tab.Conversation.route, modifier = Modifier.padding(padding)) {
            composable(Tab.Conversation.route) { ConversationScreen(onOpenLanguages = { go(Tab.Languages) }) }
            composable(Tab.Languages.route) { LanguagesScreen() }
            composable(Tab.Settings.route) { SettingsScreen() }
        }
    }
}
