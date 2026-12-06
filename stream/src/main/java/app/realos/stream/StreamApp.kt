package app.realos.stream

import android.app.Activity
import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

open class StreamApp : Application(), ImageLoaderFactory {
    /** The screen that Now Playing and the TV's Watch Next row open. The RealOS launcher points it at itself. */
    open val hostActivity: Class<out Activity> get() = StreamActivity::class.java

    // Providers' artwork servers often send no-cache headers; ignoring them keeps posters from reloading on every scroll.
    override fun newImageLoader() = ImageLoader.Builder(this)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(300L * 1024 * 1024).build() }
        .respectCacheHeaders(false)
        .crossfade(true)
        .build()

    companion object {
        fun host(ctx: Context): Class<out Activity> = (ctx.applicationContext as StreamApp).hostActivity
    }
}
