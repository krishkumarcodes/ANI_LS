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
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.random.Random

object KitsuProvider {
    private const val BASE = "https://kitsu.io/api/edge"
    private val headers = mapOf("Accept" to "application/vnd.api+json")

    suspend fun ping(): Boolean {
        return try {
            NetworkClient.getString("$BASE/trending/anime?limit=1", headers, maxRetries = 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun browse(
        filter: AnimeFilter,
        page: Int = 1,
        limit: Int = 20
    ): PageResult<Anime> {
        if (filter.isEmpty) {
            return getTrending()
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
        filter.format?.let { params.add("filter[subtype]=${it.uppercase()}") }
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
            params.add("filter[categories]=${URLEncoder.encode(filter.genres.joinToString(",").lowercase(), "UTF-8")}")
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
        return parseAnimeList(raw, limit)
    }

    suspend fun getTrending(): PageResult<Anime> {
        val raw = NetworkClient.getString("$BASE/trending/anime?limit=20", headers)
        return parseAnimeList(raw, 20).copy(hasNextPage = false)
    }

    suspend fun getDetail(id: String): Anime {
        val url = "$BASE/anime/$id?include=categories,genres,episodes,animeProductions.producer,castings.character,streamingLinks"
        val raw = NetworkClient.getString(url, headers)
        val root = JSONObject(raw)
        val data = root.getJSONObject("data")
        val includedMap = buildIncludedMap(root.optJSONArray("included"))
        return parseAnimeResource(data, includedMap, includeDeep = true)
    }

    suspend fun findByMalId(malId: Int): Anime? {
        return runCatching {
            val url = "$BASE/mappings?filter[externalSite]=myanimelist/anime&filter[externalId]=$malId&include=item"
            val raw = NetworkClient.getString(url, headers, maxRetries = 1)
            val root = JSONObject(raw)
            val included = buildIncludedMap(root.optJSONArray("included"))
            val dataArr = root.optJSONArray("data") ?: return@runCatching null
            if (dataArr.length() == 0) return@runCatching null
            val itemRef = dataArr.getJSONObject(0)
                .optJSONObject("relationships")
                ?.optJSONObject("item")
                ?.optJSONObject("data") ?: return@runCatching null
            val itemObj = included["${itemRef.optString("type")}:${itemRef.optString("id")}"]
                ?: return@runCatching null
            parseAnimeResource(itemObj, included, includeDeep = false)
        }.getOrNull()
    }

    suspend fun getGenres(): List<String> {
        val raw = NetworkClient.getString("$BASE/genres?page[limit]=40", headers)
        val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
        return List(arr.length()) {
            arr.getJSONObject(it).optJSONObject("attributes")?.optString("name").orEmpty()
        }.filter { it.isNotBlank() }
    }

    suspend fun getRandomPopular(): Anime? {
        val page = Random.nextInt(1, 5)
        return browse(AnimeFilter(sort = SortOption.POPULARITY), page = page, limit = 20)
            .items.randomOrNull()
    }

    private fun parseAnimeList(raw: String, limit: Int): PageResult<Anime> {
        val root = JSONObject(raw)
        val included = buildIncludedMap(root.optJSONArray("included"))
        val arr = root.optJSONArray("data") ?: JSONArray()
        val list = List(arr.length()) {
            parseAnimeResource(arr.getJSONObject(it), included, includeDeep = false)
        }
        val hasNext = root.optJSONObject("links")?.has("next") == true && list.size >= limit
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
        val characters = mutableListOf<AnimeCharacter>()
        val episodes = mutableListOf<AnimeEpisode>()
        val links = mutableListOf<ExternalLinkItem>()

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

            rels.optJSONObject("castings")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until minOf(arr.length(), 14)) {
                    val casting = included["castings:${arr.getJSONObject(i).optString("id")}"]
                    val charRef = casting?.optJSONObject("relationships")?.optJSONObject("character")?.optJSONObject("data")
                    val charObj = charRef?.let { included["characters:${it.optString("id")}"] }
                    val cAttr = charObj?.optJSONObject("attributes")
                    val name = cAttr?.optString("name")
                    if (!name.isNullOrBlank()) {
                        characters.add(
                            AnimeCharacter(
                                name = name,
                                role = if (casting.optJSONObject("attributes")?.optBoolean("featured") == true) "MAIN" else "SUPPORTING",
                                imageUrl = cAttr.optJSONObject("image")?.optString("original")
                            )
                        )
                    }
                }
            }

            rels.optJSONObject("episodes")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val epObj = included["episodes:${arr.getJSONObject(i).optString("id")}"]
                    val eAttr = epObj?.optJSONObject("attributes") ?: continue
                    episodes.add(
                        AnimeEpisode(
                            number = eAttr.optInt("number", i + 1),
                            title = eAttr.optString("canonicalTitle").takeIf { it.isNotBlank() && it != "null" },
                            airDate = eAttr.optString("airdate").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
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
            externalLinks = links,
            characters = characters,
            episodeList = episodes.sortedBy { it.number }
        )
    }
}
