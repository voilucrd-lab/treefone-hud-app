package dev.treefone.hud

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.widget.Toast

class HudBridge(
    private val context: Context,
    private val onState: (isDark: Boolean, loggedIn: Boolean, currentView: String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onStateChanged(isDark: Boolean, loggedIn: Boolean, currentView: String) {
        mainHandler.post {
            onState(isDark, loggedIn, currentView)
        }
    }

    @JavascriptInterface
    fun copyText(text: String) {
        mainHandler.post {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cb?.setPrimaryClip(ClipData.newPlainText("TreeFone Script", text))
            Toast.makeText(context, "Đã sao chép!", Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
