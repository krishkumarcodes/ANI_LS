package com.example.data.repository

import android.util.LruCache
import com.example.data.api.AniListProvider
import com.example.data.api.AnimeThemesProvider
import com.example.data.api.HttpDebugLog
import com.example.data.api.JikanProvider
import com.example.data.api.KitsuProvider
import com.example.data.api.NetworkClient
import com.example.data.api.NetworkMonitor
import com.example.data.api.ProviderRegistry
import com.example.data.api.RequestPriority
import com.example.data.api.ShikimoriProvider
import com.example.data.api.TerminalApiException
import com.example.data.api.TraceMoeProvider
import com.example.data.local.ApiCacheDao
import com.example.data.local.ApiCacheEntity
import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.AppSettings
import com.example.data.model.CrossSourceScores
import com.example.data.model.DetailSection
import com.example.data.model.FilterCatalogItem
import com.example.data.model.PageResult
import com.example.data.model.SelfTestCheckResult
import com.example.data.model.SelfTestReport
import com.example.data.model.SortOption
import com.example.data.model.SourceHealthInfo
import com.example.data.model.SourceStatus
import com.example.data.model.TraceMoeMatch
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
        private const val CACHE_BUSTER = "v4"
        private const val MAX_DB_CACHE_ROWS = 220

        private const val LIST_STALE_MS = 15 * 60 * 1000L // 15 min
        private const val SEARCH_STALE_MS = 5 * 60 * 1000L // 5 min
        private const val SEASONAL_STALE_MS = 6 * 60 * 60 * 1000L // 6 hours
        private const val SCHEDULE_STALE_MS = 30 * 60 * 1000L // 30 min
        private const val DETAIL_STALE_MS = 24 * 60 * 60 * 1000L // 24 hours
        private const val THEMES_STALE_MS = 7 * 24 * 60 * 60 * 1000L // 7 days
        private const val GENRES_STALE_MS = 7 * 24 * 60 * 60 * 1000L // 7 days

        private const val CIRCUIT_FAILURE_THRESHOLD = 3
        private const val DEGRADED_COOLDOWN_MS = 45 * 1000L // Advisory deprioritization window
        private const val SLOW_LATENCY_THRESHOLD_MS = 2200L
        private const val ROLLING_WINDOW_SIZE = 5
    }

    private data class MemEntry<T>(val value: T, val cachedAtMs: Long)

    private val listMemCache = LruCache<String, MemEntry<PageResult<Anime>>>(72)
    private val detailMemCache = LruCache<String, MemEntry<Anime>>(48)
    private val schedMemCache = LruCache<String, MemEntry<List<AiringScheduleItem>>>(24)
    private val crossScoreMemCache = LruCache<String, MemEntry<CrossSourceScores>>(32)
    private val catalogMemCache = ConcurrentHashMap<String, MemEntry<List<FilterCatalogItem>>>()
    private val genresMemCache = ConcurrentHashMap<AnimeSource, MemEntry<List<String>>>()

    // Rolling last-5 outcomes per provider + strictly advisory deprioritization state
    private val rollingOutcomes = ConcurrentHashMap<AnimeSource, ArrayDeque<Boolean>>()
    private val degradedUntilMs = ConcurrentHashMap<AnimeSource, Long>()

    @Volatile
    private var latestSettings: AppSettings = AppSettings()

    fun updateSettingsSnapshot(settings: AppSettings) {
        latestSettings = settings
        ProviderRegistry.syncFromSettings(settings)
    }

    private fun defaultQuotaLimit(source: AnimeSource): Int = when (source) {
        AnimeSource.ANILIST -> 30
        AnimeSource.JIKAN -> 60
        AnimeSource.KITSU -> 240
        AnimeSource.SHIKIMORI -> 85
    }

    private fun initialHealthMap(): Map<AnimeSource, SourceHealthInfo> =
        AnimeSource.entries.associateWith { src ->
            SourceHealthInfo(
                source = src,
                status = SourceStatus.CHECKING,
                quotaLimit = defaultQuotaLimit(src)
            )
        }

    private val _serverHealth = MutableStateFlow(initialHealthMap())
    val serverHealth: StateFlow<Map<AnimeSource, SourceHealthInfo>> = _serverHealth.asStateFlow()

    private val _recoverRevision = MutableStateFlow(0L)
    val recoverRevision: StateFlow<Long> = _recoverRevision.asStateFlow()

    fun resetSourceHealth(source: AnimeSource? = null) {
        NetworkClient.clearRateLimitCooldown(source)
        if (source == null) {
            rollingOutcomes.clear()
            degradedUntilMs.clear()
            _serverHealth.value = initialHealthMap()
        } else {
            rollingOutcomes.remove(source)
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

    private fun pushRollingOutcome(source: AnimeSource, ok: Boolean): List<Boolean> {
        val dq = rollingOutcomes.getOrPut(source) { ArrayDeque(ROLLING_WINDOW_SIZE) }
        synchronized(dq) {
            if (dq.size >= ROLLING_WINDOW_SIZE) dq.removeFirst()
            dq.addLast(ok)
            return dq.toList()
        }
    }

    private suspend fun updateQuotaAndEmit(
        source: AnimeSource,
        status: SourceStatus,
        latencyMs: Long?,
        outcomes: List<Boolean>,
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
                    recentOutcomes = outcomes,
                    statusNote = note
                )
            )
        }
    }

    private suspend fun recordRealSuccess(source: AnimeSource, latencyMs: Long?) {
        val outcomes = pushRollingOutcome(source, true)
        degradedUntilMs.remove(source)
        val status = if (latencyMs != null && latencyMs > SLOW_LATENCY_THRESHOLD_MS) {
            SourceStatus.SLOW
        } else {
            SourceStatus.OK
        }
        updateQuotaAndEmit(source, status, latencyMs, outcomes, null)
    }

    private suspend fun recordRealFailure(source: AnimeSource, note: String? = null) {
        val outcomes = pushRollingOutcome(source, false)
        val trailingFails = outcomes.takeLastWhile { !it }.size
        if (trailingFails >= CIRCUIT_FAILURE_THRESHOLD) {
            // Strictly advisory deprioritization — never suppresses direct user requests
            degradedUntilMs[source] = System.currentTimeMillis() + DEGRADED_COOLDOWN_MS
        }
        val status = when {
            trailingFails >= CIRCUIT_FAILURE_THRESHOLD -> SourceStatus.DOWN
            else -> SourceStatus.DEGRADED
        }
        updateQuotaAndEmit(source, status, null, outcomes, note)
    }

    /** Strictly advisory: used ONLY to sort fallback preference, never to block requests. */
    private fun isAdvisoryDeprioritized(source: AnimeSource): Boolean {
        val until = degradedUntilMs[source] ?: return false
        if (System.currentTimeMillis() >= until) {
            degradedUntilMs.remove(source)
            return false
        }
        return true
    }

    /**
     * Startup probe ONLY seeds initial health dots; it does NOT open 60s circuit breakers
     * and does NOT drop providers from future user traffic if a cold TLS handshake timed out.
     */
    suspend fun pingAllSources(
        onlyEnabled: Boolean = false,
        onPartialUpdate: ((Map<AnimeSource, SourceHealthInfo>) -> Unit)? = null
    ): Map<AnimeSource, SourceHealthInfo> = coroutineScope {
        val targets = if (onlyEnabled) {
            AnimeSource.entries.filter { ProviderRegistry.isEnabled(it) }
        } else {
            AnimeSource.entries
        }
        val jobs = targets.map { src ->
            async {
                val startMs = System.currentTimeMillis()
                val ok = withTimeoutOrNull(3000L) {
                    when (src) {
                        AnimeSource.ANILIST -> AniListProvider.ping()
                        AnimeSource.JIKAN -> JikanProvider.ping()
                        AnimeSource.KITSU -> KitsuProvider.ping()
                        AnimeSource.SHIKIMORI -> ShikimoriProvider.ping()
                    }
                } ?: false
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val outcomes = pushRollingOutcome(src, ok)
                val status = when {
                    ok && elapsed > SLOW_LATENCY_THRESHOLD_MS -> SourceStatus.SLOW
                    ok -> SourceStatus.OK
                    else -> SourceStatus.DEGRADED // Never poison DOWN breaker from startup ping
                }
                updateQuotaAndEmit(
                    source = src,
                    status = status,
                    latencyMs = if (ok) elapsed else null,
                    outcomes = outcomes,
                    note = if (ok) null else "BOOT PROBE SLOW/UNREACHABLE (ADVISORY)"
                )
                onPartialUpdate?.invoke(_serverHealth.value)
            }
        }
        jobs.forEach { it.await() }
        _serverHealth.value
    }

    suspend fun testSingleProvider(source: AnimeSource): SelfTestCheckResult {
        val start = System.currentTimeMillis()
        return try {
            val res = when (source) {
                AnimeSource.ANILIST -> AniListProvider.browse(
                    AnimeFilter(sort = SortOption.TRENDING),
                    page = 1,
                    perPage = 5,
                    showAdult = false,
                    priority = RequestPriority.USER,
                    bypassDedupe = true
                )
                AnimeSource.JIKAN -> JikanProvider.browse(
                    AnimeFilter(sort = SortOption.TRENDING),
                    page = 1,
                    limit = 5,
                    showAdult = false,
                    priority = RequestPriority.USER,
                    bypassDedupe = true
                )
                AnimeSource.KITSU -> KitsuProvider.browse(
                    AnimeFilter(sort = SortOption.TRENDING),
                    page = 1,
                    limit = 5,
                    showAdult = false,
                    priority = RequestPriority.USER,
                    bypassDedupe = true
                )
                AnimeSource.SHIKIMORI -> ShikimoriProvider.browse(
                    AnimeFilter(sort = SortOption.POPULARITY),
                    page = 1,
                    limit = 5,
                    showAdult = false,
                    priority = RequestPriority.USER,
                    bypassDedupe = true
                )
            }
            val dur = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            val valid = res.items.count { it.id.isNotBlank() && it.title.preferred(latestSettings.titleLanguage).isNotBlank() }
            if (valid > 0) {
                recordRealSuccess(source, dur)
            } else {
                recordRealFailure(source, "0 ITEMS RETURNED")
            }
            val lastBytes = HttpDebugLog.entries.value.firstOrNull { it.provider == source.shortCode && !it.cacheHit }?.bytes ?: 0
            SelfTestCheckResult(
                id = source.name,
                label = "${source.shortCode} // ${source.displayName}",
                passed = valid > 0,
                httpCode = 200,
                durationMs = dur,
                bytes = lastBytes,
                itemsCount = valid,
                errorNote = if (valid > 0) res.dropWarning else "0 valid items returned"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val dur = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            val code = (e as? TerminalApiException)?.code ?: 0
            recordRealFailure(source, e.message)
            SelfTestCheckResult(
                id = source.name,
                label = "${source.shortCode} // ${source.displayName}",
                passed = false,
                httpCode = code,
                durationMs = dur,
                bytes = 0,
                itemsCount = 0,
                errorNote = (e as? TerminalApiException)?.terminalMessage ?: e.message ?: "FAILED"
            )
        }
    }

    /**
     * Built-in Self-Test (SYS -> DEBUG -> [ RUN SELF-TEST ]).
     * Tests AL, MAL, KT, SH, AnimeThemes, and 1 real poster fetch bypassing cache/breaker/dedupe.
     */
    suspend fun runSelfTest(
        onProgress: ((SelfTestCheckResult) -> Unit)? = null
    ): SelfTestReport {
        NetworkMonitor.reprobe()
        val checks = mutableListOf<SelfTestCheckResult>()
        val providers = listOf(
            AnimeSource.ANILIST,
            AnimeSource.JIKAN,
            AnimeSource.KITSU,
            AnimeSource.SHIKIMORI
        )
        for (src in providers) {
            val r = testSingleProvider(src)
            checks.add(r)
            onProgress?.invoke(r)
        }

        // Extra 5: AnimeThemes
        val atStart = System.currentTimeMillis()
        val atRes = runCatching { AnimeThemesProvider.selfTest() }.getOrElse { false to (it.message ?: "ERR") }
        val atDur = (System.currentTimeMillis() - atStart).coerceAtLeast(1L)
        val atBytes = HttpDebugLog.entries.value.firstOrNull { it.provider == "AT" && !it.cacheHit }?.bytes ?: 0
        val atCheck = SelfTestCheckResult(
            id = "ANIMETHEMES",
            label = "AT // ANIMETHEMES",
            passed = atRes.first,
            httpCode = if (atRes.first) 200 else 0,
            durationMs = atDur,
            bytes = atBytes,
            itemsCount = if (atRes.first) 3 else 0,
            errorNote = if (atRes.first) null else atRes.second
        )
        checks.add(atCheck)
        onProgress?.invoke(atCheck)

        // Check 6: Sample Poster Image fetch
        val sampleUrl = runCatching {
            val probe = AniListProvider.browse(
                AnimeFilter(sort = SortOption.TRENDING),
                page = 1,
                perPage = 1,
                showAdult = false,
                bypassDedupe = true
            ).items.firstOrNull()?.poster?.best
            probe?.takeIf { it.startsWith("http") }
        }.getOrNull() ?: "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/bx1-CXtrrkMpJ8Zq.png"

        val imgQuad = NetworkClient.testImageFetch(sampleUrl)
        val imgCheck = SelfTestCheckResult(
            id = "POSTER_IMG",
            label = "CDN // SAMPLE POSTER",
            passed = imgQuad.fourth == null && imgQuad.third > 100,
            httpCode = imgQuad.first,
            durationMs = imgQuad.second,
            bytes = imgQuad.third,
            itemsCount = if (imgQuad.fourth == null) 1 else 0,
            errorNote = imgQuad.fourth
        )
        checks.add(imgCheck)
        onProgress?.invoke(imgCheck)

        return SelfTestReport(ranAtMs = System.currentTimeMillis(), checks = checks)
    }

    /** Clears circuit breakers, rate limit queues, and API/query caches WITHOUT touching user's LibraryDao! */
    suspend fun recoverAll() {
        resetSourceHealth(null)
        NetworkClient.resetAllQueuesAndLimiters()
        clearCache()
        NetworkMonitor.reprobe()
        _recoverRevision.value += 1L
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
        val effectivePrimary = if (ProviderRegistry.isEnabled(source)) source else orderedCandidates(source, true, forceRefresh).first()
        val key = "$CACHE_BUSTER:browse:${effectivePrimary.name}:${filterCacheKey(filter)}:p=$page:a=$showAdult"

        if (!forceRefresh) {
            listMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < ttlMs && mem.value.items.isNotEmpty()) {
                    val sanitized = sanitizeAdult(mem.value, showAdult)
                    HttpDebugLog.recordCacheHit(effectivePrimary, "mem:browse:${filter.sort.name.lowercase()}")
                    return sanitized
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < ttlMs) {
                val decoded = runCatching {
                    withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(cached.payloadJson) }
                }.getOrNull()
                if (decoded != null && decoded.first.isNotEmpty()) {
                    val (items, hasNext, actualSrc) = decoded
                    val filteredItems = if (showAdult) items else items.filterNot { it.resolvedIsAdult }
                    if (filteredItems.isNotEmpty()) {
                        val result = PageResult(filteredItems, hasNext, actualSrc, isFallback = actualSrc != source)
                        listMemCache.put(key, MemEntry(result, cached.updatedAtMs))
                        HttpDebugLog.recordCacheHit(actualSrc, "db:browse:${filter.sort.name.lowercase()}", cached.payloadJson.length)
                        return result
                    }
                }
            }
        } else {
            resetSourceHealth(effectivePrimary)
        }

        val order = orderedCandidates(source, allowFallback, forceRefresh)
        val hasFallback = allowFallback && order.size > 1
        val perProviderErrors = mutableListOf<String>()
        val expectsItems = filter.isEmpty || (filter.genres.isEmpty() && filter.tags.isEmpty() && filter.query.isBlank() && filter.year == null && filter.studio == null)

        for (candidate in order) {
            val startMs = System.currentTimeMillis()
            val canFailOver = hasFallback && candidate != order.last()
            val retries = if (canFailOver) 0 else 1
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, page, 20, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                    AnimeSource.JIKAN -> JikanProvider.browse(filter, page, 20, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, page, 20, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                    AnimeSource.SHIKIMORI -> ShikimoriProvider.browse(filter, page, 20, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                }
                val filteredItems = if (showAdult) result.items else result.items.filterNot { it.resolvedIsAdult }
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

                if (filteredItems.isEmpty() && expectsItems && order.size > 1 && candidate != order.last()) {
                    recordRealFailure(candidate, "EMPTY DISCOVERY RESPONSE")
                    perProviderErrors.add("${candidate.shortCode}: 0 ITEMS")
                    continue
                }

                recordRealSuccess(candidate, elapsed)
                val tagged = result.copy(
                    items = filteredItems,
                    isFallback = candidate != source
                )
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
                val reason = summarizeError(e)
                recordRealFailure(candidate, reason)
                perProviderErrors.add("${candidate.shortCode}: $reason")
            }
        }

        readStaleList(key, source, showAdult)?.let { stale ->
            if (stale.items.isNotEmpty()) return stale
        }
        val breakdown = perProviderErrors.joinToString(" | ").ifBlank { "ALL SOURCES UNAVAILABLE" }
        throw TerminalApiException(0, "ERR NET // $breakdown")
    }

    suspend fun previewFilterCount(
        source: AnimeSource,
        filter: AnimeFilter,
        showAdult: Boolean
    ): Int? {
        if (filter.isEmpty) return null
        return try {
            when (source) {
                AnimeSource.ANILIST -> AniListProvider.previewCount(filter, showAdult)
                AnimeSource.JIKAN -> JikanProvider.previewCount(filter, showAdult)
                AnimeSource.KITSU -> KitsuProvider.previewCount(filter, showAdult)
                AnimeSource.SHIKIMORI -> null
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
        val effectivePrimary = if (ProviderRegistry.isEnabled(source)) source else orderedCandidates(source, true, forceRefresh).first()
        val key = "$CACHE_BUSTER:seasonal:${effectivePrimary.name}:$season:$year:$showAdult"
        if (!forceRefresh) {
            listMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < SEASONAL_STALE_MS && mem.value.items.isNotEmpty()) {
                    HttpDebugLog.recordCacheHit(effectivePrimary, "mem:seasonal:$season$year")
                    return sanitizeAdult(mem.value, showAdult)
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < SEASONAL_STALE_MS) {
                val decoded = runCatching {
                    withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(cached.payloadJson) }
                }.getOrNull()
                if (decoded != null && decoded.first.isNotEmpty()) {
                    val (items, hasNext, actualSrc) = decoded
                    val filtered = if (showAdult) items else items.filterNot { it.resolvedIsAdult }
                    if (filtered.isNotEmpty()) {
                        val result = PageResult(filtered, hasNext, actualSrc, isFallback = actualSrc != source)
                        listMemCache.put(key, MemEntry(result, cached.updatedAtMs))
                        HttpDebugLog.recordCacheHit(actualSrc, "db:seasonal:$season$year", cached.payloadJson.length)
                        return result
                    }
                }
            }
        } else {
            resetSourceHealth(effectivePrimary)
        }

        val filter = AnimeFilter(season = season, year = year, sort = SortOption.POPULARITY)
        val order = orderedCandidates(source, allowFallback, forceRefresh)
        val hasFallback = allowFallback && order.size > 1
        val perProviderErrors = mutableListOf<String>()
        for (candidate in order) {
            val startMs = System.currentTimeMillis()
            val canFailOver = hasFallback && candidate != order.last()
            val retries = if (canFailOver) 0 else 1
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, 1, 12, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                    AnimeSource.JIKAN -> {
                        val requested = JikanProvider.getSeason(year, season, 1, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                        if (requested.items.isNotEmpty()) requested else JikanProvider.getSeasonNow(1, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                    }
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, 1, 12, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                    AnimeSource.SHIKIMORI -> ShikimoriProvider.browse(filter, 1, 12, showAdult, priority, maxRetries = retries, failFastOn429 = canFailOver)
                }
                val filteredItems = if (showAdult) result.items else result.items.filterNot { it.resolvedIsAdult }
                if (filteredItems.isEmpty()) {
                    recordRealFailure(candidate, "SEASONAL EMPTY")
                    perProviderErrors.add("${candidate.shortCode}: 0 ITEMS")
                    continue
                }
                recordRealSuccess(candidate, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
                val now = System.currentTimeMillis()
                val tagged = result.copy(items = filteredItems, isFallback = candidate != source)
                listMemCache.put(key, MemEntry(tagged, now))
                val payload = withContext(Dispatchers.Default) {
                    AnimeJsonMapper.listToJsonString(tagged.items, tagged.hasNextPage, tagged.actualSource)
                }
                safeCachePut(key, payload, now)
                return tagged
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = summarizeError(e)
                recordRealFailure(candidate, reason)
                perProviderErrors.add("${candidate.shortCode}: $reason")
            }
        }

        readStaleList(key, source, showAdult)?.let { stale ->
            if (stale.items.isNotEmpty()) return stale
        }
        val breakdown = perProviderErrors.joinToString(" | ").ifBlank { "SEASONAL FETCH FAILED" }
        throw TerminalApiException(0, "ERR NET // $breakdown")
    }

    suspend fun getRecommendationsFor(anime: Anime, showAdult: Boolean = false): List<Anime> {
        val key = "$CACHE_BUSTER:homerecs:${anime.uid}:$showAdult"
        listMemCache.get(key)?.let { mem ->
            if (System.currentTimeMillis() - mem.cachedAtMs < SEASONAL_STALE_MS && mem.value.items.isNotEmpty()) {
                return mem.value.items
            }
        }
        val cached = safeCacheGet(key)
        if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < SEASONAL_STALE_MS) {
            val decoded = runCatching {
                withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(cached.payloadJson) }
            }.getOrNull()
            if (decoded != null && decoded.first.isNotEmpty()) {
                return if (showAdult) decoded.first else decoded.first.filterNot { it.resolvedIsAdult }
            }
        }

        return try {
            val rawList = when {
                anime.source == AnimeSource.ANILIST && ProviderRegistry.isEnabled(AnimeSource.ANILIST) ->
                    AniListProvider.getRecommendationsOnly(anime.id.toInt())
                anime.anilistId != null && ProviderRegistry.isEnabled(AnimeSource.ANILIST) ->
                    AniListProvider.getRecommendationsOnly(anime.anilistId)
                anime.source == AnimeSource.JIKAN || anime.malId != null -> {
                    val malId = anime.malId ?: anime.id.toInt()
                    val viaAl = if (ProviderRegistry.isEnabled(AnimeSource.ANILIST)) {
                        AniListProvider.findByMalId(malId, RequestPriority.BACKGROUND)
                    } else null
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
                                score = rec.score,
                                isAdult = rec.isAdult
                            )
                        }
                    }
                }
                else -> {
                    val q = anime.title.romaji ?: anime.title.english ?: ""
                    if (q.isNotBlank() && ProviderRegistry.isEnabled(AnimeSource.ANILIST)) {
                        AniListProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = showAdult, priority = RequestPriority.BACKGROUND)
                            .items.firstOrNull()?.let { AniListProvider.getRecommendationsOnly(it.id.toInt()) }.orEmpty()
                    } else emptyList()
                }
            }
            val list = if (showAdult) rawList else rawList.filterNot { it.resolvedIsAdult }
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

        val startMs = System.currentTimeMillis()
        try {
            val anime = when (source) {
                AnimeSource.ANILIST -> AniListProvider.getDetailCore(id.toInt(), priority)
                AnimeSource.JIKAN -> JikanProvider.getDetailCore(id.toInt())
                AnimeSource.KITSU -> KitsuProvider.getDetailCore(id)
                AnimeSource.SHIKIMORI -> ShikimoriProvider.getDetailCore(id.toInt(), priority)
            }
            recordRealSuccess(source, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
            val merged = mergePreservedSections(detailMemCache.get(key)?.value, anime)
            persistDetailSnapshot(key, merged)
            return merged to false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recordRealFailure(source, summarizeError(e))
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
        if (!ProviderRegistry.isEnabled(targetSource)) return null
        val q = anime.title.romaji ?: anime.title.english ?: return null

        return when (targetSource) {
            AnimeSource.ANILIST -> {
                if (anime.anilistId != null) return AnimeSource.ANILIST to anime.anilistId.toString()
                if (anime.malId != null) {
                    val found = AniListProvider.findByMalId(anime.malId, RequestPriority.USER)
                    if (found != null) return AnimeSource.ANILIST to found.id
                }
                runCatching {
                    AniListProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = latestSettings.showAdult, priority = RequestPriority.USER)
                        .items.firstOrNull()?.let { AnimeSource.ANILIST to it.id }
                }.getOrNull()
            }
            AnimeSource.JIKAN -> {
                if (anime.malId != null) return AnimeSource.JIKAN to anime.malId.toString()
                runCatching {
                    JikanProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = latestSettings.showAdult, priority = RequestPriority.USER)
                        .items.firstOrNull()?.let { AnimeSource.JIKAN to it.id }
                }.getOrNull()
            }
            AnimeSource.SHIKIMORI -> {
                if (anime.malId != null) return AnimeSource.SHIKIMORI to anime.malId.toString()
                runCatching {
                    ShikimoriProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = latestSettings.showAdult, priority = RequestPriority.USER)
                        .items.firstOrNull()?.let { AnimeSource.SHIKIMORI to it.id }
                }.getOrNull()
            }
            AnimeSource.KITSU -> {
                if (!anime.kitsuId.isNullOrBlank()) return AnimeSource.KITSU to anime.kitsuId
                if (anime.malId != null) {
                    val found = KitsuProvider.findByMalId(anime.malId, RequestPriority.USER)
                    if (found != null) return AnimeSource.KITSU to found.id
                }
                runCatching {
                    KitsuProvider.browse(AnimeFilter(query = q), 1, 3, showAdult = latestSettings.showAdult, priority = RequestPriority.USER)
                        .items.firstOrNull()?.let { AnimeSource.KITSU to it.id }
                }.getOrNull()
            }
        }
    }

    /** Lazy loads Detail sub-sections without any circuit breaker blocking. */
    suspend fun loadDetailSection(anime: Anime, section: DetailSection, showAdult: Boolean = latestSettings.showAdult): Anime {
        val key = "$CACHE_BUSTER:detail:${anime.source.name}:${anime.id}"
        return try {
            val updated = when (section) {
                DetailSection.STATS -> {
                    val alId = anime.anilistId ?: if (anime.malId != null) {
                        AniListProvider.findByMalId(anime.malId, RequestPriority.BACKGROUND)?.id?.toIntOrNull()
                    } else null
                    val withStats = if (alId != null) {
                        val (scores, statuses, rankings) = AniListProvider.getStats(alId)
                        anime.copy(
                            scoreDistribution = scores,
                            statusDistribution = statuses,
                            rankings = if (anime.rankings.isEmpty()) rankings else anime.rankings
                        )
                    } else anime

                    // Enrich OP/ED from AnimeThemes lazily (7-day cache) if not already populated
                    val withThemes = if (withStats.themes == null || withStats.themes.richItems.isEmpty()) {
                        val qTitle = anime.title.romaji ?: anime.title.english
                        val fetchedThemes = loadThemesCached(anime.uid, qTitle, anime.malId)
                        if (fetchedThemes != null) withStats.copy(themes = fetchedThemes) else withStats
                    } else withStats
                    withThemes
                }
                DetailSection.THEMES -> {
                    val qTitle = anime.title.romaji ?: anime.title.english
                    val atThemes = loadThemesCached(anime.uid, qTitle, anime.malId)
                    val jikanThemes = if ((atThemes == null || atThemes.richItems.isEmpty()) && anime.malId != null) {
                        runCatching { JikanProvider.getThemes(anime.malId) }.getOrNull()
                    } else null
                    val finalThemes = atThemes ?: jikanThemes ?: anime.themes
                    anime.copy(themes = finalThemes)
                }
                else -> when (anime.source) {
                    AnimeSource.ANILIST -> when (section) {
                        DetailSection.CHARACTERS -> {
                            val (chars, staff) = AniListProvider.getCharacters(anime.id.toInt())
                            anime.copy(characters = chars, staff = staff)
                        }
                        DetailSection.RELATIONS_RECS -> {
                            val (rels, recs) = AniListProvider.getRelationsAndRecommendations(anime.id.toInt())
                            anime.copy(
                                relations = if (showAdult) rels else rels.filterNot { it.isAdult },
                                recommendations = if (showAdult) recs else recs.filterNot { it.isAdult }
                            )
                        }
                        DetailSection.EPISODES -> {
                            val malId = anime.malId
                            if (malId != null) {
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
                    AnimeSource.SHIKIMORI -> when (section) {
                        DetailSection.CHARACTERS -> {
                            val (chars, staff) = ShikimoriProvider.getRoles(anime.id.toInt())
                            anime.copy(characters = chars, staff = staff)
                        }
                        DetailSection.RELATIONS_RECS -> {
                            val (rels, recs) = ShikimoriProvider.getSimilarAndRelated(anime.id.toInt(), showAdult)
                            anime.copy(relations = rels, recommendations = recs)
                        }
                        DetailSection.EPISODES -> anime.copy(episodeList = JikanProvider.getEpisodes(anime.malId ?: anime.id.toInt()))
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

    private suspend fun loadThemesCached(uid: String, title: String?, malId: Int?): com.example.data.model.AnimeThemes? {
        val dbKey = "$CACHE_BUSTER:animethemes:$uid"
        val cached = safeCacheGet(dbKey)
        if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < THEMES_STALE_MS) {
            val parsed = runCatching {
                val dummy = JSONObject().put("id", "0").put("themes", JSONObject(cached.payloadJson))
                AnimeJsonMapper.jsonToAnime(dummy).themes
            }.getOrNull()
            if (parsed != null && (parsed.openings.isNotEmpty() || parsed.endings.isNotEmpty() || parsed.richItems.isNotEmpty())) {
                HttpDebugLog.recordCacheHit(AnimeSource.ANILIST, "db:animethemes:$uid")
                return parsed
            }
        }
        val live = AnimeThemesProvider.getThemes(titleQuery = title, malId = malId) ?: return null
        val json = runCatching {
            val serialized = AnimeJsonMapper.animeToJson(
                Anime(
                    uid = uid,
                    source = AnimeSource.ANILIST,
                    id = "0",
                    title = com.example.data.model.AnimeTitle(romaji = title),
                    poster = com.example.data.model.AnimePoster(),
                    themes = live
                )
            )
            serialized.optJSONObject("themes")?.toString()
        }.getOrNull()
        if (!json.isNullOrBlank()) {
            safeCachePut(dbKey, json, System.currentTimeMillis())
        }
        return live
    }

    suspend fun identifyScreenshot(
        imageBytes: ByteArray,
        mimeType: String,
        showAdult: Boolean
    ): List<TraceMoeMatch> = TraceMoeProvider.identifyImage(imageBytes, mimeType, showAdult)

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

        return coroutineScope {
            val alDeferred = async {
                when {
                    anime.source == AnimeSource.ANILIST -> anime.score
                    !ProviderRegistry.isEnabled(AnimeSource.ANILIST) -> null
                    anime.anilistId != null -> runCatching {
                        AniListProvider.getDetailCore(anime.anilistId, RequestPriority.BACKGROUND).score
                    }.getOrNull()
                    else -> {
                        val query = anime.title.romaji ?: anime.title.english
                        if (query != null) {
                            runCatching {
                                AniListProvider.browse(AnimeFilter(query = query), page = 1, perPage = 3, showAdult = latestSettings.showAdult, priority = RequestPriority.BACKGROUND)
                                    .items.firstOrNull()?.score
                            }.getOrNull()
                        } else null
                    }
                }
            }

            val malDeferred = async {
                when {
                    anime.source == AnimeSource.JIKAN -> anime.score
                    !ProviderRegistry.isEnabled(AnimeSource.JIKAN) -> null
                    anime.malId != null -> runCatching {
                        JikanProvider.getScoreQuick(anime.malId, RequestPriority.BACKGROUND)
                    }.getOrNull()
                    else -> {
                        val query = anime.title.romaji ?: anime.title.english
                        if (query != null) {
                            runCatching {
                                JikanProvider.browse(AnimeFilter(query = query), page = 1, limit = 3, showAdult = latestSettings.showAdult, priority = RequestPriority.BACKGROUND)
                                    .items.firstOrNull()?.score
                            }.getOrNull()
                        } else null
                    }
                }
            }

            val kitsuDeferred = async {
                when {
                    anime.source == AnimeSource.KITSU -> anime.score
                    !ProviderRegistry.isEnabled(AnimeSource.KITSU) -> null
                    anime.malId != null -> runCatching {
                        KitsuProvider.findByMalId(anime.malId, RequestPriority.BACKGROUND)?.score
                    }.getOrNull()
                    else -> {
                        val query = anime.title.romaji ?: anime.title.english
                        if (query != null) {
                            runCatching {
                                KitsuProvider.browse(AnimeFilter(query = query), page = 1, limit = 3, showAdult = latestSettings.showAdult, priority = RequestPriority.BACKGROUND)
                                    .items.firstOrNull()?.score
                            }.getOrNull()
                        } else null
                    }
                }
            }

            val shDeferred = async {
                when {
                    anime.source == AnimeSource.SHIKIMORI -> anime.score
                    !ProviderRegistry.isEnabled(AnimeSource.SHIKIMORI) -> null
                    anime.malId != null -> runCatching {
                        ShikimoriProvider.getScoreQuick(anime.malId, RequestPriority.BACKGROUND)
                    }.getOrNull()
                    else -> {
                        val query = anime.title.romaji ?: anime.title.english
                        if (query != null) {
                            runCatching {
                                ShikimoriProvider.browse(AnimeFilter(query = query), page = 1, limit = 3, showAdult = latestSettings.showAdult, priority = RequestPriority.BACKGROUND)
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
                shikimoriScore = shDeferred.await(),
                loading = false,
                requested = true
            )
            val now = System.currentTimeMillis()
            crossScoreMemCache.put(key, MemEntry(scores, now))
            safeCachePut(key, AnimeJsonMapper.crossScoresToJson(scores), now)
            scores
        }
    }

    data class ScheduleFetchResult(
        val items: List<AiringScheduleItem>,
        val actualSource: AnimeSource,
        val isFallback: Boolean,
        val isCachedOffline: Boolean
    )

    suspend fun getWeeklySchedule(
        source: AnimeSource,
        startEpochSec: Long,
        endEpochSec: Long,
        weekdayName: String,
        showAdult: Boolean = false,
        allowFallback: Boolean = true,
        forceRefresh: Boolean = false,
        maxPages: Int = 2
    ): ScheduleFetchResult {
        // Schedule priority: AniList -> Shikimori -> Jikan (Kitsu has no schedule endpoint)
        val effectiveSrc = if (source == AnimeSource.KITSU) AnimeSource.ANILIST else source
        val key = "$CACHE_BUSTER:sched:${effectiveSrc.name}:$startEpochSec:$endEpochSec:$weekdayName:a=$showAdult"
        if (!forceRefresh) {
            schedMemCache.get(key)?.let { mem ->
                if (System.currentTimeMillis() - mem.cachedAtMs < SCHEDULE_STALE_MS && mem.value.isNotEmpty()) {
                    HttpDebugLog.recordCacheHit(effectiveSrc, "mem:schedule:$weekdayName")
                    val filtered = if (showAdult) mem.value else mem.value.filterNot { it.anime.resolvedIsAdult }
                    return ScheduleFetchResult(filtered, effectiveSrc, false, false)
                }
            }
            val cached = safeCacheGet(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < SCHEDULE_STALE_MS) {
                val items = runCatching {
                    withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToScheduleList(cached.payloadJson) }
                }.getOrNull()
                if (!items.isNullOrEmpty()) {
                    val filtered = if (showAdult) items else items.filterNot { it.anime.resolvedIsAdult }
                    schedMemCache.put(key, MemEntry(filtered, cached.updatedAtMs))
                    HttpDebugLog.recordCacheHit(effectiveSrc, "db:schedule:$weekdayName", cached.payloadJson.length)
                    return ScheduleFetchResult(filtered, effectiveSrc, false, false)
                }
            }
        } else {
            resetSourceHealth(effectiveSrc)
        }

        val defaultSchedOrder = listOf(AnimeSource.ANILIST, AnimeSource.SHIKIMORI, AnimeSource.JIKAN)
            .filter { ProviderRegistry.isEnabled(it) }
            .ifEmpty { listOf(AnimeSource.ANILIST, AnimeSource.SHIKIMORI, AnimeSource.JIKAN) }

        val baseOrder = if (allowFallback) {
            if (effectiveSrc in defaultSchedOrder) {
                listOf(effectiveSrc) + defaultSchedOrder.filterNot { it == effectiveSrc }
            } else {
                defaultSchedOrder
            }
        } else listOf(effectiveSrc)

        val order = if (!forceRefresh && allowFallback) {
            baseOrder.filterNot { isAdvisoryDeprioritized(it) || NetworkClient.isRateLimited(it) } +
                baseOrder.filter { isAdvisoryDeprioritized(it) || NetworkClient.isRateLimited(it) }
        } else baseOrder

        val hasFallback = allowFallback && order.size > 1
        val perProviderErrors = mutableListOf<String>()
        for (candidate in order) {
            val startMs = System.currentTimeMillis()
            val canFailOver = hasFallback && candidate != order.last()
            val retries = if (canFailOver) 0 else 1
            try {
                val rawItems = when (candidate) {
                    AnimeSource.ANILIST, AnimeSource.KITSU -> AniListProvider.getAiringSchedule(
                        startEpochSec,
                        endEpochSec,
                        showAdult,
                        maxPages = maxPages,
                        maxRetries = retries,
                        failFastOn429 = canFailOver
                    )
                    AnimeSource.SHIKIMORI -> ShikimoriProvider.getCalendar(
                        showAdult,
                        maxRetries = retries,
                        failFastOn429 = canFailOver
                    )
                    AnimeSource.JIKAN -> JikanProvider.getScheduleForWeekday(
                        weekdayName,
                        showAdult,
                        maxRetries = retries,
                        failFastOn429 = canFailOver
                    )
                }
                val items = if (showAdult) rawItems else rawItems.filterNot { it.anime.resolvedIsAdult }
                if (items.isEmpty() && candidate != order.last()) {
                    recordRealFailure(candidate, "EMPTY SCHEDULE")
                    perProviderErrors.add("${candidate.shortCode}: 0 ITEMS")
                    continue
                }
                recordRealSuccess(candidate, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
                val now = System.currentTimeMillis()
                if (items.isNotEmpty()) {
                    schedMemCache.put(key, MemEntry(items, now))
                    val jsonStr = withContext(Dispatchers.Default) {
                        AnimeJsonMapper.scheduleListToJson(items)
                    }
                    safeCachePut(key, jsonStr, now)
                }
                return ScheduleFetchResult(
                    items = items,
                    actualSource = candidate,
                    isFallback = candidate != effectiveSrc,
                    isCachedOffline = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = summarizeError(e)
                recordRealFailure(candidate, reason)
                perProviderErrors.add("${candidate.shortCode}: $reason")
            }
        }

        val stale = readStaleSchedule(key, showAdult)
        if (!stale.isNullOrEmpty()) {
            return ScheduleFetchResult(stale, effectiveSrc, false, true)
        }
        val breakdown = perProviderErrors.joinToString(" | ").ifBlank { "SCHEDULE UNAVAILABLE" }
        throw TerminalApiException(0, "ERR NET // $breakdown")
    }

    suspend fun getFilterCatalog(source: AnimeSource, showAdult: Boolean = false): List<FilterCatalogItem> {
        val memKey = "${source.name}:$showAdult"
        catalogMemCache[memKey]?.let { mem ->
            if (System.currentTimeMillis() - mem.cachedAtMs < GENRES_STALE_MS && mem.value.isNotEmpty()) {
                return StaticFilterCatalog.mergeWithStatic(mem.value, showAdult)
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
                        category = o.optString("category", "GENRES"),
                        slug = o.optString("slug").takeIf { it.isNotBlank() && it != "null" },
                        isAdult = o.optBoolean("isAdult", false)
                    )
                }.filter { it.name.isNotBlank() }
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) {
                val merged = StaticFilterCatalog.mergeWithStatic(parsed, showAdult)
                catalogMemCache[memKey] = MemEntry(merged, cached.updatedAtMs)
                return merged
            }
        }

        val fetched = try {
            when (source) {
                AnimeSource.ANILIST -> AniListProvider.getFilterCatalog(showAdult)
                AnimeSource.JIKAN -> JikanProvider.getFilterCatalog(showAdult)
                AnimeSource.KITSU -> KitsuProvider.getFilterCatalog(showAdult)
                AnimeSource.SHIKIMORI -> ShikimoriProvider.getFilterCatalog(showAdult)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val merged = StaticFilterCatalog.mergeWithStatic(fetched, showAdult)
        if (fetched.isNotEmpty()) {
            val now = System.currentTimeMillis()
            catalogMemCache[memKey] = MemEntry(merged, now)
            val arr = JSONArray()
            merged.forEach { item ->
                arr.put(JSONObject().apply {
                    put("name", item.name)
                    put("category", item.category)
                    if (item.slug != null) put("slug", item.slug)
                    put("isAdult", item.isAdult)
                })
            }
            safeCachePut(dbKey, arr.toString(), now)
        }
        return merged
    }

    suspend fun getGenres(source: AnimeSource, showAdult: Boolean = false): List<String> {
        genresMemCache[source]?.let { mem ->
            if (!showAdult && System.currentTimeMillis() - mem.cachedAtMs < GENRES_STALE_MS) {
                HttpDebugLog.recordCacheHit(source, "mem:genres")
                return mem.value
            }
        }
        val catalog = getFilterCatalog(source, showAdult = showAdult)
        val genres = catalog.filter { it.category == "GENRES" }
            .map { it.name }
            .ifEmpty { StaticFilterCatalog.buildStaticItems(showAdult).filter { it.category == "GENRES" }.map { it.name } }
        if (!showAdult) {
            genresMemCache[source] = MemEntry(genres, System.currentTimeMillis())
        }
        return genres
    }

    suspend fun getRandomPopular(source: AnimeSource, showAdult: Boolean): Anime? {
        for (candidate in orderedCandidates(source, allowFallback = true, forceRefresh = false)) {
            val startMs = System.currentTimeMillis()
            try {
                val pick = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.getRandomPopular(showAdult)
                    AnimeSource.JIKAN -> JikanProvider.getRandomPopular(showAdult)
                    AnimeSource.KITSU -> KitsuProvider.getRandomPopular(showAdult)
                    AnimeSource.SHIKIMORI -> ShikimoriProvider.getRandomPopular(showAdult)
                }
                if (pick != null && (showAdult || !pick.resolvedIsAdult)) {
                    recordRealSuccess(candidate, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
                    return pick
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordRealFailure(candidate, summarizeError(e))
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

    private fun sanitizeAdult(page: PageResult<Anime>, showAdult: Boolean): PageResult<Anime> {
        if (showAdult) return page
        return page.copy(items = page.items.filterNot { it.resolvedIsAdult })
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

    private suspend fun readStaleList(key: String, primary: AnimeSource, showAdult: Boolean): PageResult<Anime>? {
        val stale = safeCacheGet(key) ?: return null
        val decoded = runCatching {
            withContext(Dispatchers.Default) { AnimeJsonMapper.jsonStringToList(stale.payloadJson) }
        }.getOrNull() ?: return null
        val items = if (showAdult) decoded.first else decoded.first.filterNot { it.resolvedIsAdult }
        if (items.isEmpty()) return null
        return PageResult(
            items = items,
            hasNextPage = decoded.second,
            actualSource = decoded.third,
            isFallback = decoded.third != primary,
            isCachedOffline = true
        )
    }

    private suspend fun readStaleSchedule(key: String, showAdult: Boolean): List<AiringScheduleItem>? {
        val stale = safeCacheGet(key) ?: return null
        val decoded = runCatching {
            withContext(Dispatchers.Default) { AnimeJsonMapper.jsonToScheduleList(stale.payloadJson) }
        }.getOrNull() ?: return null
        return if (showAdult) decoded else decoded.filterNot { it.anime.resolvedIsAdult }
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

    internal fun orderedCandidates(
        primary: AnimeSource,
        allowFallback: Boolean,
        forceRefresh: Boolean
    ): List<AnimeSource> {
        val base = latestSettings.orderedEnabledSources(primary)
        if (!allowFallback) return listOf(base.first())
        if (forceRefresh) return base
        val healthy = base.filterNot { isAdvisoryDeprioritized(it) || NetworkClient.isRateLimited(it) }
        val degradedOnly = base.filter { isAdvisoryDeprioritized(it) && !NetworkClient.isRateLimited(it) }
        val rateLimited = base.filter { NetworkClient.isRateLimited(it) }
        return healthy + degradedOnly + rateLimited
    }

    private fun summarizeError(e: Exception): String {
        val raw = (e as? TerminalApiException)?.terminalMessage ?: e.message ?: "ERROR"
        return when {
            raw.contains("429") -> "HTTP 429"
            raw.contains("408") || raw.contains("TIMEOUT", true) -> "TIMEOUT"
            raw.contains("500") -> "HTTP 500"
            raw.contains("502") || raw.contains("503") || raw.contains("504") -> "HTTP 503"
            raw.contains("404") -> "HTTP 404"
            raw.contains("OFFLINE", true) || raw.contains("DNS", true) -> "DNS/OFFLINE"
            else -> raw.removePrefix("ERR NET // ").take(24)
        }
    }

    internal fun filterCacheKey(f: AnimeFilter): String {
        val q = f.query.trim().lowercase()
        val g = f.genres.map { it.trim().lowercase() }.sorted().joinToString(",")
        val exG = f.excludedGenres.map { it.trim().lowercase() }.sorted().joinToString(",")
        val t = f.tags.map { it.trim().lowercase() }.sorted().joinToString(",")
        val exT = f.excludedTags.map { it.trim().lowercase() }.sorted().joinToString(",")
        return "q=$q|f=${f.format ?: ""}|st=${f.status ?: ""}|se=${f.season ?: ""}|y=${f.year ?: ""}|yf=${f.yearFrom ?: ""}|yt=${f.yearTo ?: ""}|stu=${f.studio ?: ""}|g=$g|eg=$exG|t=$t|et=$exT|s=${f.sort.name}|m=${f.resolvedMinScoreTenths}"
    }
}
