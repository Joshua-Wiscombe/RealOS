package app.realos.stream.player

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import app.realos.stream.StreamActivity
import app.realos.stream.StreamApp
import app.realos.stream.data.MediaKind
import app.realos.stream.data.MediaRef
import app.realos.stream.data.Store
import app.realos.stream.data.WatchProgress
import java.util.concurrent.Executors

/**
 * Mirrors Continue Watching into Android TV's "Watch Next" list. Google TV's home row and the RealOS
 * launcher's shelf both read that list, so a half-watched movie shows up on the home screen.
 * Devices without the TV provider (some Fire TVs) just skip it.
 */
object WatchNext {
    private val executor = Executors.newSingleThreadExecutor()
    private const val PREFS = "watchnext"

    fun sync(ctx: Context, changed: List<WatchProgress>) {
        val app = ctx.applicationContext
        executor.execute { for (p in changed) runCatching { upsert(app, p) } }
    }

    fun remove(ctx: Context, refs: List<MediaRef>) {
        val app = ctx.applicationContext
        executor.execute {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            for (r in refs) {
                val id = prefs.getLong(r.id, -1L)
                if (id >= 0) runCatching { app.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(id), null, null) }
                prefs.edit().remove(r.id).apply()
            }
        }
    }

    private fun upsert(ctx: Context, p: WatchProgress) {
        val kind = p.ref.kind
        if (kind != MediaKind.movie && kind != MediaKind.episode) return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getLong(p.id, -1L)
        if (!p.isResumable) {
            if (existing >= 0) ctx.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(existing), null, null)
            prefs.edit().remove(p.id).apply()
            return
        }
        val intent = Intent(ctx, StreamApp.host(ctx))
            .putExtra(StreamActivity.EXTRA_REF, Store.json.encodeToString(MediaRef.serializer(), p.ref))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val episode = kind == MediaKind.episode
        val builder = WatchNextProgram.Builder()
        builder.setType(if (episode) TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE else TvContractCompat.WatchNextPrograms.TYPE_MOVIE)
            .setWatchNextType(if (p.queued) TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT else TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
            .setLastEngagementTimeUtcMillis(p.updated)
            .setTitle(p.ref.title)
            .setInternalProviderId(p.id)
            .setIntent(intent)
        if (episode) builder.setEpisodeTitle(p.ref.subtitle)
        val art = if (episode) p.ref.backdrop ?: p.ref.image else p.ref.image
        if (art != null) {
            builder.setPosterArtUri(Uri.parse(art))
            builder.setPosterArtAspectRatio(
                if (episode) TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9 else TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3
            )
        }
        if (p.duration > 0) {
            builder.setDurationMillis((p.duration * 1000).toInt())
            builder.setLastPlaybackPositionMillis((p.position * 1000).toInt())
        }
        val values = builder.build().toContentValues()
        if (existing >= 0 && ctx.contentResolver.update(TvContractCompat.buildWatchNextProgramUri(existing), values, null, null) > 0) return
        val uri = ctx.contentResolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, values) ?: return
        prefs.edit().putLong(p.id, ContentUris.parseId(uri)).apply()
    }
}
