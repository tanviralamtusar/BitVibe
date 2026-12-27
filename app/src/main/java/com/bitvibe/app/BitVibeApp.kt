package com.bitvibe.app

import android.app.ActivityManager
import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.bitvibe.app.data.art.AlbumArtFetcher
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class BitVibeApp : Application(), ImageLoaderFactory {

    // Every AsyncImage uses this loader; it adds per-track album art (`bitvibe-art://` URIs).
    override fun newImageLoader(): ImageLoader {
        val lowRam = (getSystemService(ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        return ImageLoader.Builder(this)
            .components { add(AlbumArtFetcher.Factory(this@BitVibeApp)) }
            .crossfade(true)
            // Covers have no transparency: 16-bit pixels halve their memory where that's safe.
            .allowRgb565(true)
            // Keep fewer decoded covers around (Coil's default is a quarter of the app's memory).
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (lowRam) 0.10 else 0.15)
                    .build()
            }
            .build()
    }
}
