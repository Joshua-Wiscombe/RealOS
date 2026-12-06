@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.realos.stream.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerView
import app.realos.stream.StreamApp
import app.realos.stream.data.MediaRef
import app.realos.stream.data.XtreamClient
import java.util.Locale

/**
 * ExoPlayer plus a media session. The session is what puts the title and artwork on the RealOS launcher's
 * Now Playing card (and lets the system's media keys reach the player).
 */
class Engine(ctx: Context, sessionId: String) {
    val player: ExoPlayer
    private val session: MediaSession

    var error by mutableStateOf<String?>(null); private set
    var buffering by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    /** Bumped when the audio or subtitle tracks change, so menus re-read them. */
    var tracksVersion by mutableIntStateOf(0); private set
    var onEnded: (() -> Unit)? = null

    private class Load(val url: String, val meta: MediaMetadata, val live: Boolean)
    private var current: Load? = null
    private var triedTs = false
    private var resumeOnStart = false

    init {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(XtreamClient.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        // If a box's hardware decoder refuses a stream, try the next one (often the software decoder) before giving up.
        player = ExoPlayer.Builder(ctx, DefaultRenderersFactory(ctx).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) error = null
                if (state == Player.STATE_ENDED) onEnded?.invoke()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onTracksChanged(tracks: Tracks) {
                tracksVersion++
            }

            override fun onPlayerError(e: PlaybackException) {
                val c = current
                // Some providers only serve live channels as raw MPEG-TS; try that before giving up.
                if (c != null && c.live && !triedTs && c.url.endsWith(".m3u8")) {
                    triedTs = true
                    start(Load(c.url.removeSuffix(".m3u8") + ".ts", c.meta, true), 0)
                    return
                }
                buffering = false
                error = message(e)
            }
        })
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, StreamApp.host(ctx)).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(ctx, player).setId(sessionId).setSessionActivity(open).build()
    }

    fun load(url: String, ref: MediaRef, artist: String?, live: Boolean, startMs: Long = 0) {
        triedTs = false
        val art = (ref.backdrop ?: ref.image)?.let(Uri::parse)
        val meta = MediaMetadata.Builder().setTitle(ref.title).setArtist(artist).setArtworkUri(art).build()
        start(Load(url, meta, live), startMs)
    }

    private fun start(load: Load, startMs: Long) {
        current = load
        error = null
        val item = MediaItem.Builder().setUri(load.url).setMediaMetadata(load.meta).build()
        // Live streams start at the live edge (the default position), not at 0.
        if (startMs > 0) player.setMediaItem(item, startMs) else player.setMediaItem(item)
        player.prepare()
        player.playWhenReady = true
    }

    fun retry() {
        val c = current ?: return
        triedTs = false
        start(c, if (c.live) 0 else player.currentPosition)
    }

    fun stop() {
        current = null
        error = null
        player.stop()
        player.clearMediaItems()
    }

    fun toggle() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            if (current?.live == true) player.seekToDefaultPosition()
            player.play()
        }
    }

    fun seekBy(ms: Long) {
        val d = player.duration
        if (d <= 0) return
        player.seekTo((player.currentPosition + ms).coerceIn(0, d))
    }

    fun onStop() {
        resumeOnStart = player.playWhenReady
        player.pause()
    }

    fun onStart() {
        if (!resumeOnStart) return
        if (current?.live == true) player.seekToDefaultPosition()
        player.play()
    }

    fun release() {
        session.release()
        player.release()
    }

    // MARK: Audio and subtitle tracks

    class Track(val label: String, val group: Tracks.Group, val index: Int, val selected: Boolean)

    fun tracks(type: Int): List<Track> = player.currentTracks.groups
        .filter { it.type == type && it.isSupported }
        .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { i -> Track(label(g.getTrackFormat(i), i, type), g, i, g.isTrackSelected(i)) } }

    fun subtitlesOn() = player.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }

    fun select(t: Track) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(t.group.type, false)
            .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index))
            .build()
    }

    fun subtitlesOff() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    private fun label(f: Format, i: Int, type: Int): String {
        val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }?.let { Locale.forLanguageTag(it).displayLanguage }
        val base = f.label ?: lang ?: "Track ${i + 1}"
        val extra = if (type == C.TRACK_TYPE_AUDIO) when (f.channelCount) {
            6 -> " · 5.1"
            8 -> " · 7.1"
            else -> ""
        } else ""
        return base + extra
    }

    companion object {
        fun message(e: PlaybackException): String {
            val http = generateSequence(e as Throwable) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
            return when {
                http != null && (http.responseCode == 401 || http.responseCode == 403) ->
                    "Your provider refused this stream (HTTP ${http.responseCode}). Your account may be using all its screens."
                http != null && http.responseCode == 404 -> "This stream isn't on your provider's server any more (HTTP 404)."
                http != null -> "Your provider's server answered HTTP ${http.responseCode}."
                e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Couldn't reach the stream. The channel may be offline, or check the TV's internet."
                e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    e.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                    "This TV can't play this video format."
                else -> "Playback stopped (${e.errorCodeName})."
            }
        }
    }
}

/** An engine that lives as long as the calling screen and pauses when the TV leaves the app. */
@Composable
fun rememberEngine(sessionId: String): Engine {
    val ctx = LocalContext.current.applicationContext
    val engine = remember { Engine(ctx, sessionId) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, engine) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> engine.onStop()
                Lifecycle.Event.ON_START -> engine.onStart()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            engine.release()
        }
    }
    return engine
}

@Composable
fun VideoSurface(engine: Engine, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { c ->
            PlayerView(c).apply {
                useController = false
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                // The remote talks to Compose, never to this view.
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                keepScreenOn = true
                player = engine.player
            }
        },
        modifier = modifier,
        onRelease = { it.player = null },
    )
}
