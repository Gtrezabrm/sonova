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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only consume the share on a fresh start, so recreation after a
        // config change does not resubmit the same link.
        if (savedInstanceState == null) {
            sharedInput = extractSharedText(intent)
        }
        setContent {
            AppRoot(
                sharedInput = sharedInput,
                onSharedConsumed = { sharedInput = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)?.let { sharedInput = it }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        if (intent.type != "text/plain") return null
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
        // Shares usually wrap the link in a sentence. Keep the link only.
        return extractUrl(text) ?: text.take(120)
    }
}
