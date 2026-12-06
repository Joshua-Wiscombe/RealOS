package app.realos.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Makes the remote's Home button open RealOS. Google TV sends Home to its own home screen whatever the default
 * home app is, so this takes the key first. Holding Home, or pressing the star button, opens the quick panel.
 * If Google TV's home still comes forward some other way, RealOS takes over again.
 */
class RemoteWatch : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var held = false
    private val hold = Runnable { held = true; PanelActivity.open(this) }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_HOME -> when (e.action) {
                KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) {
                    held = false
                    handler.postDelayed(hold, HOLD_MS)
                }
                KeyEvent.ACTION_UP -> {
                    handler.removeCallbacks(hold)
                    if (!held && !e.isCanceled) goHome()
                }
            }
            STAR -> if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) PanelActivity.open(this)
            else -> return false
        }
        return true
    }

    // After a restart or an update Google TV's home may already be up before this starts: take over then too.
    override fun onServiceConnected() {
        if (rootInActiveWindow?.packageName?.toString() == GOOGLE_HOME) goHome()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            e.packageName?.toString() == GOOGLE_HOME && e.className?.endsWith("HomeActivity") == true
        ) goHome()
    }

    private fun goHome() {
        runCatching {
            startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setClass(this, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    override fun onInterrupt() {}

    private companion object {
        /** The Google TV remote's star button (KEYCODE_MACRO_1). */
        const val STAR = 313
        const val HOLD_MS = 550L
        const val GOOGLE_HOME = "com.google.android.apps.tv.launcherx"
    }
}
