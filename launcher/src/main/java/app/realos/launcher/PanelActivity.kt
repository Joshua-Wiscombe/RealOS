package app.realos.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.Tab
import app.realos.stream.ui.Corner
import app.realos.stream.ui.C
import app.realos.stream.ui.Focusable
import app.realos.stream.ui.Ico
import app.realos.stream.ui.LocalFocusBorder
import app.realos.stream.ui.Txt
import app.realos.stream.ui.VSpace
import app.realos.stream.ui.glass
import app.realos.stream.ui.tryFocus

/**
 * The quick panel: a glass column on the right, over whatever is on screen (the app underneath keeps playing).
 * Holding Home or pressing the remote's star button opens it; Back or the star button again closes it.
 */
class PanelActivity : ComponentActivity() {
    private val nowPlaying: NowPlayingModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QuickPanel(nowPlaying.current) { finish() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        finish()
    }

    override fun onResume() {
        super.onResume()
        nowPlaying.start()
    }

    override fun onPause() {
        super.onPause()
        nowPlaying.stop()
    }

    // Covered by whatever a tile opened, or Home: never left behind.
    override fun onStop() {
        super.onStop()
        finish()
    }

    companion object {
        fun open(ctx: Context) {
            runCatching { ctx.startActivity(Intent(ctx, PanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

private class Tile(val label: String, val icon: ImageVector, val intent: (Context) -> Intent)

private fun realos(ctx: Context, tab: Tab) = Intent(ctx, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_TAB, tab.name)

// shortcut: the Bluetooth and screensaver tiles use Google TV's own settings screens, other TVs may not have them.
private val tiles = listOf(
    Tile("Wi-Fi", Icons.Filled.Wifi) { Intent(Settings.ACTION_WIFI_SETTINGS) },
    Tile("Display & sound", Icons.Filled.Tv) { Intent(Settings.ACTION_SOUND_SETTINGS) },
    Tile("Pair Bluetooth", Icons.Filled.Bluetooth) { Intent().setClassName("com.android.tv.settings", "com.android.tv.settings.accessories.AddAccessoryActivity") },
    Tile("Screensaver", Icons.Filled.Bedtime) { Intent("com.google.android.pano.action.SLEEP") },
    Tile("Apps", Icons.Filled.Apps) { realos(it, Tab.APPS) },
    Tile("Live TV settings", Icons.Filled.LiveTv) { realos(it, Tab.SETTINGS) },
    Tile("Accessibility", Icons.Filled.Accessibility) { Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
    Tile("All settings", Icons.Filled.Settings) { Intent(Settings.ACTION_SETTINGS) },
)

private val PanelShape = Corner.panel
private val TileShape = Corner.card

@Composable
private fun QuickPanel(playing: Playing?, close: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; first.tryFocus() }
    CompositionLocalProvider(LocalFocusBorder provides C.gold) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f)))) {
            Column(
                Modifier.align(Alignment.CenterEnd).padding(24.dp).width(460.dp).fillMaxHeight()
                    .glass(PanelShape, tint = 0.8f).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Clock()
                if (playing != null) NowPlayingCard(playing)
                for ((row, three) in tiles.chunked(3).withIndex()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((i, tile) in three.withIndex()) PanelTile(tile, if (row == 0 && i == 0) first else null, close)
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelTile(tile: Tile, focusRequester: FocusRequester?, close: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Focusable(
        onClick = {
            runCatching { ctx.startActivity(tile.intent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            close()
        },
        modifier = Modifier.size(width = 130.dp, height = 82.dp),
        shape = TileShape,
        scale = 1.06f,
        focusRequester = focusRequester,
    ) { focused ->
        Column(
            Modifier.fillMaxSize().background(Color.White.copy(alpha = if (focused) 0.14f else 0.06f), TileShape).padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Ico(tile.icon, if (focused) C.gold else C.cream, 24.dp)
            VSpace(6.dp)
            Txt(tile.label, 12.sp, weight = FontWeight.SemiBold, maxLines = 1, align = TextAlign.Center)
        }
    }
}
