package com.example.data.repository

import android.util.LruCache
import com.example.data.api.AniListProvider
import com.example.data.api.JikanProvider
import com.example.data.api.KitsuProvider
import com.example.data.api.TerminalApiException
import com.example.data.local.ApiCacheDao
import com.example.data.local.ApiCacheEntity
import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.CrossSourceScores
import com.example.data.model.PageResult
import com.example.data.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class AnimeRepository(private val apiCacheDao: ApiCacheDao) {

    companion object {
        private const val LIST_STALE_MS = 10 * 60 * 1000L // 10 min
        private const val DETAIL_STALE_MS = 60 * 60 * 1000L // 60 min
        private const val GENRES_STALE_MS = 24 * 60 * 60 * 1000L // 24 hours
        private const val DEGRADED_COOLDOWN_MS = 45 * 1000L // 45 sec circuit breaker
    }

    private data class MemEntry<T>(val value: T, val cachedAtMs: Long)

    private val listMemCache = LruCache<String, MemEntry<PageResult<Anime>>>(48)
    private val detailMemCache = LruCache<String, MemEntry<Anime>>(48)
    private val schedMemCache = LruCache<String, MemEntry<List<AiringScheduleItem>>>(24)
    private val genresMemCache = ConcurrentHashMap<AnimeSource, MemEntry<List<String>>>()

    private val failureTimestamps = ConcurrentHashMap<AnimeSource, Long>()
    private val _serverHealth = MutableStateFlow<Map<AnimeSource, Boolean?>>(
        mapOf(
            AnimeSource.ANILIST to null,
            AnimeSource.JIKAN to null,
            AnimeSource.KITSU to null
        )
    )
    val serverHealth: StateFlow<Map<AnimeSource, Boolean?>> = _serverHealth.asStateFlow()

    fun resetSourceHealth(source: AnimeSource? = null) {
        if (source == null) {
            failureTimestamps.clear()
            _serverHealth.value = mapOf(
                AnimeSource.ANILIST to null,
                AnimeSource.JIKAN to null,
                AnimeSource.KITSU to null
            )
        } else {
            failureTimestamps.remove(source)
            _serverHealth.value = _serverHealth.value.toMutableMap().apply { put(source, null) }
        }
    }

    private fun recordSuccess(source: AnimeSource) {
        failureTimestamps.remove(source)
        val cur = _serverHealth.value
        if (cur[source] != true) {
            _serverHealth.value = cur.toMutableMap().apply { put(source, true) }
        }
    }

    private fun recordFailure(source: AnimeSource) {
        failureTimestamps[source] = System.currentTimeMillis()
        val cur = _serverHealth.value
        if (cur[source] != false) {
            _serverHealth.value = cur.toMutableMap().apply { put(source, false) }
        }
    }

    private fun isDegraded(source: AnimeSource): Boolean {
        val ts = failureTimestamps[source] ?: return false
        val active = System.currentTimeMillis() - ts < DEGRADED_COOLDOWN_MS
        if (!active) failureTimestamps.remove(source)
        return active
    }

    suspend fun pingAllSources(): Map<AnimeSource, Boolean> = coroutineScope {
        failureTimestamps.clear()
        val al = async {
            val ok = withTimeoutOrNull(4500L) { AniListProvider.ping() } ?: false
            if (ok) recordSuccess(AnimeSource.ANILIST) else recordFailure(AnimeSource.ANILIST)
            ok
        }
        val mal = async {
            val ok = withTimeoutOrNull(4500L) { JikanProvider.ping() } ?: false
            if (ok) recordSuccess(AnimeSource.JIKAN) else recordFailure(AnimeSource.JIKAN)
            ok
        }
        val kt = async {
            val ok = withTimeoutOrNull(4500L) { KitsuProvider.ping() } ?: false
            if (ok) recordSuccess(AnimeSource.KITSU) else recordFailure(AnimeSource.KITSU)
            ok
        }
        val map = mapOf(
            AnimeSource.ANILIST to al.await(),
            AnimeSource.JIKAN to mal.await(),
            AnimeSource.KITSU to kt.await()
        )
        _serverHealth.value = map.mapValues { it.value }
        map
    }

    suspend fun browse(
        source: AnimeSource,
        filter: AnimeFilter,
        page: Int = 1,
        showAdult: Boolean = false,
        allowFallback: Boolean = true,
        forceRefresh: Boolean = false
    ): PageResult<Anime> {
        val key = "browse:${source.name}:${filterCacheKey(filter)}:p=$page:a=$showAdult"
        if (!forceRefresh) {
            listMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < LIST_STALE_MS) {
                    return mem.value
                }
            }
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < LIST_STALE_MS) {
                val (items, hasNext, actualSrc) = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.jsonStringToList(cached.payloadJson)
                }
                val result = PageResult(items, hasNext, actualSrc, isFallback = actualSrc != source)
                listMemCache.put(key, MemEntry(result, cached.updatedAtMs))
                return result
            }
        } else {
            resetSourceHealth(source)
        }

        val order = orderedCandidates(source, allowFallback, forceRefresh)
        var lastError: Exception? = null
        for (candidate in order) {
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, page, 20, showAdult)
                    AnimeSource.JIKAN -> JikanProvider.browse(filter, page, 20, showAdult)
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, page, 20, showAdult)
                }
                recordSuccess(candidate)
                val tagged = result.copy(isFallback = candidate != source)
                if (tagged.items.isNotEmpty()) {
                    listMemCache.put(key, MemEntry(tagged, System.currentTimeMillis()))
                    val payload = withContext(Dispatchers.Default) {
                        AnimeJsonMapper.listToJsonString(
                            tagged.items,
                            tagged.hasNextPage,
                            tagged.actualSource
                        )
                    }
                    apiCacheDao.put(
                        ApiCacheEntity(
                            cacheKey = key,
                            payloadJson = payload,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
                return tagged
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordFailure(candidate)
                lastError = e
            }
        }

        val stale = apiCacheDao.get(key)
        if (stale != null) {
            val (items, hasNext, actualSrc) = withContext(Dispatchers.Default) {
                AnimeJsonMapper.jsonStringToList(stale.payloadJson)
            }
            return PageResult(
                items = items,
                hasNextPage = hasNext,
                actualSource = actualSrc,
                isFallback = actualSrc != source,
                isCachedOffline = true
            )
        }
        throw (lastError ?: TerminalApiException(0, "ERR NET // ALL SOURCES UNAVAILABLE"))
    }

    suspend fun getSeasonal(
        source: AnimeSource,
        season: String,
        year: Int,
        showAdult: Boolean = false,
        allowFallback: Boolean = true,
        forceRefresh: Boolean = false
    ): PageResult<Anime> {
        val key = "seasonal:${source.name}:$season:$year:$showAdult"
        if (!forceRefresh) {
            listMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < LIST_STALE_MS) {
                    return mem.value
                }
            }
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < LIST_STALE_MS) {
                val (items, hasNext, actualSrc) = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.jsonStringToList(cached.payloadJson)
                }
                val result = PageResult(items, hasNext, actualSrc, isFallback = actualSrc != source)
                listMemCache.put(key, MemEntry(result, cached.updatedAtMs))
                return result
            }
        } else {
            resetSourceHealth(source)
        }

        val filter = AnimeFilter(season = season, year = year, sort = SortOption.POPULARITY)
        val order = orderedCandidates(source, allowFallback, forceRefresh)
        var lastError: Exception? = null
        for (candidate in order) {
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, 1, 12, showAdult)
                    AnimeSource.JIKAN -> {
                        val requested = JikanProvider.getSeason(year, season, 1)
                        if (requested.items.isNotEmpty()) requested else JikanProvider.getSeasonNow(1)
                    }
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, 1, 12, showAdult)
                }
                recordSuccess(candidate)
                if (result.items.isNotEmpty()) {
                    val tagged = result.copy(isFallback = candidate != source)
                    listMemCache.put(key, MemEntry(tagged, System.currentTimeMillis()))
                    val payload = withContext(Dispatchers.Default) {
                        AnimeJsonMapper.listToJsonString(
                            tagged.items,
                            tagged.hasNextPage,
                            tagged.actualSource
                        )
                    }
                    apiCacheDao.put(
                        ApiCacheEntity(
                            cacheKey = key,
                            payloadJson = payload,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    return tagged
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordFailure(candidate)
                lastError = e
            }
        }

        val stale = apiCacheDao.get(key)
        if (stale != null) {
            val (items, hasNext, actualSrc) = withContext(Dispatchers.Default) {
                AnimeJsonMapper.jsonStringToList(stale.payloadJson)
            }
            return PageResult(
                items = items,
                hasNextPage = hasNext,
                actualSource = actualSrc,
                isFallback = actualSrc != source,
                isCachedOffline = true
            )
        }
        throw (lastError ?: TerminalApiException(0, "ERR NET // SEASONAL FETCH FAILED"))
    }

    suspend fun getDetail(
        source: AnimeSource,
        id: String,
        forceRefresh: Boolean = false
    ): Pair<Anime, Boolean> {
        val key = "detail:${source.name}:$id"
        if (!forceRefresh) {
            detailMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < DETAIL_STALE_MS) {
                    return mem.value to false
                }
            }
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < DETAIL_STALE_MS) {
                val anime = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.jsonToAnime(JSONObject(cached.payloadJson))
                }
                detailMemCache.put(key, MemEntry(anime, cached.updatedAtMs))
                return anime to false
            }
        }

        try {
            val anime = when (source) {
                AnimeSource.ANILIST -> AniListProvider.getDetail(id.toInt())
                AnimeSource.JIKAN -> JikanProvider.getDetail(id.toInt())
                AnimeSource.KITSU -> KitsuProvider.getDetail(id)
            }
            recordSuccess(source)
            detailMemCache.put(key, MemEntry(anime, System.currentTimeMillis()))
            val jsonStr = withContext(Dispatchers.Default) {
                AnimeJsonMapper.animeToJson(anime).toString()
            }
            apiCacheDao.put(
                ApiCacheEntity(
                    cacheKey = key,
                    payloadJson = jsonStr,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            return anime to false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recordFailure(source)
            val stale = apiCacheDao.get(key)
            if (stale != null) {
                val anime = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.jsonToAnime(JSONObject(stale.payloadJson))
                }
                return anime to true
            }
            throw e
        }
    }

    suspend fun getCrossSourceScores(anime: Anime): CrossSourceScores = coroutineScope {
        val alDeferred = async {
            when {
                anime.source == AnimeSource.ANILIST -> anime.score
                anime.anilistId != null -> try {
                    AniListProvider.getDetail(anime.anilistId).score
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                else -> {
                    val query = anime.title.romaji ?: anime.title.english
                    if (query != null) {
                        try {
                            AniListProvider.browse(AnimeFilter(query = query), page = 1, perPage = 3)
                                .items.firstOrNull()?.score
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    } else null
                }
            }
        }

        val malDeferred = async {
            when {
                anime.source == AnimeSource.JIKAN -> anime.score
                isDegraded(AnimeSource.JIKAN) -> null
                anime.malId != null -> try {
                    JikanProvider.getScoreQuick(anime.malId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                else -> {
                    val query = anime.title.romaji ?: anime.title.english
                    if (query != null) {
                        try {
                            JikanProvider.browse(AnimeFilter(query = query), page = 1, limit = 3)
                                .items.firstOrNull()?.score
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    } else null
                }
            }
        }

        val kitsuDeferred = async {
            when {
                anime.source == AnimeSource.KITSU -> anime.score
                anime.malId != null -> try {
                    KitsuProvider.findByMalId(anime.malId)?.score
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                else -> {
                    val query = anime.title.romaji ?: anime.title.english
                    if (query != null) {
                        try {
                            KitsuProvider.browse(AnimeFilter(query = query), page = 1, limit = 3)
                                .items.firstOrNull()?.score
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    } else null
                }
            }
        }

        CrossSourceScores(
            anilistScore = alDeferred.await(),
            malScore = malDeferred.await(),
            kitsuScore = kitsuDeferred.await(),
            loading = false
        )
    }

    suspend fun getWeeklySchedule(
        source: AnimeSource,
        startEpochSec: Long,
        endEpochSec: Long,
        weekdayName: String,
        allowFallback: Boolean = true,
        forceRefresh: Boolean = false
    ): Pair<List<AiringScheduleItem>, Boolean> {
        val effectiveSrc = if (source == AnimeSource.KITSU) AnimeSource.ANILIST else source
        val key = "sched:${effectiveSrc.name}:$startEpochSec:$endEpochSec:$weekdayName"
        if (!forceRefresh) {
            schedMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < LIST_STALE_MS) {
                    return mem.value to false
                }
            }
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < LIST_STALE_MS) {
                val items = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.jsonToScheduleList(cached.payloadJson)
                }
                schedMemCache.put(key, MemEntry(items, cached.updatedAtMs))
                return items to false
            }
        } else {
            resetSourceHealth(effectiveSrc)
        }

        val baseOrder = if (allowFallback) {
            if (effectiveSrc == AnimeSource.JIKAN) listOf(AnimeSource.JIKAN, AnimeSource.ANILIST)
            else listOf(AnimeSource.ANILIST, AnimeSource.JIKAN)
        } else listOf(effectiveSrc)

        val order = if (!forceRefresh && allowFallback) {
            val healthy = baseOrder.filterNot { isDegraded(it) }
            val degraded = baseOrder.filter { isDegraded(it) }
            healthy + degraded
        } else baseOrder

        var lastError: Exception? = null
        for (candidate in order) {
            try {
                val items = when (candidate) {
                    AnimeSource.ANILIST, AnimeSource.KITSU -> AniListProvider.getAiringSchedule(startEpochSec, endEpochSec)
                    AnimeSource.JIKAN -> JikanProvider.getScheduleForWeekday(weekdayName)
                }
                recordSuccess(candidate)
                schedMemCache.put(key, MemEntry(items, System.currentTimeMillis()))
                val jsonStr = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.scheduleListToJson(items)
                }
                apiCacheDao.put(
                    ApiCacheEntity(
                        cacheKey = key,
                        payloadJson = jsonStr,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                return items to false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordFailure(candidate)
                lastError = e
            }
        }

        val stale = apiCacheDao.get(key)
        if (stale != null) {
            val items = withContext(Dispatchers.Default) {
                AnimeJsonMapper.jsonToScheduleList(stale.payloadJson)
            }
            return items to true
        }
        throw (lastError ?: TerminalApiException(0, "ERR NET // SCHEDULE UNAVAILABLE"))
    }

    suspend fun getGenres(source: AnimeSource): List<String> {
        genresMemCache[source]?.let { mem ->
            if (System.currentTimeMillis() - mem.cachedAtMs < GENRES_STALE_MS) {
                return mem.value
            }
        }
        val key = "genres:${source.name}"
        val cached = apiCacheDao.get(key)
        if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < GENRES_STALE_MS) {
            val arr = JSONArray(cached.payloadJson)
            val list = List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
            if (list.isNotEmpty()) {
                genresMemCache[source] = MemEntry(list, cached.updatedAtMs)
                return list
            }
        }
        val list = try {
            when (source) {
                AnimeSource.ANILIST -> AniListProvider.getGenres()
                AnimeSource.JIKAN -> JikanProvider.getGenres()
                AnimeSource.KITSU -> KitsuProvider.getGenres()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            listOf(
                "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
                "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life",
                "Sports", "Supernatural", "Thriller"
            )
        }
        if (list.isNotEmpty()) {
            genresMemCache[source] = MemEntry(list, System.currentTimeMillis())
            apiCacheDao.put(
                ApiCacheEntity(
                    cacheKey = key,
                    payloadJson = JSONArray(list).toString(),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
        return list
    }

    suspend fun getRandomPopular(source: AnimeSource, showAdult: Boolean): Anime? {
        for (candidate in orderedCandidates(source, allowFallback = true, forceRefresh = false)) {
            try {
                val pick = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.getRandomPopular(showAdult)
                    AnimeSource.JIKAN -> JikanProvider.getRandomPopular()
                    AnimeSource.KITSU -> KitsuProvider.getRandomPopular()
                }
                if (pick != null) {
                    recordSuccess(candidate)
                    return pick
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                recordFailure(candidate)
            }
        }
        return null
    }

    suspend fun clearCache() {
        listMemCache.evictAll()
        detailMemCache.evictAll()
        schedMemCache.evictAll()
        genresMemCache.clear()
        apiCacheDao.clearAll()
    }

    private fun orderedCandidates(
        primary: AnimeSource,
        allowFallback: Boolean,
        forceRefresh: Boolean
    ): List<AnimeSource> {
        if (!allowFallback) return listOf(primary)
        val base = when (primary) {
            AnimeSource.ANILIST -> listOf(AnimeSource.ANILIST, AnimeSource.KITSU, AnimeSource.JIKAN)
            AnimeSource.JIKAN -> listOf(AnimeSource.JIKAN, AnimeSource.ANILIST, AnimeSource.KITSU)
            AnimeSource.KITSU -> listOf(AnimeSource.KITSU, AnimeSource.ANILIST, AnimeSource.JIKAN)
        }
        if (forceRefresh) return base
        val healthy = base.filterNot { isDegraded(it) }
        val degraded = base.filter { isDegraded(it) }
        return healthy + degraded
    }

    private fun filterCacheKey(f: AnimeFilter): String {
        val q = f.query.trim().lowercase()
        val g = f.genres.map { it.trim().lowercase() }.sorted().joinToString(",")
        return "q=$q|f=${f.format ?: ""}|st=${f.status ?: ""}|se=${f.season ?: ""}|y=${f.year ?: ""}|g=$g|s=${f.sort.name}|m=${f.minScore}"
    }
}
