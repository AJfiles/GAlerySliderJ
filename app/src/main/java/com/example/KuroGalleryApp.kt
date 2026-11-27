package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.core.notifications.SyncNotificationManager

class KuroGalleryApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        SyncNotificationManager.ensureChannels(this)
    }

    override fun newImageLoader(): ImageLoader {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice ?: false
        val memoryPercent = if (isLowRam) 0.14 else 0.25
        val diskBytes = if (isLowRam) 96L * 1024L * 1024L else 256L * 1024L * 1024L

        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memoryPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_media_cache"))
                    .maxSizeBytes(diskBytes)
                    .build()
            }
            .crossfade(140)
            .respectCacheHeaders(false)
            .build()
    }
}
