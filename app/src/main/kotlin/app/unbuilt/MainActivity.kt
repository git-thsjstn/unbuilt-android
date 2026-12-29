package app.unbuilt

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.ui.haptics.LocalHaptics
import app.unbuilt.ui.haptics.rememberHaptics
import app.unbuilt.ui.nav.AppNav
import app.unbuilt.ui.nav.LocalContainer
import app.unbuilt.ui.theme.UnbuiltTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** Intents that arrive while running (auth deep links, shared images). */
    private val intents = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as UnbuiltApp).container
        intents.value = intent
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            UnbuiltTheme(settings) {
                CompositionLocalProvider(
                    LocalHaptics provides rememberHaptics(settings.haptics),
                    LocalContainer provides container,
                ) {
                    AppNav(intents)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intents.value = intent
    }
}
