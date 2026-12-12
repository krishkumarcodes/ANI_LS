package com.example

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.api.HttpDebugLog
import com.example.data.api.NetworkClient
import com.example.data.api.NetworkMonitor
import com.example.data.local.AniLsDatabase
import com.example.data.local.SettingsRepository
import com.example.data.repository.AnimeRepository
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var currentCacheLimitMb: Int = 120

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        NetworkMonitor.init(this)
        database = AniLsDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        animeRepository = AnimeRepository(database.apiCacheDao())
        libraryRepository = LibraryRepository(
            libraryDao = database.libraryDao(),
            recentSearchDao = database.recentSearchDao(),
            watchActivityDao = database.watchActivityDao()
        )

        appScope.launch {
            settingsRepository.settingsFlow
                .map { it.imageCacheMb }
                .distinctUntilChanged()
                .collect { limitMb ->
                    if (limitMb != currentCacheLimitMb) {
                        currentCacheLimitMb = limitMb
                        runCatching { Coil.setImageLoader(buildImageLoader(limitMb)) }
                    }
                }
        }
    }

    override fun newImageLoader(): ImageLoader = buildImageLoader(currentCacheLimitMb)

    private fun buildImageLoader(limitMb: Int): ImageLoader {
        val builder = ImageLoader.Builder(this)
            .okHttpClient { NetworkClient.imageOkHttp }
            .allowRgb565(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.18)
                    .build()
            }
            .crossfade(true)

        runCatching {
            val dir = File(cacheDir, POSTER_CACHE_DIR).apply { mkdirs() }
            DiskCache.Builder()
                .directory(dir)
                .maxSizeBytes(limitMb.toLong() * 1024L * 1024L)
                .build()
        }.getOrNull()?.let { cache ->
            builder.diskCache { cache }
        }
        return builder.build()
    }

    fun getImageCacheBytes(): Long {
        val dir = File(cacheDir, POSTER_CACHE_DIR)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clearImageCache() {
        runCatching {
            val loader = Coil.imageLoader(this)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
    }

    private fun installCrashRecorder() {
        val prefs = getSharedPreferences("anils_crash_log", MODE_PRIVATE)
        val previous = prefs.getString("last_crash", null)
        if (!previous.isNullOrBlank()) {
            HttpDebugLog.recordError("PREV CRASH: $previous")
            prefs.edit().remove("last_crash").apply()
        }
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val msg = "${throwable.javaClass.simpleName}: ${throwable.message}".take(180)
                prefs.edit().putString("last_crash", msg).commit()
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        const val POSTER_CACHE_DIR = "anils_poster_cache"
    }
}
