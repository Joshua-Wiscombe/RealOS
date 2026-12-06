package app.realos.launcher

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel

/** What another app is playing, read from its media session. */
class Playing(
    val pkg: String,
    val app: String,
    val title: String,
    val artist: String?,
    val art: ImageBitmap?,
    val isPlaying: Boolean,
    private val controller: MediaController,
) {
    fun toggle() = if (isPlaying) controller.transportControls.pause() else controller.transportControls.play()

    /** Back to the app that's playing, on the screen its session points at. */
    fun open(ctx: Context) {
        val sent = runCatching { controller.sessionActivity?.send(); controller.sessionActivity != null }.getOrDefault(false)
        if (!sent) ctx.packageManager.getLeanbackLaunchIntentForPackage(pkg)?.let { runCatching { ctx.startActivity(it) } }
    }
}

/**
 * Follows other apps' media sessions while the home screen is showing. Needs notification access for
 * [MediaListener] (granted once, see the README); without it [available] stays false and the card just doesn't show.
 */
class NowPlayingModel(app: Application) : AndroidViewModel(app) {
    var current by mutableStateOf<Playing?>(null); private set
    var available by mutableStateOf(false); private set

    private val handler = Handler(Looper.getMainLooper())
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val listenerName = ComponentName(app, MediaListener::class.java)
    private var watched = emptyList<MediaController>()

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = pick()
        override fun onMetadataChanged(metadata: MediaMetadata?) = pick()
        override fun onSessionDestroyed() = refresh()
    }
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { refresh() }

    fun start() {
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, listenerName, handler)
            available = true
            refresh()
        } catch (e: SecurityException) {
            available = false
        }
    }

    fun stop() {
        runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChanged) }
        watched.forEach { it.unregisterCallback(callback) }
        watched = emptyList()
    }

    private fun refresh() {
        watched.forEach { it.unregisterCallback(callback) }
        val own = getApplication<Application>().packageName
        watched = runCatching { manager.getActiveSessions(listenerName) }.getOrDefault(emptyList()).filter { it.packageName != own }
        watched.forEach { it.registerCallback(callback, handler) }
        pick()
    }

    /** Whatever is playing; failing that, the first paused session that still says what it was playing. */
    private fun pick() {
        val c = watched.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: watched.firstOrNull { it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != null && it.playbackState?.state == PlaybackState.STATE_PAUSED }
        current = c?.let { describe(it) }
    }

    private fun describe(c: MediaController): Playing? {
        val m = c.metadata ?: return null
        val title = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
        val artist = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: m.getString(MediaMetadata.METADATA_KEY_ARTIST)
        val art: Bitmap? = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val pm = getApplication<Application>().packageManager
        val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString() }.getOrDefault(c.packageName)
        return Playing(c.packageName, label, title, artist, art?.asImageBitmap(), c.playbackState?.state == PlaybackState.STATE_PLAYING, c)
    }

    override fun onCleared() = stop()
}
