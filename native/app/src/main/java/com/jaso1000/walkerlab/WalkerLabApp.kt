package com.jaso1000.walkerlab

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Http
import okio.Path.Companion.toOkioPath

class WalkerLabApp : Application(), SingletonImageLoader.Factory {
    val state: AppState by lazy { AppState(this) }

    override fun onCreate() {
        super.onCreate()
        Http.init(this)
        // Off the main thread: it reads what's saved.
        kotlin.concurrent.thread { runCatching { CheckJob.schedule(this) } }
    }

    // One shared OkHttp client, a memory cache sized to the device, a disk cache so posters come back
    // instantly next launch, and no crossfade (it costs frames on TV boxes).
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images").toOkioPath()).maxSizeBytes(300L * 1024 * 1024).build() }
            .crossfade(false)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Http.client })) }
            .build()
}
