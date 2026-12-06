@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.realos.stream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.realos.stream.AppModel

/**
 * What the RealOS launcher adds around the IPTV screens. RealStream on its own has none, so every screen
 * checks [LocalLauncher] and looks exactly as before when it's null.
 */
class LauncherParts(
    /** Shown on Home in place of the featured hero while there's no IPTV library (signed out or loading). */
    val welcome: @Composable (AppModel) -> Unit,
    /** Rows added to Home right under the hero: apps, Now Playing. */
    val homeRows: LazyListScope.(rows: androidx.compose.foundation.gestures.BringIntoViewSpec) -> Unit,
    /** The Apps page. */
    val apps: @Composable (AppModel) -> Unit,
    /** Drawn in the top right corner, beside the nav (the clock). */
    val corner: @Composable () -> Unit,
)

val LocalLauncher = staticCompositionLocalOf<LauncherParts?> { null }

/** The ring round whatever has focus: white in RealStream, warm gold in RealOS. */
val LocalFocusBorder = staticCompositionLocalOf { androidx.compose.ui.graphics.Color.White }

/** RealOS's frosted glass: a dark see-through fill, lighter at the top, with a bright top edge. */
fun Modifier.glass(shape: Shape, tint: Float = 0.38f): Modifier = this
    .background(Color.Black.copy(alpha = tint), shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.03f))), shape)
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f))), shape)
