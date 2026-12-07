@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package app.realos.stream.ui

import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.Text
import app.realos.stream.data.Profile
import app.realos.stream.data.stableHash
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.util.Random

// MARK: Palette and sizes (the Mac app's, scaled for a 960x540dp TV screen)

object C {
    val bg = Color(0xFF0B0B0C)
    val panel = Color(0xFF161618)
    val panelHi = Color(0xFF212124)
    val cream = Color(0xFFF4EAD8)
    val gold = Color(0xFFE9B855)
    val live = Color(0xFFFA5C54)
    val dim = Color.White.copy(alpha = 0.64f)
    val faint = Color.White.copy(alpha = 0.52f)
    val hairline = Color.White.copy(alpha = 0.08f)
    val warn = Color(0xFFFF8F75)
    val ink = Color.Black.copy(alpha = 0.88f)
}

object Dims {
    val gutter = 48.dp
    val poster = 112.dp
    val landscape = 214.dp
    val channel = 168.dp
    val contentTop = 74.dp
}

// MARK: Text and icons

@Composable
fun Txt(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    color: Color = LocalContentColor.current,
    maxLines: Int = Int.MAX_VALUE,
    spacing: TextUnit = TextUnit.Unspecified,
    italic: Boolean = false,
    family: FontFamily? = null,
    align: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
) = Text(
    text, modifier,
    color = color, fontSize = size, fontWeight = weight, fontStyle = if (italic) FontStyle.Italic else null,
    fontFamily = family, letterSpacing = spacing, textAlign = align, lineHeight = lineHeight,
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

@Composable
fun Ico(icon: ImageVector, tint: Color = LocalContentColor.current, size: Dp = 18.dp, modifier: Modifier = Modifier) =
    Image(icon, null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

// MARK: Focus

/** Remembers which item last had focus in a layer (the page, a detail page, the player) to put it back later. */
class FocusMemory {
    val root = FocusRequester()
    var last: FocusRequester? = null
    /** Whether focus is somewhere inside this layer right now. */
    var hasFocus = false

    fun restore(fallback: FocusRequester? = null) {
        if (last?.tryFocus() == true) return
        if (fallback?.tryFocus() == true) return
        root.tryFocus()
    }
}

/** False when the target isn't on screen (a lazy row item that scrolled away, say). */
fun FocusRequester.tryFocus(): Boolean = runCatching { requestFocus() }.isSuccess

/** For things that appear this frame: lazy list items attach a frame or two after composition. */
suspend fun FocusRequester.focusSoon() {
    repeat(8) {
        if (tryFocus()) return
        withFrameNanos { }
    }
}

val LocalFocusMemory = staticCompositionLocalOf<FocusMemory?> { null }

/** A stacked screen. With [trap], the remote can't move focus out of it to whatever is underneath. */
@Composable
fun Layer(memory: FocusMemory, trap: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    CompositionLocalProvider(LocalFocusMemory provides memory) {
        Box(
            modifier
                .fillMaxSize()
                // Stop the remote's arrows leaving, but not focus moved in code (Enter/Exit): a layer opened on top of
                // this one (the player over a title page, a long-press menu) has to be able to take it.
                .then(if (trap) Modifier.focusProperties { exit = { if (it == FocusDirection.Enter || it == FocusDirection.Exit) FocusRequester.Default else FocusRequester.Cancel } } else Modifier)
                .onFocusChanged { memory.hasFocus = it.hasFocus }
                .focusRequester(memory.root)
                .focusGroup(),
            content = content,
        )
    }
}

/** Anything the remote can land on: scales up and gets a bright border when focused. */
@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(12.dp),
    scale: Float = 1.06f,
    border: Color? = LocalFocusBorder.current,
    borderWidth: Dp = 2.dp,
    color: Color = Color.Transparent,
    focusedColor: Color = color,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocus: (() -> Unit)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val own = remember { FocusRequester() }
    val requester = focusRequester ?: own
    val memory = LocalFocusMemory.current
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        modifier = modifier
            .focusRequester(requester)
            .onFocusChanged {
                if (it.isFocused) {
                    memory?.last = requester
                    onFocus?.invoke()
                }
            },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = color, contentColor = Color.White,
            focusedContainerColor = focusedColor, focusedContentColor = Color.White,
            pressedContainerColor = focusedColor, pressedContentColor = Color.White,
            disabledContainerColor = color, disabledContentColor = Color.White.copy(alpha = 0.45f),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = scale),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = if (border != null) Border(BorderStroke(borderWidth, border), shape = shape) else Border.None
        ),
        interactionSource = source,
    ) { content(focused) }
}

// MARK: Buttons

enum class Pill { Primary, Secondary, Gold }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    kind: Pill = Pill.Primary,
    height: Dp = 34.dp,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    Focusable(
        onClick, modifier.height(height),
        shape = CircleShape, scale = 1.08f, border = null, enabled = enabled, focusRequester = focusRequester,
        color = when (kind) {
            Pill.Primary -> C.cream.copy(alpha = 0.92f)
            Pill.Secondary -> Color.White.copy(alpha = 0.12f)
            Pill.Gold -> C.gold
        },
        focusedColor = when (kind) {
            Pill.Primary -> Color.White
            Pill.Secondary -> C.cream
            Pill.Gold -> Color(0xFFFFD27A)
        },
    ) { focused ->
        val fg = if (kind == Pill.Secondary && !focused) Color.White else C.ink
        Row(
            Modifier.fillMaxHeight().padding(horizontal = height * 0.5f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (icon != null) Ico(icon, fg, height * 0.44f)
            Txt(text, (height.value * 0.38f).sp, weight = FontWeight.SemiBold, color = fg, maxLines = 1)
        }
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    active: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    Focusable(
        onClick, modifier.size(size), shape = CircleShape, scale = 1.12f, border = null, focusRequester = focusRequester,
        color = if (active) C.cream else Color.White.copy(alpha = 0.12f), focusedColor = Color.White,
    ) { focused ->
        Ico(icon, if (active || focused) C.ink else Color.White, size * 0.46f, Modifier.align(Alignment.Center))
    }
}

@Composable
fun Chip(title: String, selected: Boolean, onClick: () -> Unit, count: Int? = null, onFocus: (() -> Unit)? = null) {
    Focusable(
        onClick, Modifier.height(30.dp), shape = CircleShape, scale = 1.08f, border = null, onFocus = onFocus,
        color = if (selected) C.cream else Color.White.copy(alpha = 0.08f), focusedColor = Color.White,
    ) { focused ->
        val fg = if (selected || focused) C.ink else Color.White
        Row(
            Modifier.fillMaxHeight().padding(start = 12.dp, end = if (count == null) 14.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(5.dp).background(if (selected || focused) C.ink else C.faint, CircleShape))
            Txt(title.uppercase(), 11.sp, weight = FontWeight.Bold, color = fg, spacing = 0.6.sp, maxLines = 1)
            if (count != null) {
                Box(
                    Modifier.size(18.dp).background(if (selected || focused) C.ink else Color.White.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Txt("$count", 10.sp, weight = FontWeight.Bold, color = if (selected || focused) C.cream else Color.White, maxLines = 1) }
            }
        }
    }
}

/** A switch row for settings. */
@Composable
fun ToggleRow(title: String, detail: String?, on: Boolean, onToggle: () -> Unit) {
    Focusable(onToggle, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), scale = 1.02f, border = null,
        color = Color.White.copy(alpha = 0.04f), focusedColor = Color.White.copy(alpha = 0.14f)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(title, 13.sp, weight = FontWeight.SemiBold)
                if (detail != null) Txt(detail, 11.sp, color = C.faint)
            }
            Box(
                Modifier.size(width = 38.dp, height = 22.dp).background(if (on) C.gold else Color.White.copy(alpha = 0.2f), CircleShape),
                contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
            ) { Box(Modifier.padding(3.dp).size(16.dp).background(Color.White, CircleShape)) }
        }
    }
}

// MARK: Small pieces

@Composable
fun ProgressBar(value: Float, modifier: Modifier = Modifier, height: Dp = 3.dp, color: Color = C.gold) {
    Box(modifier.height(height).fillMaxWidth().background(Color.White.copy(alpha = 0.22f), CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0.02f, 1f)).background(color, CircleShape))
    }
}

@Composable
fun MetaLine(parts: List<String>, size: TextUnit = 12.sp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.forEachIndexed { i, part ->
            if (i > 0) Box(Modifier.size(3.dp).background(Color.White.copy(alpha = 0.4f), CircleShape))
            Txt(part, size, weight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.82f), maxLines = 1)
        }
    }
}

@Composable
fun SectionHeading(title: String, detail: String? = null, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(title, 19.sp, weight = FontWeight.Bold, spacing = (-0.3).sp, maxLines = 1)
        if (detail != null) {
            Txt("·", 15.sp, weight = FontWeight.Bold, color = C.faint)
            Txt(detail.uppercase(), 11.sp, weight = FontWeight.Bold, spacing = 1.sp, color = C.faint, modifier = Modifier.padding(bottom = 2.dp))
        }
    }
}

@Composable
fun EmptyNote(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Ico(icon, C.dim, 18.dp)
        Txt(text, 14.sp, weight = FontWeight.Medium, color = C.dim)
    }
}

/** A row of faint empty tiles with a note over them, for sections with nothing in them yet. */
@Composable
fun PlaceholderRow(icon: ImageVector, text: String, tileWidth: Dp, tileHeight: Dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(tileHeight)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(6) { i ->
                Box(
                    Modifier.size(tileWidth, tileHeight)
                        .background(Color.White.copy(alpha = 0.03f * (1 - i * 0.15f)), RoundedCornerShape(12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.05f * (1 - i * 0.15f)), RoundedCornerShape(12.dp))
                )
            }
        }
        EmptyNote(icon, text, Modifier.align(Alignment.CenterStart).padding(start = 18.dp))
    }
}

@Composable
fun Wordmark(size: TextUnit = 12.sp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((size.value * 0.8f).dp)) {
        Box(Modifier.size((size.value * 2.2f).dp, 1.dp).background(C.gold.copy(alpha = 0.7f)))
        Txt("REALSTREAM", size, weight = FontWeight.Bold, spacing = (size.value * 0.38f).sp, color = C.gold, maxLines = 1)
        Box(Modifier.size((size.value * 2.2f).dp, 1.dp).background(C.gold.copy(alpha = 0.7f)))
    }
}

/** Titles come without logo artwork, so each one gets a display style picked from its name. */
private class TitleStyle(val family: FontFamily, val weight: FontWeight, val italic: Boolean, val spacing: Float, val upper: Boolean, val tint: Color, val scale: Float)

private val titleStyles = listOf(
    TitleStyle(FontFamily.SansSerif, FontWeight.Black, false, 0.5f, true, Color.White, 1.05f),
    TitleStyle(FontFamily.Serif, FontWeight.Bold, false, 3f, true, C.cream, 0.92f),
    TitleStyle(FontFamily.SansSerif, FontWeight.ExtraBold, false, -0.5f, false, Color.White, 0.95f),
    TitleStyle(FontFamily.Serif, FontWeight.SemiBold, true, 0f, false, C.gold, 1.05f),
    TitleStyle(FontFamily.Monospace, FontWeight.Bold, false, 1.5f, true, C.cream, 0.85f),
    TitleStyle(FontFamily.Serif, FontWeight.Black, false, 0f, false, Color.White, 0.95f),
    TitleStyle(FontFamily.Cursive, FontWeight.Bold, false, 0.5f, false, C.gold, 1.05f),
    TitleStyle(FontFamily.SansSerif, FontWeight.Light, false, 2.5f, true, Color.White, 0.95f),
)

@Composable
fun StylizedTitle(title: String, size: TextUnit, modifier: Modifier = Modifier) {
    val s = titleStyles[stableHash(title) % titleStyles.size]
    Txt(
        if (s.upper) title.uppercase() else title, (size.value * s.scale).sp, modifier,
        weight = s.weight, italic = s.italic, family = s.family, spacing = s.spacing.sp, color = s.tint,
        align = TextAlign.Center, maxLines = 2, lineHeight = (size.value * s.scale * 1.05f).sp,
    )
}

private val fallbackPalettes = listOf(
    Color(0xFF5C242E) to Color(0xFF1A0A12),
    Color(0xFF1F3361) to Color(0xFF080F21),
    Color(0xFF523D14) to Color(0xFF1A1205),
    Color(0xFF1A4D45) to Color(0xFF051714),
    Color(0xFF42245C) to Color(0xFF120A1C),
    Color(0xFF383840) to Color(0xFF121214),
)

@Composable
fun FallbackArt(title: String?, modifier: Modifier = Modifier) {
    val (a, b) = fallbackPalettes[stableHash(title.orEmpty()) % fallbackPalettes.size]
    Box(modifier.fillMaxSize().background(Brush.linearGradient(listOf(a, b))), contentAlignment = Alignment.Center) {
        if (title != null) StylizedTitle(title, 16.sp, Modifier.padding(10.dp))
    }
}

/** Remote artwork drawn over [fallback], which shows while it loads or if it fails. */
@Composable
fun RemoteImage(url: String?, modifier: Modifier = Modifier, fallback: @Composable BoxScope.() -> Unit = { Box(Modifier.fillMaxSize().background(C.panel)) }) {
    Box(modifier) {
        fallback()
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

private val logoNeedsLight = HashMap<String, Boolean>()

/** A channel logo on white; mostly-white logos get a dark tile instead so they still show. */
@Composable
fun LogoTile(url: String?, name: String, modifier: Modifier = Modifier, padding: Dp = 14.dp) {
    var light by remember(url) { mutableStateOf(url?.let { logoNeedsLight[it] } ?: true) }
    var failed by remember(url) { mutableStateOf(url == null) }
    val ctx = LocalContext.current
    Box(
        modifier.background(
            Brush.verticalGradient(if (light) listOf(Color(0xFFFAFAFA), Color(0xFFE6E6E6)) else listOf(Color(0xFF333333), Color(0xFF1F1F1F)))
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Box(Modifier.fillMaxHeight(0.62f).aspectRatio(1.5f).background(Color(0xFFE4E4E6), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                Txt(initials(name), 15.sp, weight = FontWeight.Black, color = Color(0xFF55555C), maxLines = 1)
            }
        } else {
            AsyncImage(
                model = remember(url) { ImageRequest.Builder(ctx).data(url).allowHardware(false).build() },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(horizontal = padding * 1.3f, vertical = padding),
                onSuccess = { s ->
                    val bmp = (s.result.drawable as? BitmapDrawable)?.bitmap
                    if (bmp != null && url != null) {
                        val l = isDarkLogo(bmp)
                        logoNeedsLight[url] = l
                        light = l
                    }
                },
                onError = { failed = true },
            )
        }
    }
}

/** True unless the logo is mostly white (which would vanish on a white tile). */
private fun isDarkLogo(bmp: android.graphics.Bitmap): Boolean {
    var sum = 0.0
    var n = 0
    val stepX = maxOf(1, bmp.width / 24)
    val stepY = maxOf(1, bmp.height / 24)
    var y = 0
    while (y < bmp.height) {
        var x = 0
        while (x < bmp.width) {
            val p = bmp.getPixel(x, y)
            if ((p ushr 24) > 128) {
                sum += (0.2126 * ((p shr 16) and 0xFF) + 0.7152 * ((p shr 8) and 0xFF) + 0.0722 * (p and 0xFF)) / 255.0
                n++
            }
            x += stepX
        }
        y += stepY
    }
    return n == 0 || sum / n < 0.8
}

private fun initials(name: String) =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "TV" }

private val avatarPalettes = listOf(
    Color(0xFFDB3333) to Color(0xFF800F1A),
    Color(0xFFF2B240) to Color(0xFF9E5C0F),
    Color(0xFF408CF2) to Color(0xFF1A338C),
    Color(0xFF40BF80) to Color(0xFF0D5C3D),
    Color(0xFFB366F2) to Color(0xFF521F8C),
    Color(0xFFF273A6) to Color(0xFF8C1F52),
    Color(0xFF4DCCD9) to Color(0xFF0F6173),
    Color(0xFF999AA6) to Color(0xFF383842),
)

@Composable
fun Avatar(profile: Profile?, size: Dp, round: Boolean = false, modifier: Modifier = Modifier) {
    val (a, b) = avatarPalettes[(profile?.color ?: 0) % avatarPalettes.size]
    val shape = if (round) CircleShape else RoundedCornerShape(size * 0.27f)
    Box(modifier.size(size).clip(shape).background(Brush.linearGradient(listOf(a, b))), contentAlignment = Alignment.Center) {
        Txt(profile?.name?.firstOrNull()?.uppercase() ?: "?", (size.value * 0.46f).sp, weight = FontWeight.Black, color = Color.White, maxLines = 1)
    }
}

// MARK: Background

@Composable
fun AppBackground() {
    val launcher = LocalLauncher.current != null
    Box(
        Modifier.fillMaxSize().background(C.bg).drawBehind {
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0xFF29210F).copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(size.width / 2, 0f), radius = size.width * 0.62f,
                )
            )
            // RealOS: deeper, warmer light for the glass to sit on.
            if (launcher) {
                drawRect(Brush.radialGradient(listOf(C.gold.copy(alpha = 0.16f), Color.Transparent), Offset(0f, size.height * 0.15f), size.width * 0.55f))
                drawRect(Brush.radialGradient(listOf(Color(0xFF8C2E33).copy(alpha = 0.20f), Color.Transparent), Offset(size.width, size.height), size.width * 0.6f))
                drawRect(Brush.radialGradient(listOf(Color(0xFF1F4E5A).copy(alpha = 0.14f), Color.Transparent), Offset(size.width * 0.8f, size.height * 0.25f), size.width * 0.4f))
            }
        }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val rng = Random(42)
            val count = (size.width * size.height / 7000f).toInt()
            repeat(count) {
                val r = 0.6f + rng.nextFloat() * 1.1f
                drawCircle(Color.White.copy(alpha = 0.04f + rng.nextFloat() * 0.16f), r, Offset(rng.nextFloat() * size.width, rng.nextFloat() * size.height))
            }
        }
    }
}

// MARK: Long-press options

class Option(val label: String, val action: () -> Unit)

class OptionsState {
    var current by mutableStateOf<Pair<String, List<Option>>?>(null)
    fun show(title: String, vararg options: Option) {
        current = title to options.toList()
    }
}

val LocalOptions = staticCompositionLocalOf { OptionsState() }

@Composable
fun OptionsDialog(state: OptionsState) {
    val (title, options) = state.current ?: return
    BackHandler { state.current = null }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusSoon() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .focusProperties { exit = { FocusRequester.Cancel } }.focusGroup(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(min = 300.dp, max = 420.dp)
                .background(Color(0xFF1C1C1F), RoundedCornerShape(22.dp))
                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Txt(title, 15.sp, weight = FontWeight.Bold, maxLines = 2, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(options) { i, o ->
                    Focusable(
                        { state.current = null; o.action() },
                        Modifier.fillMaxWidth().height(40.dp),
                        shape = RoundedCornerShape(12.dp), scale = 1.03f, border = null,
                        color = Color.White.copy(alpha = 0.06f), focusedColor = C.cream,
                        focusRequester = if (i == 0) first else null,
                    ) { focused ->
                        Txt(o.label, 13.sp, weight = FontWeight.SemiBold, color = if (focused) C.ink else Color.White, maxLines = 1,
                            modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 14.dp))
                    }
                }
            }
        }
    }
}

// MARK: Text entry

/**
 * A text box for the remote. It's a plain button until OK is pressed; then it becomes a real text field and the
 * TV keyboard opens. Without this the keyboard would pop up every time the remote passed over the field.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onSubmit: () -> Unit = {},
    leading: ImageVector? = null,
    height: Dp = 40.dp,
    fontSize: TextUnit = 14.sp,
    shape: Shape = RoundedCornerShape(12.dp),
    focusRequester: FocusRequester? = null,
    autoEdit: Boolean = false,
) {
    val own = remember { FocusRequester() }
    val box = focusRequester ?: own
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    var refocus by remember { mutableStateOf(false) }
    var submit by remember { mutableStateOf(false) }

    fun end(withSubmit: Boolean) {
        submit = withSubmit
        refocus = true
        editing = false
    }

    LaunchedEffect(Unit) { if (autoEdit) editing = true }
    LaunchedEffect(editing, refocus) {
        if (!editing && refocus) {
            refocus = false
            box.focusSoon()
            if (submit) {
                submit = false
                onSubmit()
            }
        }
    }

    @Composable
    fun Inner(text: String, inner: (@Composable () -> Unit)?) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                Ico(leading, C.dim, (fontSize.value * 1.2f).dp)
                HSpace(10.dp)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Txt(placeholder, fontSize, color = C.faint, maxLines = 1)
                if (inner != null) inner()
                else if (text.isNotEmpty()) Txt(if (password) "•".repeat(text.length) else text, fontSize, maxLines = 1)
            }
        }
    }

    if (editing) {
        var tfv by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
        var hadFocus by remember { mutableStateOf(false) }
        BackHandler { end(false) }
        BasicTextField(
            value = tfv,
            onValueChange = {
                tfv = it
                if (it.text != value) onValueChange(it.text)
            },
            modifier = modifier
                .height(height)
                .background(Color.White.copy(alpha = 0.12f), shape)
                .border(1.5.dp, C.cream, shape)
                .focusRequester(field)
                .onFocusChanged {
                    if (it.isFocused) hadFocus = true
                    else if (hadFocus) editing = false // the remote moved off the field
                },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = fontSize),
            cursorBrush = SolidColor(C.cream),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(
                onDone = { end(true) }, onNext = { end(true) }, onGo = { end(true) }, onSearch = { end(true) },
            ),
            decorationBox = { inner -> Inner(tfv.text, inner) },
        )
        LaunchedEffect(Unit) {
            field.focusSoon()
            keyboard?.show()
        }
    } else {
        Focusable(
            { editing = true }, modifier.height(height), shape = shape, scale = 1.03f, border = C.cream, borderWidth = 1.5.dp,
            color = Color.White.copy(alpha = 0.07f), focusedColor = Color.White.copy(alpha = 0.13f), focusRequester = box,
        ) { Inner(value, null) }
    }
}

// MARK: Theme

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(surface = C.bg, background = C.bg)) {
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))
