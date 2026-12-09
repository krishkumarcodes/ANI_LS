package com.example.data.api

import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeRecommendation
import com.example.data.model.AnimeRelation
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeStaffMember
import com.example.data.model.AnimeTitle
import com.example.data.model.ExternalLinkItem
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
    private const val ENDPOINT = "https://graphql.anilist.co"

    private const val MEDIA_CARD_FIELDS = """
        id
        idMal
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
        averageScore
        meanScore
        popularity
        favourites
        rankings { rank type context allTime }
        genres
        studios(isMain: true) { nodes { name } }
        nextAiringEpisode { episode airingAt timeUntilAiring }
        trailer { id site }
        externalLinks { site url }
    """

    suspend fun ping(): Boolean {
        return try {
            val q = """query { Page(page: 1, perPage: 1) { media(type: ANIME) { id } } }"""
            val payload = JSONObject().put("query", q).toString()
            val raw = NetworkClient.postJson(ENDPOINT, payload, maxRetries = 0, fastPing = true)
            val root = JSONObject(raw)
            root.optJSONObject("data") != null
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
        showAdult: Boolean = false
    ): PageResult<Anime> {
        val vars = JSONObject()
            .put("page", page)
            .put("perPage", perPage)
        if (!showAdult) vars.put("isAdult", false)
        val trimmedQuery = filter.query.trim()
        if (trimmedQuery.isNotBlank()) vars.put("search", trimmedQuery)
        filter.format?.let { vars.put("formatIn", JSONArray().put(mapFormat(it))) }
        filter.status?.let { vars.put("status", mapStatus(it)) }
        filter.season?.let { vars.put("season", it.uppercase()) }
        filter.year?.let { vars.put("seasonYear", it) }
        if (filter.genres.isNotEmpty()) {
            vars.put("genreIn", JSONArray(filter.genres))
        }
        if (filter.minScore > 0) {
            vars.put("minScore", ((filter.minScore * 10) - 1).coerceIn(0, 99))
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
              ${'$'}genreIn: [String],
              ${'$'}formatIn: [MediaFormat],
              ${'$'}status: MediaStatus,
              ${'$'}minScore: Int,
              ${'$'}isAdult: Boolean
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { hasNextPage }
                media(
                  type: ANIME,
                  search: ${'$'}search,
                  sort: ${'$'}sort,
                  season: ${'$'}season,
                  seasonYear: ${'$'}seasonYear,
                  genre_in: ${'$'}genreIn,
                  format_in: ${'$'}formatIn,
                  status: ${'$'}status,
                  averageScore_greater: ${'$'}minScore,
                  isAdult: ${'$'}isAdult
                ) {
                  $MEDIA_CARD_FIELDS
                }
              }
            }
        """.trimIndent()

        val payload = JSONObject().put("query", query).put("variables", vars).toString()
        val raw = NetworkClient.postJson(ENDPOINT, payload)
        return withContext(Dispatchers.Default) { parsePageMedia(raw) }
    }

    suspend fun getDetail(id: Int): Anime {
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                $MEDIA_CARD_FIELDS
                characters(perPage: 12, sort: ROLE) {
                  edges {
                    role
                    node { name { full } image { medium } }
                    voiceActors(language: JAPANESE) { name { full } image { medium } }
                  }
                }
                relations {
                  edges {
                    relationType
                    node { id title { romaji english } coverImage { medium } format type }
                  }
                }
                recommendations(perPage: 10, sort: RATING_DESC) {
                  nodes {
                    mediaRecommendation { id type title { romaji english } coverImage { large } averageScore }
                  }
                }
                staff(perPage: 8) {
                  edges { role node { name { full } } }
                }
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("id", id)
        val payload = JSONObject().put("query", query).put("variables", vars).toString()
        val raw = NetworkClient.postJson(ENDPOINT, payload)
        return withContext(Dispatchers.Default) {
            val data = extractDataObject(raw)
            val media = data.optJSONObject("Media")
                ?: throw TerminalApiException(404, "ERR 404 // ANIME NOT FOUND ON ANILIST")
            parseMedia(media)
        }
    }

    suspend fun getAiringSchedule(startEpochSec: Long, endEpochSec: Long): List<AiringScheduleItem> {
        val query = """
            query (${'$'}start: Int, ${'$'}end: Int, ${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 50) {
                pageInfo { hasNextPage }
                airingSchedules(airingAt_greater: ${'$'}start, airingAt_lesser: ${'$'}end, sort: TIME) {
                  airingAt
                  episode
                  media {
                    id
                    idMal
                    isAdult
                    title { romaji english native }
                    coverImage { medium large extraLarge color }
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
        for (page in 1..2) {
            val vars = JSONObject()
                .put("start", startEpochSec.toInt())
                .put("end", endEpochSec.toInt())
                .put("page", page)
            val payload = JSONObject().put("query", query).put("variables", vars).toString()
            val raw = NetworkClient.postJson(ENDPOINT, payload)
            val hasNext = withContext(Dispatchers.Default) {
                val data = extractDataObject(raw)
                val pageObj = data.optJSONObject("Page")
                    ?: throw TerminalApiException(500, "ERR AL // INVALID SCHEDULE PAYLOAD")
                val arr = pageObj.optJSONArray("airingSchedules") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val media = item.optJSONObject("media") ?: continue
                    if (media.optBoolean("isAdult", false)) continue
                    results.add(
                        AiringScheduleItem(
                            anime = parseMedia(media),
                            episode = item.optInt("episode", 1),
                            airingAtSeconds = item.optLong("airingAt", 0L)
                        )
                    )
                }
                pageObj.optJSONObject("pageInfo")?.optBoolean("hasNextPage", false) == true
            }
            if (!hasNext) break
        }
        return results
    }

    suspend fun getGenres(): List<String> {
        val query = """query { GenreCollection }"""
        val payload = JSONObject().put("query", query).toString()
        val raw = NetworkClient.postJson(ENDPOINT, payload)
        return withContext(Dispatchers.Default) {
            val arr = extractDataObject(raw).optJSONArray("GenreCollection") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val g = arr.optString(i)
                    if (g.isNotBlank() && g != "Hentai") add(g)
                }
            }
        }
    }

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
        val root = JSONObject(raw)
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

    private fun parsePageMedia(raw: String): PageResult<Anime> {
        val data = extractDataObject(raw)
        val pageObj = data.optJSONObject("Page")
            ?: throw TerminalApiException(500, "ERR AL // MISSING PAGE DATA")
        val hasNext = pageObj.optJSONObject("pageInfo")?.optBoolean("hasNextPage", false) == true
        val arr = pageObj.optJSONArray("media") ?: JSONArray()
        val list = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                add(parseMedia(arr.getJSONObject(i)))
            }
        }
        return PageResult(list, hasNext, AnimeSource.ANILIST)
    }

    private fun parseMedia(m: JSONObject): Anime {
        val id = m.getInt("id")
        val malId = if (m.isNull("idMal")) null else m.optInt("idMal")
        val titleObj = m.optJSONObject("title")
        val coverObj = m.optJSONObject("coverImage")
        val rawScore = if (m.isNull("averageScore")) {
            if (m.isNull("meanScore")) null else m.optDouble("meanScore") / 10.0
        } else {
            m.optDouble("averageScore") / 10.0
        }

        val rankingsArr = m.optJSONArray("rankings")
        var ratedRank: Int? = null
        if (rankingsArr != null) {
            for (i in 0 until rankingsArr.length()) {
                val r = rankingsArr.getJSONObject(i)
                if (r.optString("type") == "RATED" && r.optBoolean("allTime", false)) {
                    ratedRank = r.optInt("rank")
                    break
                }
            }
        }

        val genresArr = m.optJSONArray("genres") ?: JSONArray()
        val genres = List(genresArr.length()) { genresArr.optString(it) }.filter { it.isNotBlank() }

        val studioNodes = m.optJSONObject("studios")?.optJSONArray("nodes") ?: JSONArray()
        val studios = List(studioNodes.length()) {
            studioNodes.getJSONObject(it).optString("name")
        }.filter { it.isNotBlank() }

        val nextEpObj = m.optJSONObject("nextAiringEpisode")
        val nextEp = if (nextEpObj != null) {
            NextEpisodeInfo(
                episode = nextEpObj.optInt("episode"),
                airingAtSeconds = nextEpObj.optLong("airingAt")
            )
        } else null

        val trailerObj = m.optJSONObject("trailer")
        val trailerUrl = if (trailerObj != null && trailerObj.optString("site").equals("youtube", true)) {
            val tid = trailerObj.optString("id")
            if (tid.isNotBlank()) "https://www.youtube.com/watch?v=$tid" else null
        } else null

        val linksArr = m.optJSONArray("externalLinks") ?: JSONArray()
        val links = List(linksArr.length()) {
            val l = linksArr.getJSONObject(it)
            ExternalLinkItem(l.optString("site"), l.optString("url"))
        }.filter { it.url.isNotBlank() }

        val charsEdges = m.optJSONObject("characters")?.optJSONArray("edges") ?: JSONArray()
        val characters = List(charsEdges.length()) { idx ->
            val edge = charsEdges.getJSONObject(idx)
            val node = edge.optJSONObject("node")
            val vas = edge.optJSONArray("voiceActors")
            val va = if (vas != null && vas.length() > 0) vas.getJSONObject(0) else null
            AnimeCharacter(
                name = node?.optJSONObject("name")?.optString("full").orEmpty(),
                role = edge.optString("role", "SUPPORTING"),
                imageUrl = node?.optJSONObject("image")?.optString("medium"),
                voiceActorName = va?.optJSONObject("name")?.optString("full"),
                voiceActorImageUrl = va?.optJSONObject("image")?.optString("medium")
            )
        }.filter { it.name.isNotBlank() }

        val relEdges = m.optJSONObject("relations")?.optJSONArray("edges") ?: JSONArray()
        val relations = buildList {
            for (i in 0 until relEdges.length()) {
                val edge = relEdges.getJSONObject(i)
                val node = edge.optJSONObject("node") ?: continue
                if (node.optString("type") != "ANIME") continue
                val nTitle = node.optJSONObject("title")?.optString("romaji")
                    ?.takeIf { it.isNotBlank() && it != "null" }
                    ?: node.optJSONObject("title")?.optString("english").orEmpty()
                add(
                    AnimeRelation(
                        relationType = edge.optString("relationType").replace("_", " "),
                        id = node.getInt("id").toString(),
                        source = AnimeSource.ANILIST,
                        title = nTitle,
                        coverUrl = node.optJSONObject("coverImage")?.optString("medium"),
                        format = node.optString("format").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }

        val recNodes = m.optJSONObject("recommendations")?.optJSONArray("nodes") ?: JSONArray()
        val recs = buildList {
            for (i in 0 until recNodes.length()) {
                val mr = recNodes.getJSONObject(i).optJSONObject("mediaRecommendation") ?: continue
                val typeStr = mr.optString("type", "ANIME")
                if (typeStr.isNotBlank() && typeStr != "ANIME") continue
                val rTitle = mr.optJSONObject("title")?.optString("romaji")
                    ?.takeIf { it.isNotBlank() && it != "null" }
                    ?: mr.optJSONObject("title")?.optString("english").orEmpty()
                add(
                    AnimeRecommendation(
                        id = mr.getInt("id").toString(),
                        source = AnimeSource.ANILIST,
                        title = rTitle,
                        coverUrl = mr.optJSONObject("coverImage")?.optString("large"),
                        score = if (mr.isNull("averageScore")) null else mr.optDouble("averageScore") / 10.0
                    )
                )
            }
        }

        val staffEdges = m.optJSONObject("staff")?.optJSONArray("edges") ?: JSONArray()
        val staff = List(staffEdges.length()) { i ->
            val edge = staffEdges.getJSONObject(i)
            AnimeStaffMember(
                name = edge.optJSONObject("node")?.optJSONObject("name")?.optString("full").orEmpty(),
                role = edge.optString("role")
            )
        }.filter { it.name.isNotBlank() }

        return Anime(
            uid = "anilist:$id",
            source = AnimeSource.ANILIST,
            id = id.toString(),
            malId = malId,
            anilistId = id,
            title = AnimeTitle(
                romaji = titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" },
                english = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" },
                native = titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
            ),
            poster = AnimePoster(
                small = coverObj?.optString("medium").orEmpty(),
                medium = coverObj?.optString("large").orEmpty(),
                large = coverObj?.optString("extraLarge").orEmpty().ifBlank { coverObj?.optString("large").orEmpty() },
                color = coverObj?.optString("color")?.takeIf { it.isNotBlank() && it != "null" }
            ),
            banner = m.optString("bannerImage").takeIf { it.isNotBlank() && it != "null" },
            synopsis = cleanHtml(m.optString("description").takeIf { it.isNotBlank() && it != "null" }),
            score = rawScore,
            rank = ratedRank,
            popularity = if (m.isNull("popularity")) null else m.optInt("popularity"),
            favorites = if (m.isNull("favourites")) null else m.optInt("favourites"),
            format = m.optString("format").takeIf { it.isNotBlank() && it != "null" },
            status = normalizeStatus(m.optString("status")),
            episodes = if (m.isNull("episodes")) null else m.optInt("episodes"),
            durationMin = if (m.isNull("duration")) null else m.optInt("duration"),
            season = m.optString("season").takeIf { it.isNotBlank() && it != "null" },
            year = if (m.isNull("seasonYear")) null else m.optInt("seasonYear"),
            startDate = formatFuzzyDate(m.optJSONObject("startDate")),
            endDate = formatFuzzyDate(m.optJSONObject("endDate")),
            genres = genres,
            studios = studios,
            nextEpisode = nextEp,
            trailerUrl = trailerUrl,
            externalLinks = links,
            characters = characters,
            relations = relations,
            recommendations = recs,
            staff = staff
        )
    }

    private fun formatFuzzyDate(d: JSONObject?): String? {
        if (d == null) return null
        val y = if (d.isNull("year")) null else d.optInt("year")
        val m = if (d.isNull("month")) null else d.optInt("month")
        val day = if (d.isNull("day")) null else d.optInt("day")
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
        else -> raw?.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun mapFormat(fmt: String): String = when (fmt.uppercase()) {
        "TV", "MOVIE", "OVA", "ONA", "SPECIAL", "MUSIC" -> fmt.uppercase()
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
