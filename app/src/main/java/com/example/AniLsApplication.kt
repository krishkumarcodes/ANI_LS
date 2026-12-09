package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.AniLsDatabase
import com.example.data.local.SettingsRepository
import com.example.data.repository.AnimeRepository
import com.example.data.repository.LibraryRepository
import java.io.File

class AniLsApplication : Application(), ImageLoaderFactory {

    lateinit var database: AniLsDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var animeRepository: AnimeRepository
        private set
    lateinit var libraryRepository: LibraryRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = AniLsDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        animeRepository = AnimeRepository(database.apiCacheDao())
        libraryRepository = LibraryRepository(
            libraryDao = database.libraryDao(),
            recentSearchDao = database.recentSearchDao(),
            watchActivityDao = database.watchActivityDao()
        )
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { com.example.data.api.NetworkClient.okHttp }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "anils_poster_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
