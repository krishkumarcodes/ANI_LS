package com.example.data.api

import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeRankingItem
import com.example.data.model.AnimeRecommendation
import com.example.data.model.AnimeRelation
import com.example.data.model.AnimeScoreBin
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeStaffMember
import com.example.data.model.AnimeStatusDist
import com.example.data.model.AnimeTag
import com.example.data.model.AnimeTitle
import com.example.data.model.ExternalLinkItem
import com.example.data.model.FilterCatalogItem
import com.example.data.model.NextEpisodeInfo
import com.example.data.model.PageResult
import com.example.data.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

object AniListProvider {
    private fun endpoint(): String = ProviderRegistry.baseUrl(AnimeSource.ANILIST)

    private const val LIST_CARD_FIELDS = """
        id
        idMal
        isAdult
        title { romaji english native }
        coverImage { medium large color }
        format
        status
        episodes
        duration
        season
        seasonYear
        averageScore
        genres
        nextAiringEpisode { episode airingAt }
    """

    private const val DETAIL_CORE_FIELDS = """
        id
        idMal
        isAdult
        title { romaji english native }
        coverImage { medium large extraLarge color }
        bannerImage
        description(asHtml: false)
        format
        status
        episodes
        duration
        season
        seasonYear
        startDate { year month day }
        endDate { year month day }
        source
        countryOfOrigin
        synonyms
        averageScore
        meanScore
        popularity
        favourites
        rankings { rank type context allTime }
        genres
        tags { name category rank isMediaSpoiler isAdult }
        studios { edges { isMain node { name } } }
        nextAiringEpisode { episode airingAt }
        trailer { id site }
        externalLinks { site url }
    """

    suspend fun ping(): Boolean {
        return try {
            val q = """query { SiteStatistics { anime(perPage: 1) { nodes { count } } } }"""
            val payload = JSONObject().put("query", q).toString()
            val raw = NetworkClient.postJson(
                url = endpoint(),
                bodyJson = payload,
                maxRetries = 0,
                fastPing = true,
                source = AnimeSource.ANILIST,
                endpointLabel = "ping:SiteStatistics"
            )
            JSONObject(raw).optJSONObject("data") != null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun browse(
        filter: AnimeFilter,
        page: Int = 1,
        perPage: Int = 20,
        showAdult: Boolean = false,
        priority: RequestPriority = RequestPriority.USER,
        bypassDedupe: Boolean = false,
        maxRetries: Int = 1,
        failFastOn429: Boolean = false
    ): PageResult<Anime> {
        // Studio search redirects through studio lookup so tapping any studio on Detail finds its catalog
        val studioQuery = filter.studio?.trim()
        if (!studioQuery.isNullOrBlank()) {
            return browseByStudio(studioQuery, page, perPage, showAdult, priority, maxRetries, failFastOn429)
        }

        val vars = JSONObject()
            .put("page", page)
            .put("perPage", perPage.coerceIn(1, 25))
        if (!showAdult) vars.put("isAdult", false)

        val trimmedQuery = filter.query.trim()
        if (trimmedQuery.isNotBlank()) vars.put("search", trimmedQuery)
        filter.format?.let { vars.put("formatIn", JSONArray().put(mapFormat(it))) }
        filter.status?.let { vars.put("status", mapStatus(it)) }
        filter.season?.let { vars.put("season", it.uppercase()) }
        filter.year?.let { vars.put("seasonYear", it) }

        if (filter.year == null) {
            filter.yearFrom?.let { y -> vars.put("startDateGreater", y * 10000 + 101) }
            filter.yearTo?.let { y -> vars.put("startDateLesser", y * 10000 + 1231) }
        }

        if (filter.genres.isNotEmpty()) vars.put("genreIn", JSONArray(filter.genres))
        if (filter.excludedGenres.isNotEmpty()) vars.put("genreNotIn", JSONArray(filter.excludedGenres))
        if (filter.tags.isNotEmpty()) vars.put("tagIn", JSONArray(filter.tags))
        if (filter.excludedTags.isNotEmpty()) vars.put("tagNotIn", JSONArray(filter.excludedTags))

        val tenths = filter.resolvedMinScoreTenths
        if (tenths > 0) {
            vars.put("minScore", (tenths - 1).coerceIn(0, 99))
        }

        val sortValue = when (filter.sort) {
            SortOption.TRENDING -> if (trimmedQuery.isNotBlank()) "SEARCH_MATCH" else "TRENDING_DESC"
            SortOption.POPULARITY -> "POPULARITY_DESC"
            SortOption.SCORE -> "SCORE_DESC"
            SortOption.NEWEST -> "START_DATE_DESC"
            SortOption.TITLE_AZ -> "TITLE_ROMAJI"
        }
        vars.put("sort", JSONArray().put(sortValue))

        val query = """
            query (
              ${'$'}page: Int,
              ${'$'}perPage: Int,
              ${'$'}search: String,
              ${'$'}sort: [MediaSort],
              ${'$'}season: MediaSeason,
              ${'$'}seasonYear: Int,
              ${'$'}startDateGreater: FuzzyDateInt,
              ${'$'}startDateLesser: FuzzyDateInt,
              ${'$'}genreIn: [String],
              ${'$'}genreNotIn: [String],
              ${'$'}tagIn: [String],
              ${'$'}tagNotIn: [String],
              ${'$'}formatIn: [MediaFormat],
              ${'$'}status: MediaStatus,
              ${'$'}minScore: Int,
              ${'$'}isAdult: Boolean
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { hasNextPage total }
                media(
                  type: ANIME,
                  search: ${'$'}search,
                  sort: ${'$'}sort,
                  season: ${'$'}season,
                  seasonYear: ${'$'}seasonYear,
                  startDate_greater: ${'$'}startDateGreater,
                  startDate_lesser: ${'$'}startDateLesser,
                  genre_in: ${'$'}genreIn,
                  genre_not_in: ${'$'}genreNotIn,
                  tag_in: ${'$'}tagIn,
                  tag_not_in: ${'$'}tagNotIn,
                  format_in: ${'$'}formatIn,
                  status: ${'$'}status,
                  averageScore_greater: ${'$'}minScore,
                  isAdult: ${'$'}isAdult
                ) {
                  $LIST_CARD_FIELDS
                }
              }
            }
        """.trimIndent()

        val label = if (trimmedQuery.isNotBlank()) "browse:search" else "browse:${sortValue.lowercase()}:p$page"
        val payload = JSONObject().put("query", query).put("variables", vars).toString()
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = payload,
            maxRetries = maxRetries,
            bypassDedupe = bypassDedupe,
            source = AnimeSource.ANILIST,
            endpointLabel = label,
            priority = priority,
            failFastOn429 = failFastOn429
        )
        return withContext(Dispatchers.Default) { parsePageMedia(raw, showAdult) }
    }

    suspend fun previewCount(filter: AnimeFilter, showAdult: Boolean): Int? {
        return runCatching {
            browse(filter, page = 1, perPage = 1, showAdult = showAdult, priority = RequestPriority.BACKGROUND).totalCount
        }.getOrNull()
    }

    private suspend fun browseByStudio(
        studioName: String,
        page: Int,
        perPage: Int,
        showAdult: Boolean,
        priority: RequestPriority,
        maxRetries: Int = 1,
        failFastOn429: Boolean = false
    ): PageResult<Anime> {
        val query = """
            query (${'$'}search: String, ${'$'}page: Int, ${'$'}perPage: Int) {
              Studio(search: ${'$'}search) {
                name
                media(page: ${'$'}page, perPage: ${'$'}perPage, sort: POPULARITY_DESC, isMain: true) {
                  pageInfo { hasNextPage total }
                  nodes {
                    isAdult
                    $LIST_CARD_FIELDS
                  }
                }
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("search", studioName).put("page", page).put("perPage", perPage.coerceIn(1, 25))
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = JSONObject().put("query", query).put("variables", vars).toString(),
            maxRetries = maxRetries,
            source = AnimeSource.ANILIST,
            endpointLabel = "studio:$studioName",
            priority = priority,
            failFastOn429 = failFastOn429
        )
        return withContext(Dispatchers.Default) {
            val data = extractDataObject(raw)
            val mediaObj = data.optJSONObject("Studio")?.optJSONObject("media")
                ?: return@withContext PageResult(emptyList(), false, AnimeSource.ANILIST, totalCount = 0)
            val pageInfo = mediaObj.optJSONObject("pageInfo")
            val hasNext = pageInfo?.optBoolean("hasNextPage", false) == true
            val total = if (pageInfo != null && !pageInfo.isNull("total")) pageInfo.optInt("total") else null
            val nodes = mediaObj.optJSONArray("nodes") ?: JSONArray()
            val list = buildList {
                for (i in 0 until nodes.length()) {
                    val obj = nodes.optJSONObject(i) ?: continue
                    if (!showAdult && obj.optBoolean("isAdult", false)) continue
                    runCatching { add(parseMedia(obj)) }
                }
            }
            PageResult(list, hasNext, AnimeSource.ANILIST, totalCount = total)
        }
    }

    suspend fun findByMalId(malId: Int, priority: RequestPriority = RequestPriority.USER): Anime? {
        return runCatching {
            val query = """
                query (${'$'}idMal: Int) {
                  Media(idMal: ${'$'}idMal, type: ANIME) {
                    $DETAIL_CORE_FIELDS
                  }
                }
            """.trimIndent()
            val raw = NetworkClient.postJson(
                url = endpoint(),
                bodyJson = JSONObject().put("query", query).put("variables", JSONObject().put("idMal", malId)).toString(),
                source = AnimeSource.ANILIST,
                endpointLabel = "lookup:mal:$malId",
                priority = priority
            )
            withContext(Dispatchers.Default) {
                extractDataObject(raw).optJSONObject("Media")?.let { parseMedia(it) }
            }
        }.getOrNull()
    }

    suspend fun getDetailCore(id: Int, priority: RequestPriority = RequestPriority.USER): Anime {
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                $DETAIL_CORE_FIELDS
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("id", id)
        val payload = JSONObject().put("query", query).put("variables", vars).toString()
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = payload,
            source = AnimeSource.ANILIST,
            endpointLabel = "detail:$id:core",
            priority = priority
        )
        return withContext(Dispatchers.Default) {
            val data = extractDataObject(raw)
            val media = data.optJSONObject("Media")
                ?: throw TerminalApiException(404, "ERR 404 // ANIME NOT FOUND ON ANILIST")
            parseMedia(media)
        }
    }

    suspend fun getCharacters(id: Int): Pair<List<AnimeCharacter>, List<AnimeStaffMember>> {
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                characters(perPage: 16, sort: ROLE) {
                  edges {
                    role
                    node { name { full } image { medium } description(asHtml: false) }
                    voiceActors(language: JAPANESE) { name { full } image { medium } }
                  }
                }
                staff(perPage: 10, sort: RELEVANCE) {
                  edges { role node { name { full } } }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).put("variables", JSONObject().put("id", id)).toString()
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = payload,
            source = AnimeSource.ANILIST,
            endpointLabel = "detail:$id:characters",
            priority = RequestPriority.USER
        )
        return withContext(Dispatchers.Default) {
            val media = extractDataObject(raw).optJSONObject("Media") ?: return@withContext emptyList<AnimeCharacter>() to emptyList()
            val chars = parseCharacters(media)
            val staff = parseStaff(media)
            chars to staff
        }
    }

    suspend fun getStats(id: Int): Triple<List<AnimeScoreBin>, List<AnimeStatusDist>, List<AnimeRankingItem>> {
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                rankings { rank type context allTime }
                stats {
                  scoreDistribution { score amount }
                  statusDistribution { status amount }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).put("variables", JSONObject().put("id", id)).toString()
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = payload,
            source = AnimeSource.ANILIST,
            endpointLabel = "detail:$id:stats",
            priority = RequestPriority.USER
        )
        return withContext(Dispatchers.Default) {
            val media = extractDataObject(raw).optJSONObject("Media")
                ?: return@withContext Triple(emptyList(), emptyList(), emptyList())
            val stats = media.optJSONObject("stats")
            val scoreDistArr = stats?.optJSONArray("scoreDistribution") ?: JSONArray()
            val statusDistArr = stats?.optJSONArray("statusDistribution") ?: JSONArray()
            val scores = List(scoreDistArr.length()) {
                val o = scoreDistArr.optJSONObject(it)
                AnimeScoreBin(o?.optInt("score") ?: 0, o?.optInt("amount") ?: 0)
            }.filter { it.score > 0 }.sortedBy { it.score }
            val statuses = List(statusDistArr.length()) {
                val o = statusDistArr.optJSONObject(it)
                AnimeStatusDist(o?.optString("status").orEmpty(), o?.optInt("amount") ?: 0)
            }.filter { it.status.isNotBlank() }
            val rankings = parseRankings(media)
            Triple(scores, statuses, rankings)
        }
    }

    suspend fun getRelationsAndRecommendations(id: Int): Pair<List<AnimeRelation>, List<AnimeRecommendation>> {
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                relations {
                  edges {
                    relationType
                    node { id isAdult title { romaji english } coverImage { medium } format type }
                  }
                }
                recommendations(perPage: 10, sort: RATING_DESC) {
                  nodes {
                    mediaRecommendation { id isAdult type title { romaji english } coverImage { medium } averageScore }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).put("variables", JSONObject().put("id", id)).toString()
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = payload,
            source = AnimeSource.ANILIST,
            endpointLabel = "detail:$id:relations",
            priority = RequestPriority.USER
        )
        return withContext(Dispatchers.Default) {
            val media = extractDataObject(raw).optJSONObject("Media")
                ?: return@withContext emptyList<AnimeRelation>() to emptyList()
            parseRelations(media) to parseRecommendations(media)
        }
    }

    suspend fun getRecommendationsOnly(id: Int): List<Anime> {
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                recommendations(perPage: 10, sort: RATING_DESC) {
                  nodes {
                    mediaRecommendation {
                      type
                      $LIST_CARD_FIELDS
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).put("variables", JSONObject().put("id", id)).toString()
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = payload,
            source = AnimeSource.ANILIST,
            endpointLabel = "home:recs:$id",
            priority = RequestPriority.BACKGROUND
        )
        return withContext(Dispatchers.Default) {
            val nodes = extractDataObject(raw)
                .optJSONObject("Media")
                ?.optJSONObject("recommendations")
                ?.optJSONArray("nodes") ?: JSONArray()
            buildList {
                for (i in 0 until nodes.length()) {
                    val rec = nodes.optJSONObject(i)?.optJSONObject("mediaRecommendation") ?: continue
                    if (rec.optString("type", "ANIME") != "ANIME") continue
                    runCatching { add(parseMedia(rec)) }
                }
            }
        }
    }

    suspend fun getAiringSchedule(
        startEpochSec: Long,
        endEpochSec: Long,
        showAdult: Boolean = false,
        maxPages: Int = 2,
        maxRetries: Int = 1,
        failFastOn429: Boolean = false
    ): List<AiringScheduleItem> {
        val query = """
            query (${'$'}start: Int, ${'$'}end: Int, ${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 40) {
                pageInfo { hasNextPage }
                airingSchedules(airingAt_greater: ${'$'}start, airingAt_lesser: ${'$'}end, sort: TIME) {
                  airingAt
                  episode
                  media {
                    id
                    idMal
                    isAdult
                    title { romaji english native }
                    coverImage { medium large color }
                    format
                    status
                    episodes
                    duration
                    averageScore
                    genres
                  }
                }
              }
            }
        """.trimIndent()

        val results = mutableListOf<AiringScheduleItem>()
        for (page in 1..maxPages.coerceIn(1, 2)) {
            val vars = JSONObject()
                .put("start", startEpochSec.toInt())
                .put("end", endEpochSec.toInt())
                .put("page", page)
            val payload = JSONObject().put("query", query).put("variables", vars).toString()
            val raw = NetworkClient.postJson(
                url = endpoint(),
                bodyJson = payload,
                maxRetries = maxRetries,
                source = AnimeSource.ANILIST,
                endpointLabel = "schedule:p$page",
                priority = RequestPriority.USER,
                failFastOn429 = failFastOn429
            )
            val hasNext = withContext(Dispatchers.Default) {
                val data = extractDataObject(raw)
                val pageObj = data.optJSONObject("Page")
                    ?: throw TerminalApiException(500, "ERR AL // INVALID SCHEDULE PAYLOAD")
                val arr = pageObj.optJSONArray("airingSchedules") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    runCatching {
                        val item = arr.optJSONObject(i) ?: return@runCatching
                        val media = item.optJSONObject("media") ?: return@runCatching
                        if (!showAdult && media.optBoolean("isAdult", false)) return@runCatching
                        results.add(
                            AiringScheduleItem(
                                anime = parseMedia(media),
                                episode = item.optInt("episode", 1),
                                airingAtSeconds = item.optLong("airingAt", 0L)
                            )
                        )
                    }.onFailure {
                        HttpDebugLog.recordError("AL SKIP BAD SCHEDULE ITEM: ${it.message}")
                    }
                }
                pageObj.optJSONObject("pageInfo")?.optBoolean("hasNextPage", false) == true
            }
            if (!hasNext) break
        }
        return results
    }

    suspend fun getFilterCatalog(showAdult: Boolean = false): List<FilterCatalogItem> {
        val query = """
            query {
              GenreCollection
              MediaTagCollection { name category isAdult }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).toString()
        val raw = NetworkClient.postJson(
            url = endpoint(),
            bodyJson = payload,
            source = AnimeSource.ANILIST,
            endpointLabel = "catalog:genres_tags"
        )
        return withContext(Dispatchers.Default) {
            val data = extractDataObject(raw)
            val out = mutableListOf<FilterCatalogItem>()
            val gArr = data.optJSONArray("GenreCollection") ?: JSONArray()
            for (i in 0 until gArr.length()) {
                val g = gArr.optString(i)
                val adult = g.equals("Hentai", true) || g.equals("Erotica", true)
                if (g.isNotBlank() && !g.equals("null", true) && (showAdult || !adult)) {
                    out.add(FilterCatalogItem(name = g, category = if (adult) "MATURE (18+)" else "GENRES", isAdult = adult))
                }
            }
            val tArr = data.optJSONArray("MediaTagCollection") ?: JSONArray()
            for (i in 0 until tArr.length()) {
                val t = tArr.optJSONObject(i) ?: continue
                val name = t.optString("name").cleanText() ?: continue
                val rawCat = t.optString("category").cleanText() ?: "Theme"
                val adult = t.optBoolean("isAdult", false)
                if (!showAdult && adult) continue
                out.add(FilterCatalogItem(name = name, category = rawCat, isAdult = adult))
            }
            com.example.data.repository.StaticFilterCatalog.mergeWithStatic(out, showAdult)
        }
    }

    suspend fun getGenres(): List<String> =
        getFilterCatalog(showAdult = false).filter { it.category == "GENRES" }.map { it.name }

    suspend fun getRandomPopular(showAdult: Boolean = false): Anime? {
        val page = Random.nextInt(1, 10)
        val res = browse(
            AnimeFilter(sort = SortOption.POPULARITY),
            page = page,
            perPage = 20,
            showAdult = showAdult
        )
        return res.items.randomOrNull()
    }

    private fun extractDataObject(raw: String): JSONObject {
        val root = runCatching { JSONObject(raw) }.getOrElse {
            throw TerminalApiException(500, "ERR AL // MALFORMED JSON RESPONSE")
        }
        val errors = root.optJSONArray("errors")
        if (errors != null && errors.length() > 0) {
            val firstMsg = errors.optJSONObject(0)?.optString("message").orEmpty()
            val status = errors.optJSONObject(0)?.optInt("status", 400) ?: 400
            if (root.isNull("data") || root.optJSONObject("data") == null) {
                throw TerminalApiException(status, "ERR AL // ${firstMsg.take(44).ifBlank { "GRAPHQL ERROR" }}")
            }
        }
        return root.optJSONObject("data")
            ?: throw TerminalApiException(500, "ERR AL // EMPTY GRAPHQL RESPONSE")
    }

    internal fun parsePageMedia(raw: String, showAdult: Boolean = false): PageResult<Anime> {
        val data = extractDataObject(raw)
        val pageObj = data.optJSONObject("Page")
            ?: throw TerminalApiException(500, "ERR AL // MISSING PAGE DATA")
        val pageInfo = pageObj.optJSONObject("pageInfo")
        val hasNext = pageInfo?.optBoolean("hasNextPage", false) == true
        val total = if (pageInfo != null && !pageInfo.isNull("total")) pageInfo.optInt("total") else null
        val arr = pageObj.optJSONArray("media") ?: JSONArray()
        var parsed = 0
        var dropped = 0
        val list = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj == null) {
                    dropped++
                    continue
                }
                val item = runCatching { parseMedia(obj) }.onFailure {
                    HttpDebugLog.recordError("AL SKIP BAD ITEM #$i: ${it.message}")
                }.getOrNull()
                if (item == null) {
                    dropped++
                    continue
                }
                parsed++
                if (showAdult || !item.resolvedIsAdult) {
                    add(item)
                }
            }
        }
        if (arr.length() > 0) {
            HttpDebugLog.recordRequest("AL", "parse:media", 200, 1L, raw.length, cacheHit = true, note = "parsed $parsed / dropped $dropped")
            if (dropped * 2 > arr.length()) {
                throw TerminalApiException(500, "ERR AL // PAYLOAD SCHEMA DRIFT (dropped $dropped/${arr.length()})")
            }
        }
        val warning = if (dropped > 0 && arr.length() > 0) "AL dropped $dropped/${arr.length()} malformed items" else null
        return PageResult(list, hasNext, AnimeSource.ANILIST, totalCount = total, dropWarning = warning)
    }

    private fun parseRankings(m: JSONObject): List<AnimeRankingItem> {
        val rankingsArr = m.optJSONArray("rankings") ?: return emptyList()
        return buildList {
            for (i in 0 until rankingsArr.length()) {
                val r = rankingsArr.optJSONObject(i) ?: continue
                val rk = r.optInt("rank", -1)
                if (rk <= 0) continue
                add(
                    AnimeRankingItem(
                        rank = rk,
                        type = r.optString("type"),
                        context = r.optString("context").uppercase()
                    )
                )
            }
        }
    }

    private fun parseMedia(m: JSONObject): Anime {
        val id = m.optInt("id", -1)
        require(id > 0) { "Missing media id" }
        val malId = if (m.isNull("idMal")) null else m.optInt("idMal").takeIf { it > 0 }
        val titleObj = m.optJSONObject("title")
        val coverObj = m.optJSONObject("coverImage")
        val rawScore = when {
            !m.isNull("averageScore") -> m.optDouble("averageScore", Double.NaN).takeIf { !it.isNaN() && it > 0 }?.div(10.0)
            !m.isNull("meanScore") -> m.optDouble("meanScore", Double.NaN).takeIf { !it.isNaN() && it > 0 }?.div(10.0)
            else -> null
        }

        val rankings = parseRankings(m)
        val ratedRank = rankings.firstOrNull { it.type == "RATED" && it.context.contains("ALL TIME", true) }?.rank
            ?: rankings.firstOrNull { it.type == "RATED" }?.rank
        val popRank = rankings.firstOrNull { it.type == "POPULAR" }?.rank

        val genresArr = m.optJSONArray("genres") ?: JSONArray()
        val genres = List(genresArr.length()) { genresArr.optString(it) }
            .filter { it.isNotBlank() && !it.equals("null", true) }
            .take(6)

        val tagsArr = m.optJSONArray("tags") ?: JSONArray()
        val tags = buildList {
            for (i in 0 until tagsArr.length()) {
                val t = tagsArr.optJSONObject(i) ?: continue
                val n = t.optString("name").cleanText() ?: continue
                add(
                    AnimeTag(
                        name = n,
                        category = t.optString("category").cleanText().orEmpty(),
                        rank = t.optInt("rank", 0),
                        isMediaSpoiler = t.optBoolean("isMediaSpoiler", false),
                        isAdult = t.optBoolean("isAdult", false)
                    )
                )
            }
        }

        val studioEdges = m.optJSONObject("studios")?.optJSONArray("edges")
        val studios = mutableListOf<String>()
        val producers = mutableListOf<String>()
        if (studioEdges != null) {
            for (i in 0 until studioEdges.length()) {
                val e = studioEdges.optJSONObject(i) ?: continue
                val name = e.optJSONObject("node")?.optString("name")?.cleanText() ?: continue
                if (e.optBoolean("isMain", false)) studios.add(name) else producers.add(name)
            }
        } else {
            val studioNodes = m.optJSONObject("studios")?.optJSONArray("nodes") ?: JSONArray()
            for (i in 0 until studioNodes.length()) {
                studioNodes.optJSONObject(i)?.optString("name")?.cleanText()?.let { studios.add(it) }
            }
        }

        val synArr = m.optJSONArray("synonyms") ?: JSONArray()
        val synonyms = List(synArr.length()) { synArr.optString(it) }.filter { it.isNotBlank() && !it.equals("null", true) }.take(4)

        val nextEpObj = m.optJSONObject("nextAiringEpisode")
        val nextEp = if (nextEpObj != null && !nextEpObj.isNull("episode") && !nextEpObj.isNull("airingAt")) {
            NextEpisodeInfo(
                episode = nextEpObj.optInt("episode"),
                airingAtSeconds = nextEpObj.optLong("airingAt")
            )
        } else null

        val trailerObj = m.optJSONObject("trailer")
        val trailerUrl = if (trailerObj != null && trailerObj.optString("site").equals("youtube", true)) {
            val tid = trailerObj.optString("id")
            if (tid.isNotBlank() && tid != "null") "https://www.youtube.com/watch?v=$tid" else null
        } else null

        val linksArr = m.optJSONArray("externalLinks") ?: JSONArray()
        val links = List(linksArr.length()) {
            val l = linksArr.optJSONObject(it)
            ExternalLinkItem(l?.optString("site").orEmpty(), l?.optString("url").orEmpty())
        }.filter { it.url.isNotBlank() }

        val mediumUrl = coverObj?.optString("medium").cleanUrl()
        val largeUrl = coverObj?.optString("large").cleanUrl()
        val extraLargeUrl = coverObj?.optString("extraLarge").cleanUrl()

        val isAdult = m.optBoolean("isAdult", false) ||
            genres.any { it.equals("Hentai", true) || it.equals("Erotica", true) }

        return Anime(
            uid = "anilist:$id",
            source = AnimeSource.ANILIST,
            id = id.toString(),
            malId = malId,
            anilistId = id,
            title = AnimeTitle(
                romaji = titleObj?.optString("romaji")?.cleanText(),
                english = titleObj?.optString("english")?.cleanText(),
                native = titleObj?.optString("native")?.cleanText()
            ),
            poster = AnimePoster(
                small = mediumUrl,
                medium = largeUrl.ifBlank { mediumUrl },
                large = extraLargeUrl.ifBlank { largeUrl },
                color = coverObj?.optString("color")?.cleanText()
            ),
            banner = m.optString("bannerImage").cleanText(),
            synopsis = cleanHtml(m.optString("description").cleanText()),
            score = rawScore,
            rank = ratedRank,
            popularity = if (m.isNull("popularity")) null else m.optInt("popularity").takeIf { it > 0 },
            popularityRank = popRank,
            membersCount = if (m.isNull("popularity")) null else m.optInt("popularity").takeIf { it > 0 },
            favorites = if (m.isNull("favourites")) null else m.optInt("favourites"),
            format = m.optString("format").cleanText(),
            status = normalizeStatus(m.optString("status")),
            episodes = if (m.isNull("episodes")) null else m.optInt("episodes").takeIf { it > 0 },
            durationMin = if (m.isNull("duration")) null else m.optInt("duration").takeIf { it > 0 },
            season = m.optString("season").cleanText(),
            year = if (m.isNull("seasonYear")) null else m.optInt("seasonYear").takeIf { it > 0 },
            startDate = formatFuzzyDate(m.optJSONObject("startDate")),
            endDate = formatFuzzyDate(m.optJSONObject("endDate")),
            isAdult = isAdult,
            sourceMaterial = m.optString("source").cleanText()?.replace('_', ' '),
            countryOfOrigin = m.optString("countryOfOrigin").cleanText(),
            synonyms = synonyms,
            genres = genres,
            tags = tags,
            studios = studios.distinct(),
            producers = producers.distinct(),
            nextEpisode = nextEp,
            trailerUrl = trailerUrl,
            externalLinks = links,
            rankings = rankings,
            characters = parseCharacters(m),
            relations = parseRelations(m),
            recommendations = parseRecommendations(m),
            staff = parseStaff(m)
        )
    }

    private fun parseCharacters(m: JSONObject): List<AnimeCharacter> {
        val charsEdges = m.optJSONObject("characters")?.optJSONArray("edges") ?: return emptyList()
        return buildList {
            for (idx in 0 until charsEdges.length()) {
                runCatching {
                    val edge = charsEdges.optJSONObject(idx) ?: return@runCatching
                    val node = edge.optJSONObject("node") ?: return@runCatching
                    val vas = edge.optJSONArray("voiceActors")
                    val va = if (vas != null && vas.length() > 0) vas.optJSONObject(0) else null
                    val name = node.optJSONObject("name")?.optString("full")?.cleanText() ?: return@runCatching
                    add(
                        AnimeCharacter(
                            name = name,
                            role = edge.optString("role", "SUPPORTING").ifBlank { "SUPPORTING" },
                            imageUrl = node.optJSONObject("image")?.optString("medium")?.cleanText(),
                            description = cleanHtml(node.optString("description").cleanText()),
                            voiceActorName = va?.optJSONObject("name")?.optString("full")?.cleanText(),
                            voiceActorImageUrl = va?.optJSONObject("image")?.optString("medium")?.cleanText()
                        )
                    )
                }
            }
        }
    }

    private fun parseRelations(m: JSONObject): List<AnimeRelation> {
        val relEdges = m.optJSONObject("relations")?.optJSONArray("edges") ?: return emptyList()
        return buildList {
            for (i in 0 until relEdges.length()) {
                runCatching {
                    val edge = relEdges.optJSONObject(i) ?: return@runCatching
                    val node = edge.optJSONObject("node") ?: return@runCatching
                    if (node.optString("type") != "ANIME") return@runCatching
                    val nid = node.optInt("id", -1).takeIf { it > 0 } ?: return@runCatching
                    val nTitle = node.optJSONObject("title")?.optString("english")?.cleanText()
                        ?: node.optJSONObject("title")?.optString("romaji")?.cleanText()
                        ?: "Untitled"
                    add(
                        AnimeRelation(
                            relationType = edge.optString("relationType").replace("_", " "),
                            id = nid.toString(),
                            source = AnimeSource.ANILIST,
                            title = nTitle,
                            coverUrl = node.optJSONObject("coverImage")?.optString("medium")?.cleanText(),
                            format = node.optString("format").cleanText(),
                            isAdult = node.optBoolean("isAdult", false)
                        )
                    )
                }
            }
        }
    }

    private fun parseRecommendations(m: JSONObject): List<AnimeRecommendation> {
        val recNodes = m.optJSONObject("recommendations")?.optJSONArray("nodes") ?: return emptyList()
        return buildList {
            for (i in 0 until recNodes.length()) {
                runCatching {
                    val mr = recNodes.optJSONObject(i)?.optJSONObject("mediaRecommendation") ?: return@runCatching
                    val typeStr = mr.optString("type", "ANIME")
                    if (typeStr.isNotBlank() && typeStr != "ANIME") return@runCatching
                    val rid = mr.optInt("id", -1).takeIf { it > 0 } ?: return@runCatching
                    val rTitle = mr.optJSONObject("title")?.optString("english")?.cleanText()
                        ?: mr.optJSONObject("title")?.optString("romaji")?.cleanText()
                        ?: "Untitled"
                    add(
                        AnimeRecommendation(
                            id = rid.toString(),
                            source = AnimeSource.ANILIST,
                            title = rTitle,
                            coverUrl = mr.optJSONObject("coverImage")?.optString("medium")?.cleanText(),
                            score = if (mr.isNull("averageScore")) null else mr.optDouble("averageScore", Double.NaN).takeIf { !it.isNaN() }?.div(10.0),
                            isAdult = mr.optBoolean("isAdult", false)
                        )
                    )
                }
            }
        }
    }

    private fun parseStaff(m: JSONObject): List<AnimeStaffMember> {
        val staffEdges = m.optJSONObject("staff")?.optJSONArray("edges") ?: return emptyList()
        return buildList {
            for (i in 0 until staffEdges.length()) {
                runCatching {
                    val edge = staffEdges.optJSONObject(i) ?: return@runCatching
                    val name = edge.optJSONObject("node")?.optJSONObject("name")?.optString("full")?.cleanText() ?: return@runCatching
                    add(AnimeStaffMember(name = name, role = edge.optString("role")))
                }
            }
        }
    }

    private fun String?.cleanText(): String? =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

    private fun String?.cleanUrl(): String =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }.orEmpty()

    private fun formatFuzzyDate(d: JSONObject?): String? {
        if (d == null) return null
        val y = if (d.isNull("year")) null else d.optInt("year").takeIf { it > 0 }
        val m = if (d.isNull("month")) null else d.optInt("month").takeIf { it in 1..12 }
        val day = if (d.isNull("day")) null else d.optInt("day").takeIf { it in 1..31 }
        return when {
            y == null -> null
            m == null -> "$y"
            day == null -> "$y-${m.toString().padStart(2, '0')}"
            else -> "$y-${m.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
        }
    }

    private fun normalizeStatus(raw: String?): String? = when (raw) {
        "RELEASING" -> "AIRING"
        "FINISHED" -> "FINISHED"
        "NOT_YET_RELEASED" -> "UPCOMING"
        "HIATUS" -> "HIATUS"
        "CANCELLED" -> "CANCELLED"
        else -> raw.cleanText()
    }

    private fun mapFormat(fmt: String): String = when (fmt.uppercase()) {
        "TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL", "MUSIC" -> fmt.uppercase()
        else -> "TV"
    }

    private fun mapStatus(st: String): String = when (st.uppercase()) {
        "AIRING", "RELEASING" -> "RELEASING"
        "FINISHED" -> "FINISHED"
        "UPCOMING", "NOT_YET_RELEASED" -> "NOT_YET_RELEASED"
        "HIATUS" -> "HIATUS"
        else -> "FINISHED"
    }

    private fun cleanHtml(text: String?): String? {
        if (text == null) return null
        return text
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }
}
