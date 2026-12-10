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
import com.example.data.model.AnimeTag
import com.example.data.model.AnimeThemes
import com.example.data.model.AnimeTitle
import com.example.data.model.ExternalLinkItem
import com.example.data.model.FilterCatalogItem
import com.example.data.model.PageResult
import com.example.data.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import kotlin.random.Random

object JikanProvider {
    private const val BASE = "https://api.jikan.moe/v4"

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
        "reincarnation" to 72,
        "time travel" to 78,
        "idol" to 60,
        "gore" to 58
    )

    @Volatile
    private var genreIdMap: Map<String, Int> = defaultGenreIdMap

    private suspend fun getJson(
        pathAndQuery: String,
        endpointLabel: String,
        maxRetries: Int = 2,
        priority: RequestPriority = RequestPriority.USER
    ): JSONObject {
        val raw = NetworkClient.getString(
            url = "$BASE$pathAndQuery",
            maxRetries = maxRetries,
            source = AnimeSource.JIKAN,
            endpointLabel = endpointLabel,
            priority = priority
        )
        return withContext(Dispatchers.Default) {
            runCatching { JSONObject(raw) }.getOrElse {
                throw TerminalApiException(500, "ERR MAL // MALFORMED JSON RESPONSE")
            }
        }
    }

    suspend fun ping(): Boolean {
        return try {
            val raw = NetworkClient.getString(
                url = "$BASE/genres/anime?filter=genres",
                maxRetries = 0,
                fastPing = true,
                source = AnimeSource.JIKAN,
                endpointLabel = "ping:genres"
            )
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
        showAdult: Boolean = false,
        priority: RequestPriority = RequestPriority.USER
    ): PageResult<Anime> {
        val effectiveQuery = filter.query.ifBlank { filter.studio.orEmpty() }.trim()
        val hasQuery = effectiveQuery.isNotBlank()
        val hasAnyFilter = hasQuery || filter.format != null || filter.status != null ||
            filter.genres.isNotEmpty() || filter.excludedGenres.isNotEmpty() ||
            filter.tags.isNotEmpty() || filter.excludedTags.isNotEmpty() ||
            filter.resolvedMinScoreTenths > 0 || filter.yearFrom != null || filter.yearTo != null

        if (!hasAnyFilter) {
            if (filter.season != null && filter.year != null) {
                return getSeason(filter.year, filter.season.lowercase(), page)
            }
            if (filter.year == null && filter.season == null) {
                when (filter.sort) {
                    SortOption.TRENDING -> return getTop("airing", page, limit, priority)
                    SortOption.POPULARITY -> return getTop("bypopularity", page, limit, priority)
                    SortOption.SCORE -> return getTop(null, page, limit, priority)
                    else -> {}
                }
            }
        }

        val params = mutableListOf<String>()
        params.add("page=$page")
        params.add("limit=${limit.coerceIn(1, 25)}")
        if (!showAdult) params.add("sfw=true")
        if (hasQuery) {
            params.add("q=${URLEncoder.encode(effectiveQuery, "UTF-8")}")
        }
        filter.format?.let { params.add("type=${it.lowercase()}") }
        filter.status?.let {
            val st = when (it.uppercase()) {
                "AIRING", "RELEASING" -> "airing"
                "FINISHED" -> "complete"
                "UPCOMING", "NOT_YET_RELEASED" -> "upcoming"
                else -> it.lowercase()
            }
            params.add("status=$st")
        }
        val tenths = filter.resolvedMinScoreTenths
        if (tenths > 0) {
            params.add("min_score=${String.format(Locale.US, "%.1f", tenths / 10.0)}")
        }

        val includeNames = (filter.genres + filter.tags).distinct()
        if (includeNames.isNotEmpty()) {
            val ids = resolveGenreIds(includeNames)
            if (ids.isNotEmpty()) params.add("genres=${ids.distinct().joinToString(",")}")
        }
        val excludeNames = (filter.excludedGenres + filter.excludedTags).distinct()
        if (excludeNames.isNotEmpty()) {
            val exIds = resolveGenreIds(excludeNames)
            if (exIds.isNotEmpty()) params.add("genres_exclude=${exIds.distinct().joinToString(",")}")
        }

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
        } else {
            filter.yearFrom?.let { params.add("start_date=$it-01-01") }
            filter.yearTo?.let { params.add("end_date=$it-12-31") }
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

        val label = if (hasQuery) "anime:search:p$page" else "anime:${filter.sort.name.lowercase()}:p$page"
        val json = getJson("/anime?${params.joinToString("&")}", label, priority = priority)
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    suspend fun previewCount(filter: AnimeFilter, showAdult: Boolean): Int? {
        return runCatching {
            browse(filter, page = 1, limit = 1, showAdult = showAdult, priority = RequestPriority.BACKGROUND).totalCount
        }.getOrNull()
    }

    private suspend fun resolveGenreIds(genres: List<String>): List<Int> {
        val currentMap = genreIdMap
        val mapped = genres.mapNotNull { g ->
            val key = g.trim().lowercase()
            currentMap[key] ?: when (key) {
                "thriller" -> currentMap["suspense"]
                "science fiction" -> currentMap["sci-fi"]
                else -> null
            }
        }
        if (mapped.size == genres.size) return mapped
        return try {
            getFilterCatalog(showAdult = true)
            genres.mapNotNull { genreIdMap[it.trim().lowercase()] }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mapped
        }
    }

    suspend fun getTop(
        filter: String?,
        page: Int = 1,
        limit: Int = 20,
        priority: RequestPriority = RequestPriority.USER
    ): PageResult<Anime> {
        val f = if (filter != null) "&filter=$filter" else ""
        val json = getJson(
            "/top/anime?page=$page&limit=${limit.coerceIn(1, 25)}&sfw=true$f",
            "top:${filter ?: "score"}:p$page",
            priority = priority
        )
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    suspend fun getSeasonNow(page: Int = 1): PageResult<Anime> {
        val json = getJson("/seasons/now?page=$page&limit=20&sfw=true", "seasons:now:p$page")
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    suspend fun getSeason(year: Int, season: String, page: Int = 1): PageResult<Anime> {
        val json = getJson("/seasons/$year/${season.lowercase()}?page=$page&limit=20&sfw=true", "seasons:$year:$season:p$page")
        return withContext(Dispatchers.Default) { parseAnimePage(json) }
    }

    suspend fun getScheduleForWeekday(weekday: String): List<AiringScheduleItem> {
        val json = getJson("/schedules?filter=${weekday.lowercase()}&sfw=true&limit=25", "schedules:${weekday.lowercase()}")
        return withContext(Dispatchers.Default) {
            val arr = json.optJSONArray("data") ?: JSONArray()
            val nowSec = System.currentTimeMillis() / 1000L
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    runCatching {
                        val obj = arr.optJSONObject(i) ?: return@runCatching
                        add(AiringScheduleItem(anime = parseAnime(obj), episode = 1, airingAtSeconds = nowSec))
                    }.onFailure {
                        HttpDebugLog.recordError("MAL SKIP BAD SCHED ITEM: ${it.message}")
                    }
                }
            }
        }
    }

    suspend fun getDetailCore(malId: Int): Anime {
        val fullJson = getJson("/anime/$malId/full", "detail:$malId:full")
        val dataObj = fullJson.optJSONObject("data")
            ?: throw TerminalApiException(404, "ERR 404 // ANIME NOT FOUND ON MAL")
        return withContext(Dispatchers.Default) { parseAnime(dataObj) }
    }

    suspend fun getThemes(malId: Int): AnimeThemes {
        val tJson = getJson("/anime/$malId/themes", "detail:$malId:themes", maxRetries = 1)
        return withContext(Dispatchers.Default) {
            val data = tJson.optJSONObject("data") ?: return@withContext AnimeThemes()
            val opArr = data.optJSONArray("openings") ?: JSONArray()
            val edArr = data.optJSONArray("endings") ?: JSONArray()
            AnimeThemes(
                openings = List(opArr.length()) { opArr.optString(it) }.filter { it.isNotBlank() },
                endings = List(edArr.length()) { edArr.optString(it) }.filter { it.isNotBlank() }
            )
        }
    }

    suspend fun getCharacters(malId: Int): List<AnimeCharacter> {
        val cJson = getJson("/anime/$malId/characters", "detail:$malId:chars", maxRetries = 1)
        return withContext(Dispatchers.Default) {
            val arr = cJson.optJSONArray("data") ?: JSONArray()
            buildList {
                for (i in 0 until minOf(arr.length(), 16)) {
                    runCatching {
                        val obj = arr.optJSONObject(i) ?: return@runCatching
                        val charObj = obj.optJSONObject("character")
                        val vas = obj.optJSONArray("voice_actors")
                        var jpVa: JSONObject? = null
                        if (vas != null) {
                            for (v in 0 until vas.length()) {
                                val candidate = vas.optJSONObject(v) ?: continue
                                if (candidate.optString("language").equals("Japanese", true)) {
                                    jpVa = candidate.optJSONObject("person")
                                    break
                                }
                            }
                        }
                        val name = charObj?.optString("name")?.cleanText() ?: return@runCatching
                        add(
                            AnimeCharacter(
                                name = name,
                                role = obj.optString("role", "Supporting").uppercase(),
                                imageUrl = charObj.optJSONObject("images")?.optJSONObject("jpg")?.optString("image_url")?.cleanText(),
                                voiceActorName = jpVa?.optString("name")?.cleanText(),
                                voiceActorImageUrl = jpVa?.optJSONObject("images")?.optJSONObject("jpg")?.optString("image_url")?.cleanText()
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun getEpisodes(malId: Int): List<AnimeEpisode> {
        val eJson = getJson("/anime/$malId/episodes", "detail:$malId:episodes", maxRetries = 1)
        return withContext(Dispatchers.Default) {
            val arr = eJson.optJSONArray("data") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    runCatching {
                        val ep = arr.optJSONObject(i) ?: return@runCatching
                        add(
                            AnimeEpisode(
                                number = ep.optInt("mal_id", i + 1),
                                title = ep.optString("title").cleanText(),
                                airDate = ep.optString("aired").take(10).cleanText()
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun getRecommendations(malId: Int): List<AnimeRecommendation> {
        val rJson = getJson("/anime/$malId/recommendations", "detail:$malId:recs", maxRetries = 1)
        return withContext(Dispatchers.Default) {
            val arr = rJson.optJSONArray("data") ?: JSONArray()
            buildList {
                for (i in 0 until minOf(arr.length(), 10)) {
                    runCatching {
                        val entry = arr.optJSONObject(i)?.optJSONObject("entry") ?: return@runCatching
                        val rid = entry.optInt("mal_id", -1).takeIf { it > 0 } ?: return@runCatching
                        val jpg = entry.optJSONObject("images")?.optJSONObject("jpg")
                        add(
                            AnimeRecommendation(
                                id = rid.toString(),
                                source = AnimeSource.JIKAN,
                                title = entry.optString("title").cleanText() ?: "Untitled",
                                coverUrl = jpg?.optString("image_url")?.cleanText()
                                    ?: jpg?.optString("large_image_url")?.cleanText(),
                                score = null
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun getPictures(malId: Int): List<String> {
        val pJson = getJson("/anime/$malId/pictures", "detail:$malId:pictures", maxRetries = 1)
        return withContext(Dispatchers.Default) {
            val arr = pJson.optJSONArray("data") ?: JSONArray()
            buildList {
                for (i in 0 until minOf(arr.length(), 8)) {
                    val jpg = arr.optJSONObject(i)?.optJSONObject("jpg")
                    val url = jpg?.optString("image_url")?.cleanText()
                        ?: jpg?.optString("large_image_url")?.cleanText()
                    if (!url.isNullOrBlank()) add(url)
                }
            }
        }
    }

    suspend fun getScoreQuick(malId: Int, priority: RequestPriority = RequestPriority.BACKGROUND): Double? {
        return try {
            val json = getJson("/anime/$malId", "score:$malId", maxRetries = 0, priority = priority)
            val d = json.optJSONObject("data") ?: return null
            if (d.isNull("score")) null else d.optDouble("score", Double.NaN).takeIf { !it.isNaN() && it > 0 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getFilterCatalog(showAdult: Boolean = false): List<FilterCatalogItem> {
        val map = defaultGenreIdMap.toMutableMap()
        val out = mutableListOf<FilterCatalogItem>()
        val filters = if (showAdult) {
            listOf("genres" to "Genre", "themes" to "Theme", "demographics" to "Demographic", "explicit_genres" to "Explicit")
        } else {
            listOf("genres" to "Genre", "themes" to "Theme", "demographics" to "Demographic")
        }
        for ((apiFilter, catLabel) in filters) {
            runCatching {
                val json = getJson("/genres/anime?filter=$apiFilter", "catalog:$apiFilter")
                val arr = json.optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").cleanText() ?: continue
                    val id = obj.optInt("mal_id")
                    val isAdult = name.equals("Hentai", true) || apiFilter == "explicit_genres"
                    if (!showAdult && isAdult) continue
                    if (id > 0) map[name.lowercase()] = id
                    out.add(FilterCatalogItem(name = name, category = catLabel, isAdult = isAdult))
                }
            }
        }
        genreIdMap = map
        return out.distinctBy { it.name.lowercase() }
    }

    suspend fun getGenres(): List<String> =
        getFilterCatalog(showAdult = false).filter { it.category == "Genre" }.map { it.name }
            .ifEmpty { defaultGenreIdMap.keys.sorted().map { it.replaceFirstChar { c -> c.uppercase() } } }

    suspend fun getRandomPopular(): Anime? {
        val page = Random.nextInt(1, 6)
        return getTop("bypopularity", page, 20).items.randomOrNull()
    }

    private fun parseAnimePage(json: JSONObject): PageResult<Anime> {
        val pag = json.optJSONObject("pagination")
        val hasNext = pag?.optBoolean("has_next_page", false) == true
        val total = pag?.optJSONObject("items")?.let { itemsObj ->
            if (!itemsObj.isNull("total")) itemsObj.optInt("total") else null
        }
        val arr = json.optJSONArray("data") ?: JSONArray()
        val list = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                runCatching {
                    val obj = arr.optJSONObject(i) ?: return@runCatching
                    add(parseAnime(obj))
                }.onFailure {
                    HttpDebugLog.recordError("MAL SKIP BAD ITEM #$i: ${it.message}")
                }
            }
        }
        return PageResult(list, hasNext, AnimeSource.JIKAN, totalCount = total)
    }

    private fun parseAnime(a: JSONObject): Anime {
        val id = a.optInt("mal_id", -1)
        require(id > 0) { "Missing mal_id" }
        val jpg = a.optJSONObject("images")?.optJSONObject("jpg")
        val small = jpg?.optString("small_image_url")?.cleanText().orEmpty()
        val med = jpg?.optString("image_url")?.cleanText().orEmpty()
        val large = jpg?.optString("large_image_url")?.cleanText().orEmpty().ifBlank { med }

        val genresArr = a.optJSONArray("genres") ?: JSONArray()
        val genres = buildList {
            for (i in 0 until genresArr.length()) {
                val n = genresArr.optJSONObject(i)?.optString("name")?.cleanText()
                if (!n.isNullOrBlank()) add(n)
            }
        }

        val themesArr = a.optJSONArray("themes") ?: JSONArray()
        val demoArr = a.optJSONArray("demographics") ?: JSONArray()
        val tags = buildList {
            for (i in 0 until themesArr.length()) {
                val n = themesArr.optJSONObject(i)?.optString("name")?.cleanText() ?: continue
                add(AnimeTag(name = n, category = "Theme", rank = 80))
            }
            for (i in 0 until demoArr.length()) {
                val n = demoArr.optJSONObject(i)?.optString("name")?.cleanText() ?: continue
                add(AnimeTag(name = n, category = "Demographic", rank = 80))
            }
        }

        val studiosArr = a.optJSONArray("studios") ?: JSONArray()
        val studios = buildList {
            for (i in 0 until studiosArr.length()) {
                val n = studiosArr.optJSONObject(i)?.optString("name")?.cleanText()
                if (!n.isNullOrBlank()) add(n)
            }
        }

        val producersArr = a.optJSONArray("producers") ?: JSONArray()
        val producers = buildList {
            for (i in 0 until producersArr.length()) {
                val n = producersArr.optJSONObject(i)?.optString("name")?.cleanText()
                if (!n.isNullOrBlank()) add(n)
            }
        }

        val licensorsArr = a.optJSONArray("licensors") ?: JSONArray()
        val licensors = buildList {
            for (i in 0 until licensorsArr.length()) {
                val n = licensorsArr.optJSONObject(i)?.optString("name")?.cleanText()
                if (!n.isNullOrBlank()) add(n)
            }
        }

        val synArr = a.optJSONArray("title_synonyms") ?: JSONArray()
        val synonyms = List(synArr.length()) { synArr.optString(it) }.filter { it.isNotBlank() && !it.equals("null", true) }.take(4)

        val extArr = a.optJSONArray("external") ?: JSONArray()
        val streamArr = a.optJSONArray("streaming") ?: JSONArray()
        val links = buildList {
            for (i in 0 until streamArr.length()) {
                val e = streamArr.optJSONObject(i) ?: continue
                val url = e.optString("url").cleanText() ?: continue
                add(ExternalLinkItem(e.optString("name").cleanText() ?: "STREAM", url))
            }
            for (i in 0 until extArr.length()) {
                val e = extArr.optJSONObject(i) ?: continue
                val url = e.optString("url").cleanText() ?: continue
                add(ExternalLinkItem(e.optString("name").cleanText() ?: "LINK", url))
            }
        }

        val relArr = a.optJSONArray("relations") ?: JSONArray()
        val relations = buildList {
            for (i in 0 until relArr.length()) {
                val r = relArr.optJSONObject(i) ?: continue
                val relType = r.optString("relation")
                val entries = r.optJSONArray("entry") ?: continue
                for (j in 0 until entries.length()) {
                    val e = entries.optJSONObject(j) ?: continue
                    if (!e.optString("type").equals("anime", true)) continue
                    val rid = e.optInt("mal_id", -1).takeIf { it > 0 } ?: continue
                    add(
                        AnimeRelation(
                            relationType = relType,
                            id = rid.toString(),
                            source = AnimeSource.JIKAN,
                            title = e.optString("name").cleanText() ?: "Untitled",
                            coverUrl = null,
                            format = null
                        )
                    )
                }
            }
        }

        val aired = a.optJSONObject("aired")
        val startDate = aired?.optString("from")?.take(10)?.cleanText()
        val endDate = aired?.optString("to")?.take(10)?.cleanText()
        val durationStr = a.optString("duration")
        val durationMin = Regex("(\\d+)\\s*min").find(durationStr)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val statusNormalized = when (a.optString("status")) {
            "Currently Airing" -> "AIRING"
            "Finished Airing" -> "FINISHED"
            "Not yet aired" -> "UPCOMING"
            else -> a.optString("status").cleanText()
        }

        val trailerObj = a.optJSONObject("trailer")
        val trailerUrl = trailerObj?.optString("url")?.cleanText()
            ?: trailerObj?.optString("youtube_id")?.cleanText()?.let { "https://www.youtube.com/watch?v=$it" }

        val parsedScore = if (a.isNull("score")) null else a.optDouble("score", Double.NaN).takeIf { !it.isNaN() && it > 0 }

        return Anime(
            uid = "jikan:$id",
            source = AnimeSource.JIKAN,
            id = id.toString(),
            malId = id,
            title = AnimeTitle(
                romaji = a.optString("title").cleanText(),
                english = a.optString("title_english").cleanText(),
                native = a.optString("title_japanese").cleanText()
            ),
            poster = AnimePoster(
                small = small.ifBlank { med },
                medium = med.ifBlank { large },
                large = large.ifBlank { med }
            ),
            synopsis = a.optString("synopsis").cleanText(),
            score = parsedScore,
            scoreCount = if (a.isNull("scored_by")) null else a.optInt("scored_by").takeIf { it > 0 },
            rank = if (a.isNull("rank")) null else a.optInt("rank").takeIf { it > 0 },
            popularity = if (a.isNull("popularity")) null else a.optInt("popularity").takeIf { it > 0 },
            popularityRank = if (a.isNull("popularity")) null else a.optInt("popularity").takeIf { it > 0 },
            membersCount = if (a.isNull("members")) null else a.optInt("members").takeIf { it > 0 },
            favorites = if (a.isNull("favorites")) null else a.optInt("favorites"),
            format = a.optString("type").cleanText(),
            status = statusNormalized,
            episodes = if (a.isNull("episodes")) null else a.optInt("episodes").takeIf { it > 0 },
            durationMin = durationMin,
            season = a.optString("season").uppercase().takeIf { it.isNotBlank() && it != "NULL" },
            year = if (a.isNull("year")) null else a.optInt("year").takeIf { it > 0 },
            startDate = startDate,
            endDate = endDate,
            ageRating = a.optString("rating").cleanText(),
            sourceMaterial = a.optString("source").cleanText(),
            synonyms = synonyms,
            licensedBy = licensors,
            genres = genres,
            tags = tags,
            studios = studios,
            producers = producers,
            trailerUrl = trailerUrl,
            externalLinks = links,
            relations = relations
        )
    }

    private fun String?.cleanText(): String? =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
}
