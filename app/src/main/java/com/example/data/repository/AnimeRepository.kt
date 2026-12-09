package com.example.data.repository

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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

class AnimeRepository(private val apiCacheDao: ApiCacheDao) {

    companion object {
        private const val LIST_STALE_MS = 10 * 60 * 1000L // 10 min
        private const val DETAIL_STALE_MS = 60 * 60 * 1000L // 60 min
    }

    suspend fun pingAllSources(): Map<AnimeSource, Boolean> = coroutineScope {
        val al = async { AniListProvider.ping() }
        val mal = async { JikanProvider.ping() }
        val kt = async { KitsuProvider.ping() }
        mapOf(
            AnimeSource.ANILIST to al.await(),
            AnimeSource.JIKAN to mal.await(),
            AnimeSource.KITSU to kt.await()
        )
    }

    suspend fun browse(
        source: AnimeSource,
        filter: AnimeFilter,
        page: Int = 1,
        showAdult: Boolean = false,
        allowFallback: Boolean = true,
        forceRefresh: Boolean = false
    ): PageResult<Anime> {
        val key = "browse:${source.name}:${filter.hashCode()}:$page:$showAdult"
        if (!forceRefresh) {
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < LIST_STALE_MS) {
                val (items, hasNext, actualSrc) = AnimeJsonMapper.jsonStringToList(cached.payloadJson)
                return PageResult(items, hasNext, actualSrc)
            }
        }

        val order = if (allowFallback) fallbackOrder(source) else listOf(source)
        var lastError: Exception? = null
        for ((idx, candidate) in order.withIndex()) {
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, page, 20, showAdult)
                    AnimeSource.JIKAN -> JikanProvider.browse(filter, page, 20, showAdult)
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, page, 20)
                }
                if (result.items.isNotEmpty() || idx == order.lastIndex) {
                    val tagged = result.copy(isFallback = idx > 0)
                    apiCacheDao.put(
                        ApiCacheEntity(
                            cacheKey = key,
                            payloadJson = AnimeJsonMapper.listToJsonString(
                                tagged.items,
                                tagged.hasNextPage,
                                tagged.actualSource
                            ),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    return tagged
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        val stale = apiCacheDao.get(key)
        if (stale != null) {
            val (items, hasNext, actualSrc) = AnimeJsonMapper.jsonStringToList(stale.payloadJson)
            return PageResult(items, hasNext, actualSrc, isCachedOffline = true)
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
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < LIST_STALE_MS) {
                val (items, hasNext, actualSrc) = AnimeJsonMapper.jsonStringToList(cached.payloadJson)
                return PageResult(items, hasNext, actualSrc)
            }
        }

        val filter = AnimeFilter(season = season, year = year, sort = SortOption.POPULARITY)
        val order = if (allowFallback) fallbackOrder(source) else listOf(source)
        var lastError: Exception? = null
        for ((idx, candidate) in order.withIndex()) {
            try {
                val result = when (candidate) {
                    AnimeSource.ANILIST -> AniListProvider.browse(filter, 1, 12, showAdult)
                    AnimeSource.JIKAN -> JikanProvider.getSeasonNow(1)
                    AnimeSource.KITSU -> KitsuProvider.browse(filter, 1, 12)
                }
                if (result.items.isNotEmpty()) {
                    val tagged = result.copy(isFallback = idx > 0)
                    apiCacheDao.put(
                        ApiCacheEntity(
                            cacheKey = key,
                            payloadJson = AnimeJsonMapper.listToJsonString(
                                tagged.items,
                                tagged.hasNextPage,
                                tagged.actualSource
                            ),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    return tagged
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        val stale = apiCacheDao.get(key)
        if (stale != null) {
            val (items, hasNext, actualSrc) = AnimeJsonMapper.jsonStringToList(stale.payloadJson)
            return PageResult(items, hasNext, actualSrc, isCachedOffline = true)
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
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < DETAIL_STALE_MS) {
                return AnimeJsonMapper.jsonToAnime(JSONObject(cached.payloadJson)) to false
            }
        }

        try {
            val anime = when (source) {
                AnimeSource.ANILIST -> AniListProvider.getDetail(id.toInt())
                AnimeSource.JIKAN -> JikanProvider.getDetail(id.toInt())
                AnimeSource.KITSU -> KitsuProvider.getDetail(id)
            }
            apiCacheDao.put(
                ApiCacheEntity(
                    cacheKey = key,
                    payloadJson = AnimeJsonMapper.animeToJson(anime).toString(),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            return anime to false
        } catch (e: Exception) {
            val stale = apiCacheDao.get(key)
            if (stale != null) {
                return AnimeJsonMapper.jsonToAnime(JSONObject(stale.payloadJson)) to true
            }
            throw e
        }
    }

    suspend fun getCrossSourceScores(anime: Anime): CrossSourceScores = coroutineScope {
        val alDeferred = async {
            when (anime.source) {
                AnimeSource.ANILIST -> anime.score
                else -> {
                    val query = anime.title.romaji ?: anime.title.english
                    if (query != null) {
                        runCatching {
                            AniListProvider.browse(AnimeFilter(query = query), page = 1, perPage = 3)
                                .items.firstOrNull()?.score
                        }.getOrNull()
                    } else null
                }
            }
        }

        val malDeferred = async {
            when {
                anime.source == AnimeSource.JIKAN -> anime.score
                anime.malId != null -> runCatching { JikanProvider.getScoreQuick(anime.malId) }.getOrNull()
                else -> {
                    val query = anime.title.romaji ?: anime.title.english
                    if (query != null) {
                        runCatching {
                            JikanProvider.browse(AnimeFilter(query = query), page = 1, limit = 3)
                                .items.firstOrNull()?.score
                        }.getOrNull()
                    } else null
                }
            }
        }

        val kitsuDeferred = async {
            when {
                anime.source == AnimeSource.KITSU -> anime.score
                anime.malId != null -> runCatching { KitsuProvider.findByMalId(anime.malId)?.score }.getOrNull()
                else -> {
                    val query = anime.title.romaji ?: anime.title.english
                    if (query != null) {
                        runCatching {
                            KitsuProvider.browse(AnimeFilter(query = query), page = 1, limit = 3)
                                .items.firstOrNull()?.score
                        }.getOrNull()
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
        val key = "sched:${source.name}:$startEpochSec:$endEpochSec:$weekdayName"
        if (!forceRefresh) {
            val cached = apiCacheDao.get(key)
            if (cached != null && System.currentTimeMillis() - cached.updatedAtMs < LIST_STALE_MS) {
                return AnimeJsonMapper.jsonToScheduleList(cached.payloadJson) to false
            }
        }

        val order = if (allowFallback) {
            if (source == AnimeSource.JIKAN) listOf(AnimeSource.JIKAN, AnimeSource.ANILIST)
            else listOf(AnimeSource.ANILIST, AnimeSource.JIKAN)
        } else listOf(source)

        var lastError: Exception? = null
        for (candidate in order) {
            try {
                val items = when (candidate) {
                    AnimeSource.ANILIST, AnimeSource.KITSU -> AniListProvider.getAiringSchedule(startEpochSec, endEpochSec)
                    AnimeSource.JIKAN -> JikanProvider.getScheduleForWeekday(weekdayName)
                }
                apiCacheDao.put(
                    ApiCacheEntity(
                        cacheKey = key,
                        payloadJson = AnimeJsonMapper.scheduleListToJson(items),
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                return items to false
            } catch (e: Exception) {
                lastError = e
            }
        }

        val stale = apiCacheDao.get(key)
        if (stale != null) {
            return AnimeJsonMapper.jsonToScheduleList(stale.payloadJson) to true
        }
        throw (lastError ?: TerminalApiException(0, "ERR NET // SCHEDULE UNAVAILABLE"))
    }

    suspend fun getGenres(source: AnimeSource): List<String> {
        val key = "genres:${source.name}"
        val cached = apiCacheDao.get(key)
        if (cached != null) {
            val arr = JSONArray(cached.payloadJson)
            return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }
        val list = runCatching {
            when (source) {
                AnimeSource.ANILIST -> AniListProvider.getGenres()
                AnimeSource.JIKAN -> JikanProvider.getGenres()
                AnimeSource.KITSU -> KitsuProvider.getGenres()
            }
        }.getOrElse {
            listOf(
                "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
                "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life",
                "Sports", "Supernatural", "Thriller"
            )
        }
        apiCacheDao.put(
            ApiCacheEntity(
                cacheKey = key,
                payloadJson = JSONArray(list).toString(),
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return list
    }

    suspend fun getRandomPopular(source: AnimeSource, showAdult: Boolean): Anime? {
        return runCatching {
            when (source) {
                AnimeSource.ANILIST -> AniListProvider.getRandomPopular(showAdult)
                AnimeSource.JIKAN -> JikanProvider.getRandomPopular()
                AnimeSource.KITSU -> KitsuProvider.getRandomPopular()
            }
        }.getOrNull()
    }

    suspend fun clearCache() {
        apiCacheDao.clearAll()
    }

    private fun fallbackOrder(primary: AnimeSource): List<AnimeSource> = when (primary) {
        AnimeSource.ANILIST -> listOf(AnimeSource.ANILIST, AnimeSource.JIKAN, AnimeSource.KITSU)
        AnimeSource.JIKAN -> listOf(AnimeSource.JIKAN, AnimeSource.ANILIST, AnimeSource.KITSU)
        AnimeSource.KITSU -> listOf(AnimeSource.KITSU, AnimeSource.ANILIST, AnimeSource.JIKAN)
    }
}
