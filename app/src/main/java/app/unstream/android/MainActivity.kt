package app.unstream.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.unstream.android.ui.AppRoot
import app.unstream.android.ui.extractUrl

class MainActivity : ComponentActivity() {

    private var sharedInput by mutableStateOf<String?>(null)
    private var shortcut by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only consume the share on a fresh start, so recreation after a
        // config change does not resubmit the same link.
        if (savedInstanceState == null) {
            sharedInput = extractSharedText(intent)
            shortcut = extractShortcut(intent)
        }
        setContent {
            AppRoot(
                sharedInput = sharedInput,
                onSharedConsumed = { sharedInput = null },
                shortcut = shortcut,
                onShortcutConsumed = { shortcut = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)?.let { sharedInput = it }
        extractShortcut(intent)?.let { shortcut = it }
    }

    private fun extractShortcut(intent: Intent?): String? = when (intent?.action) {
        ACTION_RECOGNIZE -> "recognize"
        ACTION_RADIO -> "radio"
        ACTION_SEARCH -> "search"
        else -> null
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        if (intent.type != "text/plain") return null
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
        // Shares usually wrap the link in a sentence. Keep the link only.
        return extractUrl(text) ?: text.take(120)
    }

    companion object {
        const val ACTION_RECOGNIZE = "app.unstream.android.action.RECOGNIZE"
        const val ACTION_RADIO = "app.unstream.android.action.RADIO"
        const val ACTION_SEARCH = "app.unstream.android.action.SEARCH"
    }
}
