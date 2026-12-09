package com.example.data.api

import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeEpisode
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeRecommendation
import com.example.data.model.AnimeRelation
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeTitle
import com.example.data.model.ExternalLinkItem
import com.example.data.model.PageResult
import com.example.data.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.random.Random

object JikanProvider {
    private const val BASE = "https://api.jikan.moe/v4"
    private val rateMutex = Mutex()
    private var nextAllowedCallMs = 0L

    private val defaultGenreIdMap = mapOf(
        "action" to 1,
        "adventure" to 2,
        "racing" to 3,
        "comedy" to 4,
        "avant garde" to 5,
        "mythology" to 6,
        "mystery" to 7,
        "drama" to 8,
        "ecchi" to 9,
        "fantasy" to 10,
        "strategy game" to 11,
        "horror" to 14,
        "kids" to 15,
        "mahou shoujo" to 66,
        "mecha" to 18,
        "music" to 19,
        "parody" to 20,
        "samurai" to 21,
        "romance" to 22,
        "school" to 23,
        "sci-fi" to 24,
        "shoujo" to 25,
        "shounen" to 27,
        "space" to 29,
        "sports" to 30,
        "super power" to 31,
        "vampire" to 32,
        "harem" to 35,
        "slice of life" to 36,
        "supernatural" to 37,
        "military" to 38,
        "detective" to 39,
        "psychological" to 40,
        "suspense" to 41,
        "thriller" to 41,
        "seinen" to 42,
        "josei" to 43,
        "award winning" to 46,
        "gourmet" to 47,
        "workplace" to 48,
        "isekai" to 62,
        "psychological thriller" to 40
    )

    @Volatile
    private var genreIdMap: Map<String, Int> = defaultGenreIdMap

    private suspend fun reserveRateSlot() {
        val waitMs = rateMutex.withLock {
            val now = System.currentTimeMillis()
            val scheduled = maxOf(now, nextAllowedCallMs)
            nextAllowedCallMs = scheduled + 360L
            (scheduled - now).coerceAtLeast(0L)
        }
        if (waitMs > 0L) delay(waitMs)
    }

    private suspend fun throttledGet(pathAndQuery: String, maxRetries: Int = 1): JSONObject {
        reserveRateSlot()
        val raw = NetworkClient.getString("$BASE$pathAndQuery", maxRetries = maxRetries)
        return withContext(Dispatchers.Default) { JSONObject(raw) }
    }

    suspend fun ping(): Boolean {
        return try {
            val raw = NetworkClient.getString("$BASE/anime?limit=1", maxRetries = 0, fastPing = true)
            JSONObject(raw).optJSONArray("data") != null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun browse(
        filter: AnimeFilter,
        page: Int = 1,
        limit: Int = 20,
        showAdult: Boolean = false
    ): PageResult<Anime> {
        val hasQuery = filter.query.isNotBlank()
        val hasExtra = hasQuery || filter.format != null || filter.status != null ||
            filter.genres.isNotEmpty() || filter.minScore > 0

        if (!hasExtra) {
            if (filter.season != null && filter.year != null) {
                return getSeason(filter.year, filter.season.lowercase(), page)
            }
            if (filter.year == null && filter.season == null) {
                when (filter.sort) {
                    SortOption.TRENDING -> return getTop("airing", page, limit)
                    SortOption.POPULARITY -> return getTop("bypopularity", page, limit)
                    SortOption.SCORE -> return getTop(null, page, limit)
                    else -> {}
                }
            }
        }

        val params = mutableListOf<String>()
        params.add("page=$page")
        params.add("limit=${limit.coerceIn(1, 25)}")
        if (!showAdult) params.add("sfw=true")
        if (hasQuery) {
            params.add("q=${URLEncoder.encode(filter.query.trim(), "UTF-8")}")
        }
        filter.format?.let { params.add("type=${it.lowercase()}") }
        filter.status?.let {
            val st = when (it.uppercase()) {
                "AIRING", "RELEASING" -> "airing"
                "FINISHED" -> "complete"
                "UPCOMING" -> "upcoming"
                else -> it.lowercase()
            }
            params.add("status=$st")
        }
        if (filter.minScore > 0) params.add("min_score=${filter.minScore}")
        if (filter.genres.isNotEmpty()) {
            val ids = resolveGenreIds(filter.genres)
            if (ids.isNotEmpty()) params.add("genres=${ids.joinToString(",")}")
        }

        // Apply season/year date bounds when combined with search or other filters
        val yearVal = filter.year
        val seasonVal = filter.season?.uppercase()
        if (yearVal != null) {
            val (startDate, endDate) = when (seasonVal) {
                "WINTER" -> "$yearVal-01-01" to "$yearVal-03-31"
                "SPRING" -> "$yearVal-04-01" to "$yearVal-06-30"
                "SUMMER" -> "$yearVal-07-01" to "$yearVal-09-30"
                "FALL" -> "$yearVal-10-01" to "$yearVal-12-31"
                else -> "$yearVal-01-01" to "$yearVal-12-31"
            }
            params.add("start_date=$startDate")
            params.add("end_date=$endDate")
        }

        when (filter.sort) {
            SortOption.TRENDING -> {
                if (!hasQuery) {
                    params.add("order_by=members")
                    params.add("sort=desc")
                }
            }
            SortOption.POPULARITY -> {
                params.add("order_by=popularity")
                params.add("sort=asc")
            }
            SortOption.SCORE -> {
                params.add("order_by=score")
                params.add("sort=desc")
            }
            SortOption.NEWEST -> {
                params.add("order_by=start_date")
                params.add("sort=desc")
            }
            SortOption.TITLE_AZ -> {
                params.add("order_by=title")
                params.add("sort=asc")
            }
        }

        val json = throttledGet("/anime?${params.joinToString("&")}")
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    private suspend fun resolveGenreIds(genres: List<String>): List<Int> {
        val currentMap = genreIdMap
        val mapped = genres.mapNotNull { g ->
            val key = g.trim().lowercase()
            currentMap[key] ?: when (key) {
                "thriller" -> currentMap["suspense"]
                else -> null
            }
        }
        if (mapped.size == genres.size) return mapped
        return try {
            fetchGenreMap()
            genres.mapNotNull { genreIdMap[it.trim().lowercase()] }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mapped
        }
    }

    suspend fun getTop(filter: String?, page: Int = 1, limit: Int = 20): PageResult<Anime> {
        val f = if (filter != null) "&filter=$filter" else ""
        val json = throttledGet("/top/anime?page=$page&limit=${limit.coerceIn(1, 25)}&sfw=true$f")
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    suspend fun getSeasonNow(page: Int = 1): PageResult<Anime> {
        val json = throttledGet("/seasons/now?page=$page&limit=20&sfw=true")
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    suspend fun getSeason(year: Int, season: String, page: Int = 1): PageResult<Anime> {
        val json = throttledGet("/seasons/$year/${season.lowercase()}?page=$page&limit=20&sfw=true")
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    suspend fun getScheduleForWeekday(weekday: String): List<AiringScheduleItem> {
        val json = throttledGet("/schedules?filter=${weekday.lowercase()}&sfw=true&limit=25")
        return withContext(Dispatchers.Default) {
            val arr = json.optJSONArray("data") ?: JSONArray()
            val nowSec = System.currentTimeMillis() / 1000L
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val anime = parseAnime(arr.getJSONObject(i))
                    add(AiringScheduleItem(anime = anime, episode = 1, airingAtSeconds = nowSec))
                }
            }
        }
    }

    suspend fun getDetail(malId: Int): Anime = coroutineScope {
        val fullJson = throttledGet("/anime/$malId/full")
        val dataObj = fullJson.optJSONObject("data")
            ?: throw TerminalApiException(404, "ERR 404 // ANIME NOT FOUND ON MAL")
        val base = withContext(Dispatchers.Default) { parseAnime(dataObj) }

        val charsDef = async {
            try {
                val cJson = throttledGet("/anime/$malId/characters", maxRetries = 0)
                withContext(Dispatchers.Default) {
                    val arr = cJson.optJSONArray("data") ?: JSONArray()
                    List(minOf(arr.length(), 14)) { i ->
                        val obj = arr.getJSONObject(i)
                        val charObj = obj.optJSONObject("character")
                        val vas = obj.optJSONArray("voice_actors")
                        var jpVa: JSONObject? = null
                        if (vas != null) {
                            for (v in 0 until vas.length()) {
                                val candidate = vas.getJSONObject(v)
                                if (candidate.optString("language").equals("Japanese", true)) {
                                    jpVa = candidate.optJSONObject("person")
                                    break
                                }
                            }
                        }
                        AnimeCharacter(
                            name = charObj?.optString("name").orEmpty(),
                            role = obj.optString("role", "Supporting").uppercase(),
                            imageUrl = charObj?.optJSONObject("images")?.optJSONObject("jpg")?.optString("image_url"),
                            voiceActorName = jpVa?.optString("name"),
                            voiceActorImageUrl = jpVa?.optJSONObject("images")?.optJSONObject("jpg")?.optString("image_url")
                        )
                    }.filter { it.name.isNotBlank() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

        val episodesDef = async {
            try {
                val eJson = throttledGet("/anime/$malId/episodes", maxRetries = 0)
                withContext(Dispatchers.Default) {
                    val arr = eJson.optJSONArray("data") ?: JSONArray()
                    List(arr.length()) { i ->
                        val ep = arr.getJSONObject(i)
                        AnimeEpisode(
                            number = ep.optInt("mal_id", i + 1),
                            title = ep.optString("title").takeIf { it.isNotBlank() && it != "null" },
                            airDate = ep.optString("aired").take(10).takeIf { it.isNotBlank() && it != "null" }
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

        val recsDef = async {
            try {
                val rJson = throttledGet("/anime/$malId/recommendations", maxRetries = 0)
                withContext(Dispatchers.Default) {
                    val arr = rJson.optJSONArray("data") ?: JSONArray()
                    List(minOf(arr.length(), 10)) { i ->
                        val entry = arr.getJSONObject(i).getJSONObject("entry")
                        AnimeRecommendation(
                            id = entry.getInt("mal_id").toString(),
                            source = AnimeSource.JIKAN,
                            title = entry.optString("title"),
                            coverUrl = entry.optJSONObject("images")?.optJSONObject("jpg")?.optString("large_image_url"),
                            score = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

        val picsDef = async {
            try {
                val pJson = throttledGet("/anime/$malId/pictures", maxRetries = 0)
                withContext(Dispatchers.Default) {
                    val arr = pJson.optJSONArray("data") ?: JSONArray()
                    List(minOf(arr.length(), 8)) { i ->
                        arr.getJSONObject(i).optJSONObject("jpg")?.optString("large_image_url").orEmpty()
                    }.filter { it.isNotBlank() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

        base.copy(
            characters = charsDef.await(),
            episodeList = episodesDef.await(),
            recommendations = recsDef.await(),
            pictures = picsDef.await()
        )
    }

    suspend fun getScoreQuick(malId: Int): Double? {
        return try {
            val json = throttledGet("/anime/$malId", maxRetries = 0)
            val d = json.optJSONObject("data") ?: return null
            if (d.isNull("score")) null else d.optDouble("score")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getGenres(): List<String> {
        try {
            fetchGenreMap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall back to built-in MAL genres
        }
        return genreIdMap.keys
            .filter { it != "thriller" && it != "psychological thriller" }
            .distinct()
            .sorted()
            .map { key ->
                key.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            }
    }

    private suspend fun fetchGenreMap() {
        val json = throttledGet("/genres/anime")
        val arr = json.optJSONArray("data") ?: JSONArray()
        val map = defaultGenreIdMap.toMutableMap()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.optString("name")
            val id = obj.optInt("mal_id")
            if (name.isNotBlank() && id > 0 && !name.equals("Hentai", true)) {
                map[name.lowercase()] = id
            }
        }
        genreIdMap = map
    }

    suspend fun getRandomPopular(): Anime? {
        val page = Random.nextInt(1, 6)
        return getTop("bypopularity", page, 20).items.randomOrNull()
    }

    private fun parseAnimePage(json: JSONObject): PageResult<Anime> {
        val pag = json.optJSONObject("pagination")
        val hasNext = pag?.optBoolean("has_next_page", false) == true
        val arr = json.optJSONArray("data") ?: JSONArray()
        val list = List(arr.length()) { parseAnime(arr.getJSONObject(it)) }
        return PageResult(list, hasNext, AnimeSource.JIKAN)
    }

    private fun parseAnime(a: JSONObject): Anime {
        val id = a.getInt("mal_id")
        val jpg = a.optJSONObject("images")?.optJSONObject("jpg")
        val small = jpg?.optString("small_image_url").orEmpty()
        val med = jpg?.optString("image_url").orEmpty()
        val large = jpg?.optString("large_image_url").orEmpty().ifBlank { med }

        val genresArr = a.optJSONArray("genres") ?: JSONArray()
        val genres = List(genresArr.length()) { genresArr.getJSONObject(it).optString("name") }
            .filter { it.isNotBlank() }

        val studiosArr = a.optJSONArray("studios") ?: JSONArray()
        val studios = List(studiosArr.length()) { studiosArr.getJSONObject(it).optString("name") }
            .filter { it.isNotBlank() }

        val extArr = a.optJSONArray("external") ?: JSONArray()
        val links = List(extArr.length()) {
            val e = extArr.getJSONObject(it)
            ExternalLinkItem(e.optString("name"), e.optString("url"))
        }.filter { it.url.isNotBlank() }

        val relArr = a.optJSONArray("relations") ?: JSONArray()
        val relations = buildList {
            for (i in 0 until relArr.length()) {
                val r = relArr.getJSONObject(i)
                val relType = r.optString("relation")
                val entries = r.optJSONArray("entry") ?: continue
                for (j in 0 until entries.length()) {
                    val e = entries.getJSONObject(j)
                    if (!e.optString("type").equals("anime", true)) continue
                    add(
                        AnimeRelation(
                            relationType = relType,
                            id = e.getInt("mal_id").toString(),
                            source = AnimeSource.JIKAN,
                            title = e.optString("name"),
                            coverUrl = null,
                            format = null
                        )
                    )
                }
            }
        }

        val aired = a.optJSONObject("aired")
        val startDate = aired?.optString("from")?.take(10)?.takeIf { it.isNotBlank() && it != "null" }
        val endDate = aired?.optString("to")?.take(10)?.takeIf { it.isNotBlank() && it != "null" }
        val durationStr = a.optString("duration")
        val durationMin = Regex("(\\d+)\\s*min").find(durationStr)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val statusNormalized = when (a.optString("status")) {
            "Currently Airing" -> "AIRING"
            "Finished Airing" -> "FINISHED"
            "Not yet aired" -> "UPCOMING"
            else -> a.optString("status").takeIf { it.isNotBlank() && it != "null" }
        }

        val trailerObj = a.optJSONObject("trailer")
        val trailerUrl = trailerObj?.optString("url")?.takeIf { it.isNotBlank() && it != "null" }
            ?: trailerObj?.optString("youtube_id")?.takeIf { it.isNotBlank() && it != "null" }
                ?.let { "https://www.youtube.com/watch?v=$it" }

        return Anime(
            uid = "jikan:$id",
            source = AnimeSource.JIKAN,
            id = id.toString(),
            malId = id,
            title = AnimeTitle(
                romaji = a.optString("title").takeIf { it.isNotBlank() && it != "null" },
                english = a.optString("title_english").takeIf { it.isNotBlank() && it != "null" },
                native = a.optString("title_japanese").takeIf { it.isNotBlank() && it != "null" }
            ),
            poster = AnimePoster(small = small, medium = med, large = large),
            synopsis = a.optString("synopsis").takeIf { it.isNotBlank() && it != "null" },
            score = if (a.isNull("score")) null else a.optDouble("score"),
            scoreCount = if (a.isNull("scored_by")) null else a.optInt("scored_by"),
            rank = if (a.isNull("rank")) null else a.optInt("rank"),
            popularity = if (a.isNull("popularity")) null else a.optInt("popularity"),
            favorites = if (a.isNull("favorites")) null else a.optInt("favorites"),
            format = a.optString("type").takeIf { it.isNotBlank() && it != "null" },
            status = statusNormalized,
            episodes = if (a.isNull("episodes")) null else a.optInt("episodes"),
            durationMin = durationMin,
            season = a.optString("season").uppercase().takeIf { it.isNotBlank() && it != "NULL" },
            year = if (a.isNull("year")) null else a.optInt("year"),
            startDate = startDate,
            endDate = endDate,
            ageRating = a.optString("rating").takeIf { it.isNotBlank() && it != "null" },
            genres = genres,
            studios = studios,
            trailerUrl = trailerUrl,
            externalLinks = links,
            relations = relations
        )
    }
}
