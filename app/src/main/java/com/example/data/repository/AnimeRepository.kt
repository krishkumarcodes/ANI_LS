package com.example.data.repository

import android.util.LruCache
import com.example.data.api.AniListProvider
import com.example.data.api.HttpDebugLog
import com.example.data.api.JikanProvider
import com.example.data.api.KitsuProvider
import com.example.data.api.NetworkClient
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
import com.example.data.model.FilterCatalogItem
import com.example.data.model.PageResult
import com.example.data.model.SortOption
import com.example.data.model.SourceHealthInfo
import com.example.data.model.SourceStatus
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
        private const val CACHE_BUSTER = "v3"
        private const val MAX_DB_CACHE_ROWS = 180

        private const val LIST_STALE_MS = 15 * 60 * 1000L // 15 min
        private const val SEARCH_STALE_MS = 5 * 60 * 1000L // 5 min
        private const val SEASONAL_STALE_MS = 6 * 60 * 60 * 1000L // 6 hours
        private const val SCHEDULE_STALE_MS = 30 * 60 * 1000L // 30 min
        private const val DETAIL_STALE_MS = 24 * 60 * 60 * 1000L // 24 hours
        private const val GENRES_STALE_MS = 7 * 24 * 60 * 60 * 1000L // 7 days

        private const val CIRCUIT_FAILURE_THRESHOLD = 3
        private const val DEGRADED_COOLDOWN_MS = 60 * 1000L // 60 sec cooldown
        private const val SLOW_LATENCY_THRESHOLD_MS = 2000L
    }

    private data class MemEntry<T>(val value: T, val cachedAtMs: Long)

    private val listMemCache = LruCache<String, MemEntry<PageResult<Anime>>>(64)
    private val detailMemCache = LruCache<String, MemEntry<Anime>>(48)
    private val schedMemCache = LruCache<String, MemEntry<List<AiringScheduleItem>>>(24)
    private val crossScoreMemCache = LruCache<String, MemEntry<CrossSourceScores>>(32)
    private val catalogMemCache = ConcurrentHashMap<String, MemEntry<List<FilterCatalogItem>>>()
    private val genresMemCache = ConcurrentHashMap<AnimeSource, MemEntry<List<String>>>()

    private val consecutiveFailures = ConcurrentHashMap<AnimeSource, AtomicInteger>()
    private val degradedUntilMs = ConcurrentHashMap<AnimeSource, Long>()

    private fun defaultQuotaLimit(source: AnimeSource): Int = when (source) {
        AnimeSource.ANILIST -> 30
        AnimeSource.JIKAN -> 60
        AnimeSource.KITSU -> 240
    }

    private fun initialHealthMap(): Map<AnimeSource, SourceHealthInfo> = mapOf(
        AnimeSource.ANILIST to SourceHealthInfo(AnimeSource.ANILIST, SourceStatus.CHECKING, quotaLimit = 30),
        AnimeSource.JIKAN to SourceHealthInfo(AnimeSource.JIKAN, SourceStatus.CHECKING, quotaLimit = 60),
        AnimeSource.KITSU to SourceHealthInfo(AnimeSource.KITSU, SourceStatus.CHECKING, quotaLimit = 240)
    )

    private val _serverHealth = MutableStateFlow(initialHealthMap())
    val serverHealth: StateFlow<Map<AnimeSource, SourceHealthInfo>> = _serverHealth.asStateFlow()

    fun resetSourceHealth(source: AnimeSource? = null) {
        if (source == null) {
            consecutiveFailures.clear()
            degradedUntilMs.clear()
            _serverHealth.value = initialHealthMap()
        } else {
            consecutiveFailures.remove(source)
            degradedUntilMs.remove(source)
            _serverHealth.value = _serverHealth.value.toMutableMap().apply {
                val prev = this[source]
                put(
                    source,
                    SourceHealthInfo(
                        source = source,
                        status = SourceStatus.CHECKING,
                        latencyMs = prev?.latencyMs,
                        lastCheckedMs = prev?.lastCheckedMs,
                        quotaUsed = prev?.quotaUsed ?: 0,
                        quotaLimit = defaultQuotaLimit(source)
                    )
                )
            }
        }
    }

    private suspend fun updateQuotaAndEmit(
        source: AnimeSource,
        status: SourceStatus,
        latencyMs: Long?,
        note: String? = null
    ) {
        val (used, limit) = NetworkClient.getQuotaUsage(source)
        val now = System.currentTimeMillis()
        _serverHealth.value = _serverHealth.value.toMutableMap().apply {
            val prev = this[source]
            put(
                source,
                SourceHealthInfo(
                    source = source,
                    status = status,
                    latencyMs = latencyMs ?: prev?.latencyMs,
                    lastCheckedMs = now,
                    quotaUsed = used,
                    quotaLimit = limit,
                    statusNote = note
                )
            )
        }
    }

    private suspend fun recordSuccess(source: AnimeSource, latencyMs: Long? = null) {
        consecutiveFailures[source]?.set(0)
        degradedUntilMs.remove(source)
        val status = if (latencyMs != null && latencyMs > SLOW_LATENCY_THRESHOLD_MS) {
            SourceStatus.SLOW
        } else {
            SourceStatus.OK
        }
        updateQuotaAndEmit(source, status, latencyMs, null)
    }

    private suspend fun recordFailure(source: AnimeSource, note: String? = null) {
        val count = consecutiveFailures.getOrPut(source) { AtomicInteger(0) }.incrementAndGet()
        val isOpen = count >= CIRCUIT_FAILURE_THRESHOLD
        if (isOpen) {
            degradedUntilMs[source] = System.currentTimeMillis() + DEGRADED_COOLDOWN_MS
        }
        val status = if (isOpen) SourceStatus.DOWN else SourceStatus.DEGRADED
        updateQuotaAndEmit(source, status, null, note)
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

    suspend fun pingAllSources(
        onPartialUpdate: ((Map<AnimeSource, SourceHealthInfo>) -> Unit)? = null
    ): Map<AnimeSource, SourceHealthInfo> = coroutineScope {
        resetSourceHealth(null)
        val jobs = AnimeSource.entries.map { src ->
            async {
                val startMs = System.currentTimeMillis()
                val ok = withTimeoutOrNull(1800L) {
                    when (src) {
                        AnimeSource.ANILIST -> AniListProvider.ping()
                        AnimeSource.JIKAN -> JikanProvider.ping()
                        AnimeSource.KITSU -> KitsuProvider.ping()
                    }
                } ?: false
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (ok) {
                    recordSuccess(src, elapsed)
                } else {
                    degradedUntilMs[src] = System.currentTimeMillis() + DEGRADED_COOLDOWN_MS
                    consecutiveFailures.getOrPut(src) { AtomicInteger(0) }.set(CIRCUIT_FAILURE_THRESHOLD)
                    updateQuotaAndEmit(src, SourceStatus.DOWN, null, "PING TIMEOUT OR HTTP ERR")
                }
                onPartialUpdate?.invoke(_serverHealth.value)
            }
        }
        jobs.forEach { it.await() }
        _serverHealth.value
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
            val startMs = System.currentTimeMillis()
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, page, 20, showAdult, priority)
                    AnimeSource.JIKAN -> JikanProvider.browse(filter, page, 20, showAdult, priority)
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, page, 20, showAdult, priority)
                }
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                recordSuccess(candidate, elapsed)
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
                recordFailure(candidate, e.message)
                lastError = e
            }
        }

        return readStaleList(key, source)
            ?: throw (lastError ?: TerminalApiException(0, "ERR NET // ALL SOURCES UNAVAILABLE"))
    }

    suspend fun previewFilterCount(
        source: AnimeSource,
        filter: AnimeFilter,
        showAdult: Boolean
    ): Int? {
        if (!NetworkMonitor.status.value.isOnline) return null
        if (filter.isEmpty) return null
        return try {
            when (source) {
                AnimeSource.ANILIST -> AniListProvider.previewCount(filter, showAdult)
                AnimeSource.JIKAN -> JikanProvider.previewCount(filter, showAdult)
                AnimeSource.KITSU -> KitsuProvider.previewCount(filter, showAdult)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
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
            val startMs = System.currentTimeMillis()
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, 1, 12, showAdult, priority)
                    AnimeSource.JIKAN -> {
                        val requested = JikanProvider.getSeason(year, season, 1)
                        if (requested.items.isNotEmpty()) requested else JikanProvider.getSeasonNow(1)
                    }
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, 1, 12, showAdult, priority)
                }
                recordSuccess(candidate, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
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
                recordFailure(candidate, e.message)
                lastError = e
            }
        }

        return readStaleList(key, source)
            ?: throw (lastError ?: TerminalApiException(0, "ERR NET // SEASONAL FETCH FAILED"))
    }

    suspend fun getRecommendationsFor(anime: Anime): List<Anime> {
        val key = "$CACHE_BUSTER:homerecs:${anime.uid}"
        listMemCache.get(key)?.let { mem ->
            if (System.currentTimeMillis() - mem.cachedAtMs < SEASONAL_STALE_MS) {
                return mem.value.items
            }
        }
        val cached = safeCacheGet(key)
        if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < SEASONAL_STALE_MS) {
            val decoded = runCatching {
                withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(cached.payloadJson) }
            }.getOrNull()
            if (decoded != null) {
                return decoded.first
            }
        }
        if (!NetworkMonitor.status.value.isOnline) return emptyList()

        return try {
            val list = when {
                anime.source == AnimeSource.ANILIST -> AniListProvider.getRecommendationsOnly(anime.id.toInt())
                anime.anilistId != null -> AniListProvider.getRecommendationsOnly(anime.anilistId)
                anime.source == AnimeSource.JIKAN || anime.malId != null -> {
                    val malId = anime.malId ?: anime.id.toInt()
                    val viaAl = AniListProvider.findByMalId(malId, RequestPriority.BACKGROUND)
                    if (viaAl != null) {
                        AniListProvider.getRecommendationsOnly(viaAl.id.toInt())
                    } else {
                        JikanProvider.getRecommendations(malId).map { rec ->
                            Anime(
                                uid = "jikan:${rec.id}",
                                source = AnimeSource.JIKAN,
                                id = rec.id,
                                malId = rec.id.toIntOrNull(),
                                title = com.example.data.model.AnimeTitle(romaji = rec.title),
                                poster = com.example.data.model.AnimePoster(
                                    small = rec.coverUrl.orEmpty(),
                                    medium = rec.coverUrl.orEmpty(),
                                    large = rec.coverUrl.orEmpty()
                                ),
                                score = rec.score
                            )
                        }
                    }
                }
                else -> {
                    val q = anime.title.romaji ?: anime.title.english ?: ""
                    if (q.isNotBlank()) {
                        AniListProvider.browse(AnimeFilter(query = q), 1, 3, priority = RequestPriority.BACKGROUND)
                            .items.firstOrNull()?.let { AniListProvider.getRecommendationsOnly(it.id.toInt()) }.orEmpty()
                    } else emptyList()
                }
            }
            if (list.isNotEmpty()) {
                val page = PageResult(list, false, AnimeSource.ANILIST)
                val now = System.currentTimeMillis()
                listMemCache.put(key, MemEntry(page, now))
                val payload = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.listToJsonString(list, false, AnimeSource.ANILIST)
                }
                safeCachePut(key, payload, now)
            }
            list
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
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

        val startMs = System.currentTimeMillis()
        try {
            val anime = when (source) {
                AnimeSource.ANILIST -> AniListProvider.getDetailCore(id.toInt(), priority)
                AnimeSource.JIKAN -> JikanProvider.getDetailCore(id.toInt())
                AnimeSource.KITSU -> KitsuProvider.getDetailCore(id)
            }
            recordSuccess(source, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
            val merged = mergePreservedSections(detailMemCache.get(key)?.value, anime)
            persistDetailSnapshot(key, merged)
            return merged to false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recordFailure(source, e.message)
            val stale = safeCacheGet(key)?.let {
                runCatching { withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToAnime(JSONObject(it.payloadJson)) } }.getOrNull()
            }
            if (stale != null) return stale to true
            throw e
        }
    }

    /** Resolves matching title ID on another provider for the Detail source switcher. */
    suspend fun resolveCrossSourceTarget(anime: Anime, targetSource: AnimeSource): Pair<AnimeSource, String>? {
        if (anime.source == targetSource) return targetSource to anime.id
        if (!NetworkMonitor.status.value.isOnline) return null
        val q = anime.title.romaji ?: anime.title.english ?: return null

        return when (targetSource) {
            AnimeSource.ANILIST -> {
                if (anime.anilistId != null) return AnimeSource.ANILIST to anime.anilistId.toString()
                if (anime.malId != null) {
                    val found = AniListProvider.findByMalId(anime.malId, RequestPriority.USER)
                    if (found != null) return AnimeSource.ANILIST to found.id
                }
                runCatching {
                    AniListProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = true, priority = RequestPriority.USER)
                        .items.firstOrNull()?.let { AnimeSource.ANILIST to it.id }
                }.getOrNull()
            }
            AnimeSource.JIKAN -> {
                if (anime.malId != null) return AnimeSource.JIKAN to anime.malId.toString()
                runCatching {
                    JikanProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = true, priority = RequestPriority.USER)
                        .items.firstOrNull()?.let { AnimeSource.JIKAN to it.id }
                }.getOrNull()
            }
            AnimeSource.KITSU -> {
                if (!anime.kitsuId.isNullOrBlank()) return AnimeSource.KITSU to anime.kitsuId
                if (anime.malId != null) {
                    val found = KitsuProvider.findByMalId(anime.malId, RequestPriority.USER)
                    if (found != null) return AnimeSource.KITSU to found.id
                }
                runCatching {
                    KitsuProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = true, priority = RequestPriority.USER)
                        .items.firstOrNull()?.let { AnimeSource.KITSU to it.id }
                }.getOrNull()
            }
        }
    }

    /** Lazy loads individual Detail sub-sections only when visible or tapped, persisting them into the 24h detail cache. */
    suspend fun loadDetailSection(anime: Anime, section: DetailSection): Anime {
        val key = "$CACHE_BUSTER:detail:${anime.source.name}:${anime.id}"
        if (!NetworkMonitor.status.value.isOnline) return anime
        return try {
            val updated = when (section) {
                DetailSection.STATS -> {
                    val alId = anime.anilistId ?: if (anime.malId != null && !isDegraded(AnimeSource.ANILIST)) {
                        AniListProvider.findByMalId(anime.malId, RequestPriority.BACKGROUND)?.id?.toIntOrNull()
                    } else null
                    if (alId != null) {
                        val (scores, statuses, rankings) = AniListProvider.getStats(alId)
                        anime.copy(
                            scoreDistribution = scores,
                            statusDistribution = statuses,
                            rankings = if (anime.rankings.isEmpty()) rankings else anime.rankings
                        )
                    } else anime
                }
                DetailSection.THEMES -> {
                    val malId = anime.malId
                    if (malId != null && !isDegraded(AnimeSource.JIKAN)) {
                        anime.copy(themes = JikanProvider.getThemes(malId))
                    } else anime
                }
                else -> when (anime.source) {
                    AnimeSource.ANILIST -> when (section) {
                        DetailSection.CHARACTERS -> {
                            val (chars, staff) = AniListProvider.getCharacters(anime.id.toInt())
                            anime.copy(characters = chars, staff = staff)
                        }
                        DetailSection.RELATIONS_RECS -> {
                            val (rels, recs) = AniListProvider.getRelationsAndRecommendations(anime.id.toInt())
                            anime.copy(relations = rels, recommendations = recs)
                        }
                        DetailSection.EPISODES -> {
                            val malId = anime.malId
                            if (malId != null && !isDegraded(AnimeSource.JIKAN)) {
                                anime.copy(episodeList = JikanProvider.getEpisodes(malId))
                            } else anime
                        }
                        DetailSection.PICTURES, DetailSection.STATS, DetailSection.THEMES -> anime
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
                        DetailSection.RELATIONS_RECS -> {
                            val malId = anime.malId
                            if (malId != null) {
                                anime.copy(recommendations = JikanProvider.getRecommendations(malId))
                            } else anime
                        }
                        DetailSection.PICTURES, DetailSection.STATS, DetailSection.THEMES -> anime
                    }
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
            val startMs = System.currentTimeMillis()
            try {
                val items = when (candidate) {
                    AnimeSource.ANILIST, AnimeSource.KITSU -> AniListProvider.getAiringSchedule(startEpochSec, endEpochSec)
                    AnimeSource.JIKAN -> JikanProvider.getScheduleForWeekday(weekdayName)
                }
                recordSuccess(candidate, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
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
                recordFailure(candidate, e.message)
                lastError = e
            }
        }

        val stale = readStaleSchedule(key)
        if (stale != null) return stale to true
        throw (lastError ?: TerminalApiException(0, "ERR NET // SCHEDULE UNAVAILABLE"))
    }

    suspend fun getFilterCatalog(source: AnimeSource, showAdult: Boolean = false): List<FilterCatalogItem> {
        val memKey = "${source.name}:$showAdult"
        catalogMemCache[memKey]?.let { mem ->
            if (System.currentTimeMillis() - mem.cachedAtMs < GENRES_STALE_MS) {
                return mem.value
            }
        }
        val dbKey = "$CACHE_BUSTER:catalog:${source.name}:a=$showAdult"
        val cached = safeCacheGet(dbKey)
        if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < GENRES_STALE_MS) {
            val parsed = runCatching {
                val arr = JSONArray(cached.payloadJson)
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    FilterCatalogItem(
                        name = o.optString("name"),
                        category = o.optString("category", "Genre"),
                        slug = o.optString("slug").takeIf { it.isNotBlank() && it != "null" },
                        isAdult = o.optBoolean("isAdult", false)
                    )
                }.filter { it.name.isNotBlank() }
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) {
                catalogMemCache[memKey] = MemEntry(parsed, cached.updatedAtMs)
                return parsed
            }
        }

        if (!NetworkMonitor.status.value.isOnline) {
            return DEFAULT_GENRES.map { FilterCatalogItem(it, "Genre") }
        }

        val fetched = try {
            when (source) {
                AnimeSource.ANILIST -> AniListProvider.getFilterCatalog(showAdult)
                AnimeSource.JIKAN -> JikanProvider.getFilterCatalog(showAdult)
                AnimeSource.KITSU -> KitsuProvider.getFilterCatalog(showAdult)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            DEFAULT_GENRES.map { FilterCatalogItem(it, "Genre") }
        }

        if (fetched.isNotEmpty()) {
            val now = System.currentTimeMillis()
            catalogMemCache[memKey] = MemEntry(fetched, now)
            val arr = JSONArray()
            fetched.forEach { item ->
                arr.put(JSONObject().apply {
                    put("name", item.name)
                    put("category", item.category)
                    if (item.slug != null) put("slug", item.slug)
                    put("isAdult", item.isAdult)
                })
            }
            safeCachePut(dbKey, arr.toString(), now)
        }
        return fetched
    }

    suspend fun getGenres(source: AnimeSource): List<String> {
        genresMemCache[source]?.let { mem ->
            if (System.currentTimeMillis() - mem.cachedAtMs < GENRES_STALE_MS) {
                HttpDebugLog.recordCacheHit(source, "mem:genres")
                return mem.value
            }
        }
        val catalog = getFilterCatalog(source, showAdult = false)
        val genres = catalog.filter { it.category.equals("Genre", true) || it.category.equals("Popular", true) }
            .map { it.name }
            .ifEmpty { DEFAULT_GENRES }
        genresMemCache[source] = MemEntry(genres, System.currentTimeMillis())
        return genres
    }

    suspend fun getRandomPopular(source: AnimeSource, showAdult: Boolean): Anime? {
        if (!NetworkMonitor.status.value.isOnline) return null
        for (candidate in orderedCandidates(source, allowFallback = true, forceRefresh = false)) {
            val startMs = System.currentTimeMillis()
            try {
                val pick = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.getRandomPopular(showAdult)
                    AnimeSource.JIKAN -> JikanProvider.getRandomPopular()
                    AnimeSource.KITSU -> KitsuProvider.getRandomPopular()
                }
                if (pick != null) {
                    recordSuccess(candidate, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
                    return pick
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordFailure(candidate, e.message)
            }
        }
        return null
    }

    suspend fun clearCache() {
        listMemCache.evictAll()
        detailMemCache.evictAll()
        schedMemCache.evictAll()
        crossScoreMemCache.evictAll()
        catalogMemCache.clear()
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
            pictures = fresh.pictures.ifEmpty { prev.pictures },
            scoreDistribution = fresh.scoreDistribution.ifEmpty { prev.scoreDistribution },
            statusDistribution = fresh.statusDistribution.ifEmpty { prev.statusDistribution },
            rankings = fresh.rankings.ifEmpty { prev.rankings },
            themes = fresh.themes ?: prev.themes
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

    internal fun filterCacheKey(f: AnimeFilter): String {
        val q = f.query.trim().lowercase()
        val g = f.genres.map { it.trim().lowercase() }.sorted().joinToString(",")
        val exG = f.excludedGenres.map { it.trim().lowercase() }.sorted().joinToString(",")
        val t = f.tags.map { it.trim().lowercase() }.sorted().joinToString(",")
        val exT = f.excludedTags.map { it.trim().lowercase() }.sorted().joinToString(",")
        return "q=$q|f=${f.format ?: ""}|st=${f.status ?: ""}|se=${f.season ?: ""}|y=${f.year ?: ""}|yf=${f.yearFrom ?: ""}|yt=${f.yearTo ?: ""}|stu=${f.studio ?: ""}|g=$g|eg=$exG|t=$t|et=$exT|s=${f.sort.name}|m=${f.resolvedMinScoreTenths}"
    }

    private val DEFAULT_GENRES = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
        "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life",
        "Sports", "Supernatural", "Thriller"
    )
}
