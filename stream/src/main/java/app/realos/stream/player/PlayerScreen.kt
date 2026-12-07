package app.realos.stream.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C as MediaC
import app.realos.stream.AppModel
import app.realos.stream.data.Fmt
import app.realos.stream.data.MediaRef
import app.realos.stream.data.PlayRequest
import app.realos.stream.ui.Corner
import app.realos.stream.ui.Display
import app.realos.stream.ui.C
import app.realos.stream.ui.CircleIconButton
import app.realos.stream.ui.FocusMemory
import app.realos.stream.ui.Ico
import app.realos.stream.ui.Layer
import app.realos.stream.ui.LocalOptions
import app.realos.stream.ui.Option
import app.realos.stream.ui.Pill
import app.realos.stream.ui.PillButton
import app.realos.stream.ui.ProgressBar
import app.realos.stream.ui.Spinner
import app.realos.stream.ui.Txt
import app.realos.stream.ui.focusSoon
import app.realos.stream.ui.tryFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Movies and episodes, full screen. Remote: OK play/pause, left/right skip 10s (hold to go faster),
 * up/down for the controls (audio, subtitles, next episode), Back to leave.
 */
@Composable
fun PlayerScreen(model: AppModel, request: PlayRequest, memory: FocusMemory) {
    val engine = rememberEngine("vod")
    val options = LocalOptions.current
    val scope = rememberCoroutineScope()
    val rootReq = remember { FocusRequester() }
    val playReq = remember { FocusRequester() }
    val retryReq = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var lastPoke by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    val saving = remember { arrayOfNulls<MediaRef>(2) } // [0] what's playing, [1] what comes next

    fun poke() {
        lastPoke = System.currentTimeMillis()
        chrome = true
    }

    fun save(commit: Boolean) {
        val ref = saving[0] ?: return
        val d = engine.player.duration
        if (d > 0) model.recordProgress(ref, engine.player.currentPosition / 1000.0, d / 1000.0, saving[1], commit)
    }

    LaunchedEffect(request.token) {
        save(true)
        saving[0] = request.ref
        saving[1] = request.upNext.firstOrNull()
        engine.load(request.url, request.ref, request.ref.subtitle, live = false, startMs = (request.startAt * 1000).toLong())
        poke()
        rootReq.focusSoon()
    }
    SideEffect {
        engine.onEnded = {
            val ref = saving[0]
            val d = engine.player.duration
            if (ref != null && d > 0) model.recordProgress(ref, d / 1000.0, d / 1000.0, saving[1], true)
            saving[0] = null
            if (model.autoplayNext && model.player?.upNext?.isNotEmpty() == true) model.playNext() else model.closePlayer()
        }
    }
    // Declared after the engine, so it runs before the engine is released.
    DisposableEffect(Unit) { onDispose { save(true) } }

    LaunchedEffect(Unit) {
        var ticks = 0
        while (true) {
            position = engine.player.currentPosition
            duration = engine.player.duration.coerceAtLeast(0)
            delay(500)
            if (++ticks % 20 == 0 && engine.playing) save(false)
            if (chrome && engine.playing && engine.error == null && System.currentTimeMillis() - lastPoke > 4500) {
                chrome = false
                rootReq.tryFocus()
            }
        }
    }
    // Try Again disappears once the stream recovers; take focus back before Compose hands it to the page underneath.
    LaunchedEffect(engine.error) { if (engine.error != null) retryReq.focusSoon() else rootReq.focusSoon() }

    BackHandler {
        if (!rootFocused && engine.error == null) {
            rootReq.tryFocus()
            chrome = false
        } else {
            model.closePlayer()
        }
    }

    fun step(repeat: Int) = when {
        repeat > 12 -> 60_000L
        repeat > 4 -> 30_000L
        else -> 10_000L
    }

    Layer(memory, trap = true, Modifier.background(Color.Black).onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        poke()
        when (e.key) {
            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { engine.toggle(); true }
            Key.MediaFastForward -> { engine.seekBy(30_000); true }
            Key.MediaRewind -> { engine.seekBy(-30_000); true }
            Key.MediaNext -> { if (request.upNext.isNotEmpty()) model.playNext(); true }
            else -> false
        }
    }) {
        // Holds focus while the controls are hidden and turns remote presses into player actions.
        Box(
            Modifier.fillMaxSize()
                .focusRequester(rootReq)
                .onFocusChanged { rootFocused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val repeat = e.nativeKeyEvent.repeatCount
                    when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (repeat == 0) engine.toggle(); true }
                        Key.DirectionLeft -> { engine.seekBy(-step(repeat)); true }
                        Key.DirectionRight -> { engine.seekBy(step(repeat)); true }
                        Key.DirectionUp, Key.DirectionDown -> {
                            scope.launch { playReq.focusSoon() }
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
        )
        VideoSurface(engine, Modifier.fillMaxSize())

        if (engine.buffering && engine.error == null) Spinner(Modifier.align(Alignment.Center), 44.dp)

        AnimatedVisibility(chrome || engine.error != null, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(130.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent))))
                Column(Modifier.padding(start = 48.dp, top = 28.dp, end = 48.dp)) {
                    Txt(request.ref.title, 18.sp, weight = FontWeight.Bold, maxLines = 1)
                    request.ref.subtitle?.let { Txt(it, 12.sp, weight = FontWeight.Medium, color = C.dim, maxLines = 1) }
                }
                if (engine.error == null) {
                    Controls(engine, request, model, position, duration, playReq, onAudio = {
                        val list = engine.tracks(MediaC.TRACK_TYPE_AUDIO)
                        options.show("Audio", *list.map { t -> Option((if (t.selected) "✓  " else "") + t.label) { engine.select(t) } }.toTypedArray())
                    }, onSubtitles = {
                        val list = engine.tracks(MediaC.TRACK_TYPE_TEXT)
                        val on = engine.subtitlesOn()
                        options.show(
                            "Subtitles",
                            Option((if (!on) "✓  " else "") + "Off") { engine.subtitlesOff() },
                            *list.map { t -> Option((if (on && t.selected) "✓  " else "") + t.label) { engine.select(t) } }.toTypedArray(),
                        )
                    }, onFocusLeaveUp = { rootReq.tryFocus() })
                }
            }
        }

        engine.error?.let { message ->
            Column(
                Modifier.align(Alignment.Center).widthIn(max = 420.dp)
                    .background(Color.Black.copy(alpha = 0.78f), Corner.panel).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Ico(Icons.Filled.Warning, C.gold, 30.dp)
                Txt("Can't play this", 20.sp, weight = FontWeight.Bold)
                Txt(message, 12.sp, color = C.dim, align = androidx.compose.ui.text.style.TextAlign.Center)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Try again", { engine.retry() }, focusRequester = retryReq)
                    PillButton("Close", { model.closePlayer() }, kind = Pill.Secondary)
                }
            }
        }
    }
}

@Composable
private fun Controls(
    engine: Engine,
    request: PlayRequest,
    model: AppModel,
    position: Long,
    duration: Long,
    playReq: FocusRequester,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onFocusLeaveUp: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                .padding(start = 48.dp, end = 48.dp, top = 50.dp, bottom = 28.dp)
                .onPreviewKeyEvent { e ->
                    // Up from the buttons hands the remote back to the video.
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) { onFocusLeaveUp(); true } else false
                },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (duration > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Txt(Fmt.clock(position / 1000), 15.sp, weight = FontWeight.SemiBold, family = Display, color = C.dim)
                    ProgressBar(position.toFloat() / duration, Modifier.weight(1f), height = 4.dp)
                    Txt("-" + Fmt.clock((duration - position) / 1000), 15.sp, weight = FontWeight.SemiBold, family = Display, color = C.dim)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircleIconButton(Icons.Filled.Replay10, { engine.seekBy(-10_000) }, size = 38.dp)
                CircleIconButton(if (engine.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, { engine.toggle() },
                    size = 46.dp, active = true, focusRequester = playReq)
                CircleIconButton(Icons.Filled.Forward10, { engine.seekBy(10_000) }, size = 38.dp)
                Spacer(Modifier.weight(1f))
                val audio = remember(engine.tracksVersion) { engine.tracks(MediaC.TRACK_TYPE_AUDIO).size }
                val subs = remember(engine.tracksVersion) { engine.tracks(MediaC.TRACK_TYPE_TEXT).size }
                if (audio > 1) CircleIconButton(Icons.Filled.GraphicEq, onAudio, size = 38.dp)
                if (subs > 0) {
                    CircleIconButton(Icons.Filled.ClosedCaption, onSubtitles, size = 38.dp, active = engine.subtitlesOn())
                }
                if (request.upNext.isNotEmpty()) {
                    PillButton("Next Episode", { model.playNext() }, icon = Icons.Filled.SkipNext, height = 38.dp)
                }
            }
        }
    }
}
