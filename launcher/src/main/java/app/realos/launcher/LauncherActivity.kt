@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.realos.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import app.realos.stream.AppModel
import app.realos.stream.StreamActivity
import app.realos.stream.Tab
import app.realos.stream.ui.LauncherParts
import androidx.compose.ui.graphics.Color
import app.realos.stream.ui.LocalFocusBorder
import app.realos.stream.ui.LocalLauncher
import app.realos.stream.ui.Root

/** The TV's home screen: RealStream's screens, plus apps, Now Playing and the clock. */
class LauncherActivity : StreamActivity() {
    private val apps: AppsModel by viewModels()
    private val nowPlaying: NowPlayingModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Added before Compose's handlers, so it only runs when nothing on screen wants Back: a home screen never closes.
        onBackPressedDispatcher.addCallback(this) {}
        super.onCreate(savedInstanceState)
        openTab(intent)
    }

    @Composable
    override fun Screen(model: AppModel) {
        val parts = remember {
            LauncherParts(
                welcome = { Welcome(it) },
                homeRows = { rows -> homeRows(apps, nowPlaying, rows) },
                apps = { AppsPage(apps) },
                corner = { Clock() },
            )
        }
        CompositionLocalProvider(LocalLauncher provides parts, LocalFocusBorder provides Color(0xFFF3CF7A)) { Root(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while already home: back to the top of Home, like any TV launcher.
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            model.closePlayer()
            model.go(Tab.HOME)
        }
        openTab(intent)
    }

    /** The quick panel's Apps and Live TV settings tiles land on that page. */
    private fun openTab(intent: Intent?) {
        val tab = intent?.getStringExtra(EXTRA_TAB)?.let { name -> Tab.entries.firstOrNull { it.name == name } } ?: return
        model.closePlayer()
        model.open(tab)
    }

    companion object {
        const val EXTRA_TAB = "app.realos.tab"
    }

    override fun onResume() {
        super.onResume()
        apps.reload()
        nowPlaying.start()
        apps.checkHomeRole()
    }

    override fun onPause() {
        super.onPause()
        nowPlaying.stop()
    }
}
