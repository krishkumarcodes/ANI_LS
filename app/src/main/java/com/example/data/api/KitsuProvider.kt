package com.example.data.api

import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeEpisode
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeTitle
import com.example.data.model.ExternalLinkItem
import com.example.data.model.PageResult
import com.example.data.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.random.Random

object KitsuProvider {
    private const val BASE = "https://kitsu.io/api/edge"
    private val headers = mapOf("Accept" to "application/vnd.api+json")

    @Volatile
    private var categorySlugMap: Map<String, String> = mapOf(
        "sci-fi" to "science-fiction",
        "science fiction" to "science-fiction",
        "slice of life" to "slice-of-life",
        "mahou shoujo" to "mahou-shoujo",
        "boys love" to "yaoi",
        "girls love" to "shoujo-ai",
        "martial arts" to "martial-arts",
        "school life" to "school-life",
        "super power" to "super-power",
        "post apocalyptic" to "post-apocalyptic"
    )

    suspend fun ping(): Boolean {
        return try {
            val raw = NetworkClient.getString("$BASE/trending/anime?limit=1", headers, maxRetries = 0, fastPing = true)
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
        if (filter.isEmpty && page == 1) {
            return getTrending(limit, showAdult)
        }
        val offset = (page - 1) * limit
        val params = mutableListOf(
            "page[limit]=$limit",
            "page[offset]=$offset",
            "include=categories,genres"
        )
        if (filter.query.isNotBlank()) {
            params.add("filter[text]=${URLEncoder.encode(filter.query.trim(), "UTF-8")}")
        }
        filter.format?.let { params.add("filter[subtype]=${mapSubtype(it)}") }
        filter.status?.let {
            val st = when (it.uppercase()) {
                "AIRING", "RELEASING" -> "current"
                "FINISHED" -> "finished"
                "UPCOMING" -> "upcoming"
                else -> it.lowercase()
            }
            params.add("filter[status]=$st")
        }
        if (filter.season != null) params.add("filter[season]=${filter.season.lowercase()}")
        if (filter.year != null) params.add("filter[seasonYear]=${filter.year}")
        if (filter.genres.isNotEmpty()) {
            val slugs = filter.genres.map { toCategorySlug(it) }
            params.add("filter[categories]=${URLEncoder.encode(slugs.joinToString(","), "UTF-8")}")
        }
        if (filter.query.isBlank()) {
            val sort = when (filter.sort) {
                SortOption.TRENDING -> "-userCount"
                SortOption.POPULARITY -> "popularityRank"
                SortOption.SCORE -> "-averageRating"
                SortOption.NEWEST -> "-startDate"
                SortOption.TITLE_AZ -> "canonicalTitle"
            }
            params.add("sort=$sort")
        }

        val raw = NetworkClient.getString("$BASE/anime?${params.joinToString("&")}", headers)
        return withContext(Dispatchers.Default) {
            val parsed = parseAnimeList(raw, limit)
            val filtered = parsed.items.filter { anime ->
                val adultOk = showAdult || !anime.ageRating.equals("R18", ignoreCase = true)
                val scoreOk = filter.minScore <= 0 || (anime.score ?: 0.0) >= filter.minScore.toDouble()
                adultOk && scoreOk
            }
            parsed.copy(items = filtered)
        }
    }

    suspend fun getTrending(limit: Int = 20, showAdult: Boolean = false): PageResult<Anime> {
        val raw = NetworkClient.getString(
            "$BASE/trending/anime?limit=$limit&include=categories,genres",
            headers
        )
        return withContext(Dispatchers.Default) {
            val parsed = parseAnimeList(raw, limit)
            val filtered = if (showAdult) parsed.items else parsed.items.filter {
                !it.ageRating.equals("R18", ignoreCase = true)
            }
            parsed.copy(items = filtered, hasNextPage = false)
        }
    }

    suspend fun getDetail(id: String): Anime = coroutineScope {
        val baseUrl = "$BASE/anime/$id?include=categories,genres,animeProductions.producer,streamingLinks,mappings"
        val baseDef = async { NetworkClient.getString(baseUrl, headers) }
        val castingsDef = async {
            try {
                NetworkClient.getString("$BASE/anime/$id/castings?include=character&page[limit]=14", headers, maxRetries = 0)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val episodesDef = async {
            try {
                NetworkClient.getString("$BASE/anime/$id/episodes?page[limit]=20&sort=number", headers, maxRetries = 0)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        val raw = baseDef.await()
        val castingsRaw = castingsDef.await()
        val episodesRaw = episodesDef.await()

        withContext(Dispatchers.Default) {
            val root = JSONObject(raw)
            val data = root.optJSONObject("data")
                ?: throw TerminalApiException(404, "ERR 404 // ANIME NOT FOUND ON KITSU")
            val includedMap = buildIncludedMap(root.optJSONArray("included"))
            val baseAnime = parseAnimeResource(data, includedMap, includeDeep = true)

            val extraCharacters = if (!castingsRaw.isNullOrBlank()) {
                parseCastings(castingsRaw)
            } else emptyList()

            val extraEpisodes = if (!episodesRaw.isNullOrBlank()) {
                parseEpisodes(episodesRaw)
            } else emptyList()

            baseAnime.copy(
                characters = if (extraCharacters.isNotEmpty()) extraCharacters else baseAnime.characters,
                episodeList = if (extraEpisodes.isNotEmpty()) extraEpisodes else baseAnime.episodeList
            )
        }
    }

    suspend fun findByMalId(malId: Int): Anime? {
        return try {
            val url = "$BASE/mappings?filter[externalSite]=myanimelist/anime&filter[externalId]=$malId&include=item"
            val raw = NetworkClient.getString(url, headers, maxRetries = 1)
            withContext(Dispatchers.Default) {
                val root = JSONObject(raw)
                val included = buildIncludedMap(root.optJSONArray("included"))
                val dataArr = root.optJSONArray("data") ?: return@withContext null
                if (dataArr.length() == 0) return@withContext null
                val itemRef = dataArr.getJSONObject(0)
                    .optJSONObject("relationships")
                    ?.optJSONObject("item")
                    ?.optJSONObject("data") ?: return@withContext null
                val itemObj = included["${itemRef.optString("type")}:${itemRef.optString("id")}"]
                    ?: return@withContext null
                parseAnimeResource(itemObj, included, includeDeep = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getGenres(): List<String> {
        val raw = NetworkClient.getString("$BASE/categories?page[limit]=40&sort=-totalMediaCount", headers)
        return withContext(Dispatchers.Default) {
            val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
            val updatedMap = categorySlugMap.toMutableMap()
            val titles = buildList {
                for (i in 0 until arr.length()) {
                    val attrs = arr.getJSONObject(i).optJSONObject("attributes") ?: continue
                    val title = attrs.optString("title").trim()
                    val slug = attrs.optString("slug").trim()
                    val nsfw = attrs.optBoolean("nsfw", false)
                    if (!nsfw && title.isNotBlank()) {
                        if (slug.isNotBlank()) updatedMap[title.lowercase()] = slug
                        add(title)
                    }
                }
            }
            categorySlugMap = updatedMap
            titles.ifEmpty {
                listOf("Action", "Adventure", "Comedy", "Drama", "Fantasy", "Romance", "Sci-Fi", "Slice of Life")
            }
        }
    }

    suspend fun getRandomPopular(): Anime? {
        val page = Random.nextInt(1, 5)
        return browse(AnimeFilter(sort = SortOption.POPULARITY), page = page, limit = 20)
            .items.randomOrNull()
    }

    private fun toCategorySlug(genre: String): String {
        val lower = genre.trim().lowercase()
        return categorySlugMap[lower]
            ?: lower.replace("&", "and")
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
    }

    private fun mapSubtype(fmt: String): String = when (fmt.uppercase()) {
        "TV", "OVA", "ONA" -> fmt.uppercase()
        "MOVIE" -> "movie"
        "SPECIAL" -> "special"
        "MUSIC" -> "music"
        else -> fmt
    }

    private fun parseCastings(raw: String): List<AnimeCharacter> {
        val root = JSONObject(raw)
        val included = buildIncludedMap(root.optJSONArray("included"))
        val arr = root.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val casting = arr.getJSONObject(i)
                val charRef = casting.optJSONObject("relationships")
                    ?.optJSONObject("character")
                    ?.optJSONObject("data") ?: continue
                val charObj = included["characters:${charRef.optString("id")}"] ?: continue
                val cAttr = charObj.optJSONObject("attributes") ?: continue
                val name = cAttr.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: continue
                val img = cAttr.optJSONObject("image")?.optString("original")
                    ?.takeIf { it.isNotBlank() && it != "null" }
                add(
                    AnimeCharacter(
                        name = name,
                        role = if (casting.optJSONObject("attributes")?.optBoolean("featured") == true) "MAIN" else "SUPPORTING",
                        imageUrl = img
                    )
                )
            }
        }
    }

    private fun parseEpisodes(raw: String): List<AnimeEpisode> {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("data") ?: return emptyList()
        return List(arr.length()) { i ->
            val eAttr = arr.getJSONObject(i).optJSONObject("attributes")
            AnimeEpisode(
                number = eAttr?.optInt("number", i + 1) ?: (i + 1),
                title = eAttr?.optString("canonicalTitle")?.takeIf { it.isNotBlank() && it != "null" },
                airDate = eAttr?.optString("airdate")?.takeIf { it.isNotBlank() && it != "null" }
            )
        }.sortedBy { it.number }
    }

    private fun parseAnimeList(raw: String, limit: Int): PageResult<Anime> {
        val root = JSONObject(raw)
        val included = buildIncludedMap(root.optJSONArray("included"))
        val arr = root.optJSONArray("data") ?: JSONArray()
        val list = List(arr.length()) {
            parseAnimeResource(arr.getJSONObject(it), included, includeDeep = false)
        }
        val nextLink = root.optJSONObject("links")?.optString("next")
        val hasNext = !nextLink.isNullOrBlank() && nextLink != "null" && list.size >= limit
        return PageResult(list, hasNext, AnimeSource.KITSU)
    }

    private fun buildIncludedMap(arr: JSONArray?): Map<String, JSONObject> {
        if (arr == null) return emptyMap()
        val map = HashMap<String, JSONObject>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            map["${obj.optString("type")}:${obj.optString("id")}"] = obj
        }
        return map
    }

    private fun parseAnimeResource(
        res: JSONObject,
        included: Map<String, JSONObject>,
        includeDeep: Boolean
    ): Anime {
        val id = res.getString("id")
        val attr = res.getJSONObject("attributes")
        val titles = attr.optJSONObject("titles")
        val posterObj = attr.optJSONObject("posterImage")
        val coverObj = attr.optJSONObject("coverImage")

        val avgRatingStr = attr.optString("averageRating")
        val score = avgRatingStr.toDoubleOrNull()?.div(10.0)

        val rels = res.optJSONObject("relationships")
        val genres = mutableListOf<String>()
        rels?.optJSONObject("categories")?.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val ref = arr.getJSONObject(i)
                val cat = included["categories:${ref.optString("id")}"]
                val title = cat?.optJSONObject("attributes")?.optString("title")
                if (!title.isNullOrBlank()) genres.add(title)
            }
        }
        if (genres.isEmpty()) {
            rels?.optJSONObject("genres")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val ref = arr.getJSONObject(i)
                    val g = included["genres:${ref.optString("id")}"]
                    val name = g?.optJSONObject("attributes")?.optString("name")
                    if (!name.isNullOrBlank()) genres.add(name)
                }
            }
        }

        val studios = mutableListOf<String>()
        val links = mutableListOf<ExternalLinkItem>()
        var malId: Int? = null
        var anilistId: Int? = null

        if (includeDeep && rels != null) {
            rels.optJSONObject("animeProductions")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val prod = included["animeProductions:${arr.getJSONObject(i).optString("id")}"]
                    val producerRef = prod?.optJSONObject("relationships")?.optJSONObject("producer")?.optJSONObject("data")
                    val producer = producerRef?.let { included["producers:${it.optString("id")}"] }
                    val name = producer?.optJSONObject("attributes")?.optString("name")
                    if (!name.isNullOrBlank()) studios.add(name)
                }
            }

            rels.optJSONObject("streamingLinks")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val linkObj = included["streamingLinks:${arr.getJSONObject(i).optString("id")}"]
                    val url = linkObj?.optJSONObject("attributes")?.optString("url")
                    if (!url.isNullOrBlank()) {
                        val host = runCatching { java.net.URI(url).host?.removePrefix("www.") ?: "STREAM" }.getOrDefault("STREAM")
                        links.add(ExternalLinkItem(host.uppercase(), url))
                    }
                }
            }

            rels.optJSONObject("mappings")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val mObj = included["mappings:${arr.getJSONObject(i).optString("id")}"]
                    val mAttr = mObj?.optJSONObject("attributes") ?: continue
                    val extSite = mAttr.optString("externalSite")
                    val extId = mAttr.optString("externalId").toIntOrNull() ?: continue
                    when (extSite) {
                        "myanimelist/anime" -> malId = extId
                        "anilist/anime" -> anilistId = extId
                    }
                }
            }
        }

        val ytId = attr.optString("youtubeVideoId").takeIf { it.isNotBlank() && it != "null" }
        val statusNormalized = when (attr.optString("status")) {
            "current" -> "AIRING"
            "finished" -> "FINISHED"
            "upcoming" -> "UPCOMING"
            "tba" -> "UPCOMING"
            else -> attr.optString("status").uppercase().takeIf { it.isNotBlank() && it != "NULL" }
        }
        val startDate = attr.optString("startDate").takeIf { it.isNotBlank() && it != "null" }
        val year = startDate?.take(4)?.toIntOrNull()

        return Anime(
            uid = "kitsu:$id",
            source = AnimeSource.KITSU,
            id = id,
            malId = malId,
            anilistId = anilistId,
            kitsuId = id,
            title = AnimeTitle(
                romaji = titles?.optString("en_jp")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: attr.optString("canonicalTitle").takeIf { it.isNotBlank() },
                english = titles?.optString("en")?.takeIf { it.isNotBlank() && it != "null" },
                native = titles?.optString("ja_jp")?.takeIf { it.isNotBlank() && it != "null" }
            ),
            poster = AnimePoster(
                small = posterObj?.optString("small").orEmpty().ifBlank { posterObj?.optString("tiny").orEmpty() },
                medium = posterObj?.optString("medium").orEmpty(),
                large = posterObj?.optString("large").orEmpty().ifBlank { posterObj?.optString("original").orEmpty() }
            ),
            banner = coverObj?.optString("large")?.takeIf { it.isNotBlank() && it != "null" }
                ?: coverObj?.optString("original")?.takeIf { it.isNotBlank() && it != "null" },
            synopsis = attr.optString("synopsis").takeIf { it.isNotBlank() && it != "null" },
            score = score,
            rank = if (attr.isNull("ratingRank")) null else attr.optInt("ratingRank"),
            popularity = if (attr.isNull("popularityRank")) null else attr.optInt("popularityRank"),
            favorites = if (attr.isNull("favoritesCount")) null else attr.optInt("favoritesCount"),
            format = attr.optString("subtype").uppercase().takeIf { it.isNotBlank() && it != "NULL" },
            status = statusNormalized,
            episodes = if (attr.isNull("episodeCount")) null else attr.optInt("episodeCount"),
            durationMin = if (attr.isNull("episodeLength")) null else attr.optInt("episodeLength"),
            year = year,
            startDate = startDate,
            endDate = attr.optString("endDate").takeIf { it.isNotBlank() && it != "null" },
            ageRating = attr.optString("ageRating").takeIf { it.isNotBlank() && it != "null" },
            genres = genres.distinct(),
            studios = studios.distinct(),
            trailerUrl = ytId?.let { "https://www.youtube.com/watch?v=$it" },
            externalLinks = links
        )
    }
}
