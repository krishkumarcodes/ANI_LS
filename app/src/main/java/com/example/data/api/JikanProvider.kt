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
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.random.Random

object JikanProvider {
    private const val BASE = "https://api.jikan.moe/v4"
    private val queueMutex = Mutex()
    private var lastCallMs = 0L

    private var genreIdMap: Map<String, Int> = emptyMap()

    private suspend fun throttledGet(pathAndQuery: String): JSONObject {
        val raw = queueMutex.withLock {
            val now = System.currentTimeMillis()
            val waitMs = 390L - (now - lastCallMs)
            if (waitMs > 0) delay(waitMs)
            val res = NetworkClient.getString("$BASE$pathAndQuery")
            lastCallMs = System.currentTimeMillis()
            res
        }
        return JSONObject(raw)
    }

    suspend fun ping(): Boolean {
        return try {
            throttledGet("/anime?limit=1")
            true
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
        if (filter.query.isBlank() && filter.format == null && filter.status == null &&
            filter.genres.isEmpty() && filter.minScore == 0
        ) {
            if (filter.season != null && filter.year != null) {
                return getSeason(filter.year, filter.season.lowercase(), page)
            }
            when (filter.sort) {
                SortOption.TRENDING -> return getTop("airing", page, limit)
                SortOption.POPULARITY -> return getTop("bypopularity", page, limit)
                SortOption.SCORE -> return getTop(null, page, limit)
                else -> {}
            }
        }

        val params = mutableListOf<String>()
        params.add("page=$page")
        params.add("limit=${limit.coerceIn(1, 25)}")
        if (!showAdult) params.add("sfw=true")
        if (filter.query.isNotBlank()) {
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
            if (genreIdMap.isEmpty()) runCatching { fetchGenreMap() }
            val ids = filter.genres.mapNotNull { genreIdMap[it.lowercase()] }
            if (ids.isNotEmpty()) params.add("genres=${ids.joinToString(",")}")
        }
        when (filter.sort) {
            SortOption.TRENDING -> {
                params.add("order_by=members")
                params.add("sort=desc")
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
        return parseAnimePage(json)
    }

    suspend fun getTop(filter: String?, page: Int = 1, limit: Int = 20): PageResult<Anime> {
        val f = if (filter != null) "&filter=$filter" else ""
        val json = throttledGet("/top/anime?page=$page&limit=${limit.coerceIn(1, 25)}$f")
        return parseAnimePage(json)
    }

    suspend fun getSeasonNow(page: Int = 1): PageResult<Anime> {
        val json = throttledGet("/seasons/now?page=$page&limit=20&sfw=true")
        return parseAnimePage(json)
    }

    suspend fun getSeason(year: Int, season: String, page: Int = 1): PageResult<Anime> {
        val json = throttledGet("/seasons/$year/${season.lowercase()}?page=$page&limit=20&sfw=true")
        return parseAnimePage(json)
    }

    suspend fun getScheduleForWeekday(weekday: String): List<AiringScheduleItem> {
        val json = throttledGet("/schedules?filter=${weekday.lowercase()}&sfw=true&limit=25")
        val arr = json.optJSONArray("data") ?: JSONArray()
        val nowSec = System.currentTimeMillis() / 1000L
        return buildList {
            for (i in 0 until arr.length()) {
                val anime = parseAnime(arr.getJSONObject(i))
                add(AiringScheduleItem(anime = anime, episode = 1, airingAtSeconds = nowSec))
            }
        }
    }

    suspend fun getDetail(malId: Int): Anime {
        val fullJson = throttledGet("/anime/$malId/full")
        val base = parseAnime(fullJson.getJSONObject("data"))

        val characters = runCatching {
            val cJson = throttledGet("/anime/$malId/characters")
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
            }
        }.getOrDefault(emptyList())

        val episodes = runCatching {
            val eJson = throttledGet("/anime/$malId/episodes")
            val arr = eJson.optJSONArray("data") ?: JSONArray()
            List(arr.length()) { i ->
                val ep = arr.getJSONObject(i)
                AnimeEpisode(
                    number = ep.optInt("mal_id", i + 1),
                    title = ep.optString("title").takeIf { it.isNotBlank() && it != "null" },
                    airDate = ep.optString("aired").take(10).takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }.getOrDefault(emptyList())

        val recs = runCatching {
            val rJson = throttledGet("/anime/$malId/recommendations")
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
        }.getOrDefault(emptyList())

        val pics = runCatching {
            val pJson = throttledGet("/anime/$malId/pictures")
            val arr = pJson.optJSONArray("data") ?: JSONArray()
            List(minOf(arr.length(), 8)) { i ->
                arr.getJSONObject(i).optJSONObject("jpg")?.optString("large_image_url").orEmpty()
            }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

        return base.copy(
            characters = characters,
            episodeList = episodes,
            recommendations = recs,
            pictures = pics
        )
    }

    suspend fun getScoreQuick(malId: Int): Double? {
        return runCatching {
            val json = throttledGet("/anime/$malId")
            val d = json.getJSONObject("data")
            if (d.isNull("score")) null else d.optDouble("score")
        }.getOrNull()
    }

    suspend fun getGenres(): List<String> {
        if (genreIdMap.isEmpty()) fetchGenreMap()
        return genreIdMap.keys.map { key ->
            key.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        }
    }

    private suspend fun fetchGenreMap() {
        val json = throttledGet("/genres/anime")
        val arr = json.optJSONArray("data") ?: JSONArray()
        val map = mutableMapOf<String, Int>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.optString("name")
            val id = obj.optInt("mal_id")
            if (name.isNotBlank() && !name.equals("Hentai", true)) {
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
            trailerUrl = a.optJSONObject("trailer")?.optString("url")?.takeIf { it.isNotBlank() && it != "null" },
            externalLinks = links,
            relations = relations
        )
    }
}
