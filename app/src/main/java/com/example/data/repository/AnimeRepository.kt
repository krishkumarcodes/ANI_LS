package com.example.data.repository

import android.util.LruCache
import com.example.data.api.AniListProvider
import com.example.data.api.HttpDebugLog
import com.example.data.api.JikanProvider
import com.example.data.api.KitsuProvider
import com.example.data.api.NetworkMonitor
import com.example.data.api.RequestPriority
import com.example.data.api.TerminalApiException
import com.example.data.local.ApiCacheDao
import com.example.data.local.ApiCacheEntity
import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.CrossSourceScores
import com.example.data.model.DetailSection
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
import java.util.concurrent.atomic.AtomicInteger

class AnimeRepository(private val apiCacheDao: ApiCacheDao) {

    companion object {
        private const val CACHE_BUSTER = "v2"
        private const val MAX_DB_CACHE_ROWS = 150

        private const val LIST_STALE_MS = 15 * 60 * 1000L // 15 min
        private const val SEARCH_STALE_MS = 5 * 60 * 1000L // 5 min
        private const val SEASONAL_STALE_MS = 6 * 60 * 60 * 1000L // 6 hours
        private const val SCHEDULE_STALE_MS = 30 * 60 * 1000L // 30 min
        private const val DETAIL_STALE_MS = 24 * 60 * 60 * 1000L // 24 hours
        private const val GENRES_STALE_MS = 7 * 24 * 60 * 60 * 1000L // 7 days

        private const val CIRCUIT_FAILURE_THRESHOLD = 3
        private const val DEGRADED_COOLDOWN_MS = 60 * 1000L // 60 sec cooldown
    }

    private data class MemEntry<T>(val value: T, val cachedAtMs: Long)

    private val listMemCache = LruCache<String, MemEntry<PageResult<Anime>>>(56)
    private val detailMemCache = LruCache<String, MemEntry<Anime>>(48)
    private val schedMemCache = LruCache<String, MemEntry<List<AiringScheduleItem>>>(24)
    private val crossScoreMemCache = LruCache<String, MemEntry<CrossSourceScores>>(32)
    private val genresMemCache = ConcurrentHashMap<AnimeSource, MemEntry<List<String>>>()

    private val consecutiveFailures = ConcurrentHashMap<AnimeSource, AtomicInteger>()
    private val degradedUntilMs = ConcurrentHashMap<AnimeSource, Long>()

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
            consecutiveFailures.clear()
            degradedUntilMs.clear()
            _serverHealth.value = mapOf(
                AnimeSource.ANILIST to null,
                AnimeSource.JIKAN to null,
                AnimeSource.KITSU to null
            )
        } else {
            consecutiveFailures.remove(source)
            degradedUntilMs.remove(source)
            _serverHealth.value = _serverHealth.value.toMutableMap().apply { put(source, null) }
        }
    }

    private fun recordSuccess(source: AnimeSource) {
        consecutiveFailures[source]?.set(0)
        degradedUntilMs.remove(source)
        val cur = _serverHealth.value
        if (cur[source] != true) {
            _serverHealth.value = cur.toMutableMap().apply { put(source, true) }
        }
    }

    private fun recordFailure(source: AnimeSource) {
        val count = consecutiveFailures.getOrPut(source) { AtomicInteger(0) }.incrementAndGet()
        if (count >= CIRCUIT_FAILURE_THRESHOLD) {
            degradedUntilMs[source] = System.currentTimeMillis() + DEGRADED_COOLDOWN_MS
        }
        val cur = _serverHealth.value
        if (cur[source] != false) {
            _serverHealth.value = cur.toMutableMap().apply { put(source, false) }
        }
    }

    private fun isDegraded(source: AnimeSource): Boolean {
        val until = degradedUntilMs[source] ?: return false
        val now = System.currentTimeMillis()
        if (now >= until) {
            // Half-open state: allow a single probe request
            degradedUntilMs.remove(source)
            consecutiveFailures[source]?.set(CIRCUIT_FAILURE_THRESHOLD - 1)
            return false
        }
        return true
    }

    suspend fun pingAllSources(onPartialUpdate: ((Map<AnimeSource, Boolean?>) -> Unit)? = null): Map<AnimeSource, Boolean> =
        coroutineScope {
            resetSourceHealth(null)
            val resultMap = ConcurrentHashMap<AnimeSource, Boolean>()
            val jobs = listOf(
                async {
                    val ok = withTimeoutOrNull(1400L) { AniListProvider.ping() } ?: false
                    if (ok) recordSuccess(AnimeSource.ANILIST) else {
                        degradedUntilMs[AnimeSource.ANILIST] = System.currentTimeMillis() + DEGRADED_COOLDOWN_MS
                        _serverHealth.value = _serverHealth.value.toMutableMap().apply { put(AnimeSource.ANILIST, false) }
                    }
                    resultMap[AnimeSource.ANILIST] = ok
                    onPartialUpdate?.invoke(_serverHealth.value)
                },
                async {
                    val ok = withTimeoutOrNull(1400L) { JikanProvider.ping() } ?: false
                    if (ok) recordSuccess(AnimeSource.JIKAN) else {
                        degradedUntilMs[AnimeSource.JIKAN] = System.currentTimeMillis() + DEGRADED_COOLDOWN_MS
                        _serverHealth.value = _serverHealth.value.toMutableMap().apply { put(AnimeSource.JIKAN, false) }
                    }
                    resultMap[AnimeSource.JIKAN] = ok
                    onPartialUpdate?.invoke(_serverHealth.value)
                },
                async {
                    val ok = withTimeoutOrNull(1400L) { KitsuProvider.ping() } ?: false
                    if (ok) recordSuccess(AnimeSource.KITSU) else {
                        degradedUntilMs[AnimeSource.KITSU] = System.currentTimeMillis() + DEGRADED_COOLDOWN_MS
                        _serverHealth.value = _serverHealth.value.toMutableMap().apply { put(AnimeSource.KITSU, false) }
                    }
                    resultMap[AnimeSource.KITSU] = ok
                    onPartialUpdate?.invoke(_serverHealth.value)
                }
            )
            jobs.forEach { it.await() }
            mapOf(
                AnimeSource.ANILIST to (resultMap[AnimeSource.ANILIST] ?: false),
                AnimeSource.JIKAN to (resultMap[AnimeSource.JIKAN] ?: false),
                AnimeSource.KITSU to (resultMap[AnimeSource.KITSU] ?: false)
            )
        }

    suspend fun browse(
        source: AnimeSource,
        filter: AnimeFilter,
        page: Int = 1,
        showAdult: Boolean = false,
        allowFallback: Boolean = true,
        forceRefresh: Boolean = false,
        priority: RequestPriority = RequestPriority.USER
    ): PageResult<Anime> {
        val isSearch = filter.query.isNotBlank()
        val ttlMs = if (isSearch) SEARCH_STALE_MS else LIST_STALE_MS
        val key = "$CACHE_BUSTER:browse:${source.name}:${filterCacheKey(filter)}:p=$page:a=$showAdult"

        if (!forceRefresh) {
            listMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < ttlMs) {
                    HttpDebugLog.recordCacheHit(source, "mem:browse:${filter.sort.name.lowercase()}")
                    return mem.value
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < ttlMs) {
                val decoded = runCatching {
                    withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(cached.payloadJson) }
                }.getOrNull()
                if (decoded != null) {
                    val (items, hasNext, actualSrc) = decoded
                    val result = PageResult(items, hasNext, actualSrc, isFallback = actualSrc != source)
                    listMemCache.put(key, MemEntry(result, cached.updatedAtMs))
                    HttpDebugLog.recordCacheHit(actualSrc, "db:browse:${filter.sort.name.lowercase()}", cached.payloadJson.length)
                    return result
                }
            }
        } else {
            resetSourceHealth(source)
        }

        if (!NetworkMonitor.status.value.isOnline) {
            return readStaleList(key, source)
                ?: throw TerminalApiException(0, "ERR NET // OFFLINE // NO NETWORK")
        }

        val order = orderedCandidates(source, allowFallback, forceRefresh)
        var lastError: Exception? = null
        for (candidate in order) {
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, page, 20, showAdult, priority)
                    AnimeSource.JIKAN -> JikanProvider.browse(filter, page, 20, showAdult, priority)
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, page, 20, showAdult, priority)
                }
                recordSuccess(candidate)
                val tagged = result.copy(isFallback = candidate != source)
                if (tagged.items.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    listMemCache.put(key, MemEntry(tagged, now))
                    val payload = withContext(Dispatchers.Default) {
                        AnimeJsonMapper.listToJsonString(tagged.items, tagged.hasNextPage, tagged.actualSource)
                    }
                    safeCachePut(key, payload, now)
                }
                return tagged
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordFailure(candidate)
                lastError = e
            }
        }

        return readStaleList(key, source)
            ?: throw (lastError ?: TerminalApiException(0, "ERR NET // ALL SOURCES UNAVAILABLE"))
    }

    suspend fun getSeasonal(
        source: AnimeSource,
        season: String,
        year: Int,
        showAdult: Boolean = false,
        allowFallback: Boolean = true,
        forceRefresh: Boolean = false,
        priority: RequestPriority = RequestPriority.USER
    ): PageResult<Anime> {
        val key = "$CACHE_BUSTER:seasonal:${source.name}:$season:$year:$showAdult"
        if (!forceRefresh) {
            listMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < SEASONAL_STALE_MS) {
                    HttpDebugLog.recordCacheHit(source, "mem:seasonal:$season$year")
                    return mem.value
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < SEASONAL_STALE_MS) {
                val decoded = runCatching {
                    withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(cached.payloadJson) }
                }.getOrNull()
                if (decoded != null) {
                    val (items, hasNext, actualSrc) = decoded
                    val result = PageResult(items, hasNext, actualSrc, isFallback = actualSrc != source)
                    listMemCache.put(key, MemEntry(result, cached.updatedAtMs))
                    HttpDebugLog.recordCacheHit(actualSrc, "db:seasonal:$season$year", cached.payloadJson.length)
                    return result
                }
            }
        } else {
            resetSourceHealth(source)
        }

        if (!NetworkMonitor.status.value.isOnline) {
            return readStaleList(key, source)
                ?: throw TerminalApiException(0, "ERR NET // OFFLINE // NO NETWORK")
        }

        val filter = AnimeFilter(season = season, year = year, sort = SortOption.POPULARITY)
        val order = orderedCandidates(source, allowFallback, forceRefresh)
        var lastError: Exception? = null
        for (candidate in order) {
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, 1, 12, showAdult, priority)
                    AnimeSource.JIKAN -> {
                        val requested = JikanProvider.getSeason(year, season, 1)
                        if (requested.items.isNotEmpty()) requested else JikanProvider.getSeasonNow(1)
                    }
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, 1, 12, showAdult, priority)
                }
                recordSuccess(candidate)
                if (result.items.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    val tagged = result.copy(isFallback = candidate != source)
                    listMemCache.put(key, MemEntry(tagged, now))
                    val payload = withContext(Dispatchers.Default) {
                        AnimeJsonMapper.listToJsonString(tagged.items, tagged.hasNextPage, tagged.actualSource)
                    }
                    safeCachePut(key, payload, now)
                    return tagged
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordFailure(candidate)
                lastError = e
            }
        }

        return readStaleList(key, source)
            ?: throw (lastError ?: TerminalApiException(0, "ERR NET // SEASONAL FETCH FAILED"))
    }

    suspend fun getDetailCore(
        source: AnimeSource,
        id: String,
        forceRefresh: Boolean = false,
        priority: RequestPriority = RequestPriority.USER
    ): Pair<Anime, Boolean> {
        val key = "$CACHE_BUSTER:detail:${source.name}:$id"
        if (!forceRefresh) {
            detailMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < DETAIL_STALE_MS) {
                    HttpDebugLog.recordCacheHit(source, "mem:detail:$id")
                    return mem.value to false
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < DETAIL_STALE_MS) {
                val anime = runCatching {
                    withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToAnime(JSONObject(cached.payloadJson)) }
                }.getOrNull()
                if (anime != null) {
                    detailMemCache.put(key, MemEntry(anime, cached.updatedAtMs))
                    HttpDebugLog.recordCacheHit(source, "db:detail:$id", cached.payloadJson.length)
                    return anime to false
                }
            }
        }

        if (!NetworkMonitor.status.value.isOnline) {
            val stale = safeCacheGet(key)?.let {
                runCatching { withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToAnime(JSONObject(it.payloadJson)) } }.getOrNull()
            }
            if (stale != null) return stale to true
            throw TerminalApiException(0, "ERR NET // OFFLINE // NO NETWORK")
        }

        try {
            val anime = when (source) {
                AnimeSource.ANILIST -> AniListProvider.getDetailCore(id.toInt(), priority)
                AnimeSource.JIKAN -> JikanProvider.getDetailCore(id.toInt())
                AnimeSource.KITSU -> KitsuProvider.getDetailCore(id)
            }
            recordSuccess(source)
            // Preserve any previously fetched lazy sections if re-refreshing
            val merged = mergePreservedSections(detailMemCache.get(key)?.value, anime)
            persistDetailSnapshot(key, merged)
            return merged to false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recordFailure(source)
            val stale = safeCacheGet(key)?.let {
                runCatching { withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToAnime(JSONObject(it.payloadJson)) } }.getOrNull()
            }
            if (stale != null) return stale to true
            throw e
        }
    }

    /** Lazy loads individual Detail sub-sections only when visible or tapped, persisting them into the 24h detail cache. */
    suspend fun loadDetailSection(anime: Anime, section: DetailSection): Anime {
        val key = "$CACHE_BUSTER:detail:${anime.source.name}:${anime.id}"
        if (!NetworkMonitor.status.value.isOnline) return anime
        return try {
            val updated = when (anime.source) {
                AnimeSource.ANILIST -> when (section) {
                    DetailSection.CHARACTERS -> {
                        val (chars, staff) = AniListProvider.getCharacters(anime.id.toInt())
                        anime.copy(characters = chars, staff = staff)
                    }
                    DetailSection.RELATIONS_RECS -> {
                        val (rels, recs) = AniListProvider.getRelationsAndRecommendations(anime.id.toInt())
                        anime.copy(relations = rels, recommendations = recs)
                    }
                    DetailSection.EPISODES, DetailSection.PICTURES, DetailSection.STATS, DetailSection.THEMES -> anime
                }
                AnimeSource.JIKAN -> when (section) {
                    DetailSection.CHARACTERS -> anime.copy(characters = JikanProvider.getCharacters(anime.id.toInt()))
                    DetailSection.RELATIONS_RECS -> anime.copy(recommendations = JikanProvider.getRecommendations(anime.id.toInt()))
                    DetailSection.EPISODES -> anime.copy(episodeList = JikanProvider.getEpisodes(anime.id.toInt()))
                    DetailSection.PICTURES -> anime.copy(pictures = JikanProvider.getPictures(anime.id.toInt()))
                    DetailSection.STATS, DetailSection.THEMES -> anime
                }
                AnimeSource.KITSU -> when (section) {
                    DetailSection.CHARACTERS -> anime.copy(characters = KitsuProvider.getCharacters(anime.id))
                    DetailSection.EPISODES -> anime.copy(episodeList = KitsuProvider.getEpisodes(anime.id))
                    DetailSection.RELATIONS_RECS, DetailSection.PICTURES, DetailSection.STATS, DetailSection.THEMES -> anime
                }
            }
            persistDetailSnapshot(key, updated)
            updated
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HttpDebugLog.recordError("SECTION ${section.name} ERR: ${e.message}")
            anime
        }
    }

    suspend fun getCrossSourceScores(anime: Anime, forceRefresh: Boolean = false): CrossSourceScores {
        val key = "$CACHE_BUSTER:xscore:${anime.uid}"
        if (!forceRefresh) {
            crossScoreMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < DETAIL_STALE_MS) {
                    HttpDebugLog.recordCacheHit(anime.source, "mem:crossScores")
                    return mem.value
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < DETAIL_STALE_MS) {
                val parsed = runCatching { AnimeJsonMapper.jsonToCrossScores(cached.payloadJson) }.getOrNull()
                if (parsed != null) {
                    crossScoreMemCache.put(key, MemEntry(parsed, cached.updatedAtMs))
                    HttpDebugLog.recordCacheHit(anime.source, "db:crossScores", cached.payloadJson.length)
                    return parsed
                }
            }
        }

        if (!NetworkMonitor.status.value.isOnline) {
            return CrossSourceScores(
                anilistScore = if (anime.source == AnimeSource.ANILIST) anime.score else null,
                malScore = if (anime.source == AnimeSource.JIKAN) anime.score else null,
                kitsuScore = if (anime.source == AnimeSource.KITSU) anime.score else null,
                loading = false,
                requested = true
            )
        }

        return coroutineScope {
            val alDeferred = async {
                when {
                    anime.source == AnimeSource.ANILIST -> anime.score
                    isDegraded(AnimeSource.ANILIST) -> null
                    anime.anilistId != null -> runCatching {
                        AniListProvider.getDetailCore(anime.anilistId, RequestPriority.BACKGROUND).score
                    }.getOrNull()
                    else -> {
                        val query = anime.title.romaji ?: anime.title.english
                        if (query != null) {
                            runCatching {
                                AniListProvider.browse(AnimeFilter(query = query), page = 1, perPage = 3, priority = RequestPriority.BACKGROUND)
                                    .items.firstOrNull()?.score
                            }.getOrNull()
                        } else null
                    }
                }
            }

            val malDeferred = async {
                when {
                    anime.source == AnimeSource.JIKAN -> anime.score
                    isDegraded(AnimeSource.JIKAN) -> null
                    anime.malId != null -> runCatching {
                        JikanProvider.getScoreQuick(anime.malId, RequestPriority.BACKGROUND)
                    }.getOrNull()
                    else -> {
                        val query = anime.title.romaji ?: anime.title.english
                        if (query != null) {
                            runCatching {
                                JikanProvider.browse(AnimeFilter(query = query), page = 1, limit = 3, priority = RequestPriority.BACKGROUND)
                                    .items.firstOrNull()?.score
                            }.getOrNull()
                        } else null
                    }
                }
            }

            val kitsuDeferred = async {
                when {
                    anime.source == AnimeSource.KITSU -> anime.score
                    isDegraded(AnimeSource.KITSU) -> null
                    anime.malId != null -> runCatching {
                        KitsuProvider.findByMalId(anime.malId, RequestPriority.BACKGROUND)?.score
                    }.getOrNull()
                    else -> {
                        val query = anime.title.romaji ?: anime.title.english
                        if (query != null) {
                            runCatching {
                                KitsuProvider.browse(AnimeFilter(query = query), page = 1, limit = 3, priority = RequestPriority.BACKGROUND)
                                    .items.firstOrNull()?.score
                            }.getOrNull()
                        } else null
                    }
                }
            }

            val scores = CrossSourceScores(
                anilistScore = alDeferred.await(),
                malScore = malDeferred.await(),
                kitsuScore = kitsuDeferred.await(),
                loading = false,
                requested = true
            )
            val now = System.currentTimeMillis()
            crossScoreMemCache.put(key, MemEntry(scores, now))
            safeCachePut(key, AnimeJsonMapper.crossScoresToJson(scores), now)
            scores
        }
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
        val key = "$CACHE_BUSTER:sched:${effectiveSrc.name}:$startEpochSec:$endEpochSec:$weekdayName"
        if (!forceRefresh) {
            schedMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < SCHEDULE_STALE_MS) {
                    HttpDebugLog.recordCacheHit(effectiveSrc, "mem:schedule:$weekdayName")
                    return mem.value to false
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < SCHEDULE_STALE_MS) {
                val items = runCatching {
                    withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToScheduleList(cached.payloadJson) }
                }.getOrNull()
                if (items != null) {
                    schedMemCache.put(key, MemEntry(items, cached.updatedAtMs))
                    HttpDebugLog.recordCacheHit(effectiveSrc, "db:schedule:$weekdayName", cached.payloadJson.length)
                    return items to false
                }
            }
        } else {
            resetSourceHealth(effectiveSrc)
        }

        if (!NetworkMonitor.status.value.isOnline) {
            val stale = readStaleSchedule(key)
            if (stale != null) return stale to true
            throw TerminalApiException(0, "ERR NET // OFFLINE // NO NETWORK")
        }

        val baseOrder = if (allowFallback) {
            if (effectiveSrc == AnimeSource.JIKAN) listOf(AnimeSource.JIKAN, AnimeSource.ANILIST)
            else listOf(AnimeSource.ANILIST, AnimeSource.JIKAN)
        } else listOf(effectiveSrc)

        val order = if (!forceRefresh && allowFallback) {
            baseOrder.filterNot { isDegraded(it) } + baseOrder.filter { isDegraded(it) }
        } else baseOrder

        var lastError: Exception? = null
        for (candidate in order) {
            try {
                val items = when (candidate) {
                    AnimeSource.ANILIST, AnimeSource.KITSU -> AniListProvider.getAiringSchedule(startEpochSec, endEpochSec)
                    AnimeSource.JIKAN -> JikanProvider.getScheduleForWeekday(weekdayName)
                }
                recordSuccess(candidate)
                val now = System.currentTimeMillis()
                schedMemCache.put(key, MemEntry(items, now))
                val jsonStr = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.scheduleListToJson(items)
                }
                safeCachePut(key, jsonStr, now)
                return items to false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordFailure(candidate)
                lastError = e
            }
        }

        val stale = readStaleSchedule(key)
        if (stale != null) return stale to true
        throw (lastError ?: TerminalApiException(0, "ERR NET // SCHEDULE UNAVAILABLE"))
    }

    suspend fun getGenres(source: AnimeSource): List<String> {
        genresMemCache[source]?.let { mem ->
            if (System.currentTimeMillis() - mem.cachedAtMs < GENRES_STALE_MS) {
                HttpDebugLog.recordCacheHit(source, "mem:genres")
                return mem.value
            }
        }
        val key = "$CACHE_BUSTER:genres:${source.name}"
        val cached = safeCacheGet(key)
        if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < GENRES_STALE_MS) {
            val arr = runCatching { JSONArray(cached.payloadJson) }.getOrNull()
            if (arr != null) {
                val list = List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                if (list.isNotEmpty()) {
                    genresMemCache[source] = MemEntry(list, cached.updatedAtMs)
                    HttpDebugLog.recordCacheHit(source, "db:genres", cached.payloadJson.length)
                    return list
                }
            }
        }

        if (!NetworkMonitor.status.value.isOnline) {
            return DEFAULT_GENRES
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
            DEFAULT_GENRES
        }
        if (list.isNotEmpty()) {
            val now = System.currentTimeMillis()
            genresMemCache[source] = MemEntry(list, now)
            safeCachePut(key, JSONArray(list).toString(), now)
        }
        return list
    }

    suspend fun getRandomPopular(source: AnimeSource, showAdult: Boolean): Anime? {
        if (!NetworkMonitor.status.value.isOnline) return null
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
        crossScoreMemCache.evictAll()
        genresMemCache.clear()
        runCatching { apiCacheDao.clearAll() }
    }

    private suspend fun persistDetailSnapshot(key: String, anime: Anime) {
        val now = System.currentTimeMillis()
        detailMemCache.put(key, MemEntry(anime, now))
        val jsonStr = withContext(Dispatchers.Default) {
            AnimeJsonMapper.animeToJson(anime).toString()
        }
        safeCachePut(key, jsonStr, now)
    }

    private fun mergePreservedSections(prev: Anime?, fresh: Anime): Anime {
        if (prev == null) return fresh
        return fresh.copy(
            characters = fresh.characters.ifEmpty { prev.characters },
            relations = fresh.relations.ifEmpty { prev.relations },
            recommendations = fresh.recommendations.ifEmpty { prev.recommendations },
            staff = fresh.staff.ifEmpty { prev.staff },
            episodeList = fresh.episodeList.ifEmpty { prev.episodeList },
            pictures = fresh.pictures.ifEmpty { prev.pictures }
        )
    }

    private suspend fun readStaleList(key: String, primary: AnimeSource): PageResult<Anime>? {
        val stale = safeCacheGet(key) ?: return null
        val decoded = runCatching {
            withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(stale.payloadJson) }
        }.getOrNull() ?: return null
        return PageResult(
            items = decoded.first,
            hasNextPage = decoded.second,
            actualSource = decoded.third,
            isFallback = decoded.third != primary,
            isCachedOffline = true
        )
    }

    private suspend fun readStaleSchedule(key: String): List<AiringScheduleItem>? {
        val stale = safeCacheGet(key) ?: return null
        return runCatching {
            withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToScheduleList(stale.payloadJson) }
        }.getOrNull()
    }

    private suspend fun safeCacheGet(key: String): ApiCacheEntity? =
        runCatching { apiCacheDao.get(key) }.getOrNull()

    private suspend fun safeCachePut(key: String, payloadJson: String, updatedAtMs: Long) {
        runCatching {
            apiCacheDao.put(ApiCacheEntity(cacheKey = key, payloadJson = payloadJson, updatedAtMs = updatedAtMs))
            apiCacheDao.pruneOldest(MAX_DB_CACHE_ROWS)
        }.onFailure {
            HttpDebugLog.recordError("CACHE DB WRITE ERR: ${it.message}")
        }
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
        return base.filterNot { isDegraded(it) } + base.filter { isDegraded(it) }
    }

    private fun filterCacheKey(f: AnimeFilter): String {
        val q = f.query.trim().lowercase()
        val g = f.genres.map { it.trim().lowercase() }.sorted().joinToString(",")
        return "q=$q|f=${f.format ?: ""}|st=${f.status ?: ""}|se=${f.season ?: ""}|y=${f.year ?: ""}|g=$g|s=${f.sort.name}|m=${f.minScore}"
    }

    private val DEFAULT_GENRES = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
        "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life",
        "Sports", "Supernatural", "Thriller"
    )
}
