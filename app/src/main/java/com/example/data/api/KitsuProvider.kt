package com.example.data.api

import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeEpisode
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeTag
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
import kotlin.random.Random

object KitsuProvider {
    private fun baseUrl(): String = ProviderRegistry.baseUrl(AnimeSource.KITSU)
    private val headers = mapOf("Accept" to "application/vnd.api+json")

    private const val LIST_SPARSE_FIELDS =
        "fields[anime]=canonicalTitle,titles,posterImage,averageRating,subtype,status,episodeCount,startDate,ageRating,nsfw,popularityRank,ratingRank"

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
            val raw = NetworkClient.getString(
                url = "${baseUrl()}/anime?page[limit]=1&fields[anime]=slug",
                headers = headers,
                maxRetries = 0,
                fastPing = true,
                source = AnimeSource.KITSU,
                endpointLabel = "ping:anime"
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
        priority: RequestPriority = RequestPriority.USER,
        bypassDedupe: Boolean = false,
        maxRetries: Int = 1,
        failFastOn429: Boolean = false
    ): PageResult<Anime> {
        if (filter.isEmpty && page == 1) {
            return getTrending(limit, showAdult, priority, bypassDedupe, maxRetries, failFastOn429)
        }
        val offset = (page - 1) * limit
        val params = mutableListOf(
            "page[limit]=$limit",
            "page[offset]=$offset",
            LIST_SPARSE_FIELDS
        )
        val combinedText = listOfNotNull(
            filter.query.trim().takeIf { it.isNotBlank() },
            filter.studio?.trim()?.takeIf { it.isNotBlank() }
        ).joinToString(" ")
        if (combinedText.isNotBlank()) {
            params.add("filter[text]=${URLEncoder.encode(combinedText, "UTF-8")}")
        }
        filter.format?.let { params.add("filter[subtype]=${mapSubtype(it)}") }
        filter.status?.let {
            val st = when (it.uppercase()) {
                "AIRING", "RELEASING" -> "current"
                "FINISHED" -> "finished"
                "UPCOMING", "NOT_YET_RELEASED" -> "upcoming"
                else -> it.lowercase()
            }
            params.add("filter[status]=$st")
        }
        if (filter.season != null) params.add("filter[season]=${filter.season.lowercase()}")
        if (filter.year != null) params.add("filter[seasonYear]=${filter.year}")

        val includeCats = (filter.genres + filter.tags).distinct()
        if (includeCats.isNotEmpty()) {
            val slugs = includeCats.map { toCategorySlug(it) }
            params.add("filter[categories]=${URLEncoder.encode(slugs.joinToString(","), "UTF-8")}")
        }
        if (combinedText.isBlank() || filter.sort != SortOption.TRENDING) {
            val sort = when (filter.sort) {
                SortOption.TRENDING -> "-userCount"
                SortOption.POPULARITY -> "popularityRank"
                SortOption.SCORE -> "-averageRating"
                SortOption.NEWEST -> "-startDate"
                SortOption.TITLE_AZ -> "canonicalTitle"
            }
            params.add("sort=$sort")
        }

        val label = if (combinedText.isNotBlank()) "anime:search:p$page" else "anime:${filter.sort.name.lowercase()}:p$page"
        val raw = NetworkClient.getString(
            url = "${baseUrl()}/anime?${params.joinToString("&")}",
            headers = headers,
            maxRetries = maxRetries,
            bypassDedupe = bypassDedupe,
            source = AnimeSource.KITSU,
            endpointLabel = label,
            priority = priority,
            failFastOn429 = failFastOn429
        )
        return withContext(Dispatchers.Default) {
            val parsed = parseAnimeList(raw, limit)
            val minScoreDouble = filter.resolvedMinScoreTenths / 10.0
            val excludeLower = (filter.excludedGenres + filter.excludedTags).map { it.lowercase() }.toSet()
            val filtered = parsed.items.filter { anime ->
                val adultOk = showAdult || !anime.resolvedIsAdult
                val scoreOk = filter.resolvedMinScoreTenths <= 0 || (anime.score ?: 0.0) >= minScoreDouble
                val yearOk = if (filter.year == null && (filter.yearFrom != null || filter.yearTo != null)) {
                    val y = anime.year ?: 0
                    (filter.yearFrom == null || y >= filter.yearFrom) && (filter.yearTo == null || y <= filter.yearTo)
                } else true
                val excludeOk = excludeLower.isEmpty() || anime.genres.none { it.lowercase() in excludeLower }
                adultOk && scoreOk && yearOk && excludeOk
            }
            parsed.copy(items = filtered)
        }
    }

    suspend fun previewCount(filter: AnimeFilter, showAdult: Boolean): Int? {
        return runCatching {
            browse(filter, page = 1, limit = 1, showAdult = showAdult, priority = RequestPriority.BACKGROUND).totalCount
        }.getOrNull()
    }

    suspend fun getTrending(
        limit: Int = 20,
        showAdult: Boolean = false,
        priority: RequestPriority = RequestPriority.USER,
        bypassDedupe: Boolean = false,
        maxRetries: Int = 1,
        failFastOn429: Boolean = false
    ): PageResult<Anime> {
        val raw = NetworkClient.getString(
            url = "${baseUrl()}/trending/anime?limit=$limit&$LIST_SPARSE_FIELDS",
            headers = headers,
            maxRetries = maxRetries,
            bypassDedupe = bypassDedupe,
            source = AnimeSource.KITSU,
            endpointLabel = "trending",
            priority = priority,
            failFastOn429 = failFastOn429
        )
        return withContext(Dispatchers.Default) {
            val parsed = parseAnimeList(raw, limit)
            val filtered = if (showAdult) parsed.items else parsed.items.filter { !it.resolvedIsAdult }
            parsed.copy(items = filtered, hasNextPage = false)
        }
    }

    suspend fun getDetailCore(id: String): Anime {
        val baseUrl = "${baseUrl()}/anime/$id?include=categories,genres,animeProductions.producer,streamingLinks,mappings"
        val raw = NetworkClient.getString(
            url = baseUrl,
            headers = headers,
            source = AnimeSource.KITSU,
            endpointLabel = "detail:$id:core"
        )
        return withContext(Dispatchers.Default) {
            val root = runCatching { JSONObject(raw) }.getOrElse {
                throw TerminalApiException(500, "ERR KT // MALFORMED JSON RESPONSE")
            }
            val data = root.optJSONObject("data")
                ?: throw TerminalApiException(404, "ERR 404 // ANIME NOT FOUND ON KITSU")
            val includedMap = buildIncludedMap(root.optJSONArray("included"))
            parseAnimeResource(data, includedMap, includeDeep = true)
        }
    }

    suspend fun getCharacters(id: String): List<AnimeCharacter> {
        val raw = NetworkClient.getString(
            url = "${baseUrl()}/anime/$id/castings?include=character&page[limit]=14",
            headers = headers,
            maxRetries = 1,
            source = AnimeSource.KITSU,
            endpointLabel = "detail:$id:castings"
        )
        return withContext(Dispatchers.Default) { parseCastings(raw) }
    }

    suspend fun getEpisodes(id: String): List<AnimeEpisode> {
        val raw = NetworkClient.getString(
            url = "${baseUrl()}/anime/$id/episodes?page[limit]=20&sort=number",
            headers = headers,
            maxRetries = 1,
            source = AnimeSource.KITSU,
            endpointLabel = "detail:$id:episodes"
        )
        return withContext(Dispatchers.Default) { parseEpisodes(raw) }
    }

    suspend fun findByMalId(malId: Int, priority: RequestPriority = RequestPriority.BACKGROUND): Anime? {
        return try {
            val url = "${baseUrl()}/mappings?filter[externalSite]=myanimelist/anime&filter[externalId]=$malId&include=item&$LIST_SPARSE_FIELDS"
            val raw = NetworkClient.getString(
                url = url,
                headers = headers,
                maxRetries = 1,
                source = AnimeSource.KITSU,
                endpointLabel = "mappings:mal:$malId",
                priority = priority
            )
            withContext(Dispatchers.Default) {
                val root = JSONObject(raw)
                val included = buildIncludedMap(root.optJSONArray("included"))
                val dataArr = root.optJSONArray("data") ?: return@withContext null
                if (dataArr.length() == 0) return@withContext null
                val itemRef = dataArr.optJSONObject(0)
                    ?.optJSONObject("relationships")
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

    suspend fun getFilterCatalog(showAdult: Boolean = false): List<FilterCatalogItem> {
        val updatedMap = categorySlugMap.toMutableMap()
        val items = mutableListOf<FilterCatalogItem>()
        for (offset in listOf(0, 40)) {
            runCatching {
                val raw = NetworkClient.getString(
                    url = "${baseUrl()}/categories?page[limit]=40&page[offset]=$offset&sort=-totalMediaCount",
                    headers = headers,
                    source = AnimeSource.KITSU,
                    endpointLabel = "categories:off$offset"
                )
                val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val attrs = arr.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                    val title = attrs.optString("title").trim()
                    val slug = attrs.optString("slug").trim()
                    val nsfw = attrs.optBoolean("nsfw", false)
                    if ((showAdult || !nsfw) && title.isNotBlank() && !title.equals("null", true)) {
                        if (slug.isNotBlank()) updatedMap[title.lowercase()] = slug
                        items.add(FilterCatalogItem(name = title, category = if (offset == 0) "Popular" else "Themes", slug = slug, isAdult = nsfw))
                    }
                }
            }
        }
        categorySlugMap = updatedMap
        return com.example.data.repository.StaticFilterCatalog.mergeWithStatic(items, showAdult)
    }

    suspend fun getGenres(): List<String> =
        getFilterCatalog(showAdult = false).filter { it.category == "GENRES" }.map { it.name }

    suspend fun getRandomPopular(showAdult: Boolean = false): Anime? {
        val page = Random.nextInt(1, 5)
        return browse(AnimeFilter(sort = SortOption.POPULARITY), page = page, limit = 20, showAdult = showAdult)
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
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val included = buildIncludedMap(root.optJSONArray("included"))
        val arr = root.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                runCatching {
                    val casting = arr.optJSONObject(i) ?: return@runCatching
                    val charRef = casting.optJSONObject("relationships")
                        ?.optJSONObject("character")
                        ?.optJSONObject("data") ?: return@runCatching
                    val charObj = included["characters:${charRef.optString("id")}"] ?: return@runCatching
                    val cAttr = charObj.optJSONObject("attributes") ?: return@runCatching
                    val name = cAttr.optString("name").cleanText() ?: return@runCatching
                    val imgObj = cAttr.optJSONObject("image")
                    val img = imgObj?.optString("medium")?.cleanText()
                        ?: imgObj?.optString("original")?.cleanText()
                    add(
                        AnimeCharacter(
                            name = name,
                            role = if (casting.optJSONObject("attributes")?.optBoolean("featured") == true) "MAIN" else "SUPPORTING",
                            imageUrl = img,
                            description = cAttr.optString("description").cleanText()
                        )
                    )
                }
            }
        }
    }

    private fun parseEpisodes(raw: String): List<AnimeEpisode> {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                runCatching {
                    val eAttr = arr.optJSONObject(i)?.optJSONObject("attributes")
                    add(
                        AnimeEpisode(
                            number = eAttr?.optInt("number", i + 1) ?: (i + 1),
                            title = eAttr?.optString("canonicalTitle")?.cleanText(),
                            airDate = eAttr?.optString("airdate")?.cleanText()
                        )
                    )
                }
            }
        }.sortedBy { it.number }
    }

    internal fun parseAnimeList(raw: String, limit: Int): PageResult<Anime> {
        val root = runCatching { JSONObject(raw) }.getOrElse {
            throw TerminalApiException(500, "ERR KT // MALFORMED JSON RESPONSE")
        }
        val included = buildIncludedMap(root.optJSONArray("included"))
        val arr = root.optJSONArray("data") ?: JSONArray()
        val total = root.optJSONObject("meta")?.let { meta ->
            if (!meta.isNull("count")) meta.optInt("count") else null
        }
        var parsed = 0
        var dropped = 0
        val list = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj == null) {
                    dropped++
                    continue
                }
                val item = runCatching { parseAnimeResource(obj, included, includeDeep = false) }.onFailure {
                    HttpDebugLog.recordError("KT SKIP BAD ITEM #$i: ${it.message}")
                }.getOrNull()
                if (item == null) {
                    dropped++
                    continue
                }
                parsed++
                add(item)
            }
        }
        if (arr.length() > 0) {
            HttpDebugLog.recordRequest("KT", "parse:anime", 200, 1L, raw.length, cacheHit = true, note = "parsed $parsed / dropped $dropped")
            if (dropped * 2 > arr.length()) {
                throw TerminalApiException(500, "ERR KT // PAYLOAD SCHEMA DRIFT (dropped $dropped/${arr.length()})")
            }
        }
        val nextLink = root.optJSONObject("links")?.optString("next")
        val hasNext = !nextLink.isNullOrBlank() && nextLink != "null" && list.size >= limit
        val warning = if (dropped > 0 && arr.length() > 0) "KT dropped $dropped/${arr.length()} malformed items" else null
        return PageResult(list, hasNext, AnimeSource.KITSU, totalCount = total, dropWarning = warning)
    }

    private fun buildIncludedMap(arr: JSONArray?): Map<String, JSONObject> {
        if (arr == null) return emptyMap()
        val map = HashMap<String, JSONObject>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            map["${obj.optString("type")}:${obj.optString("id")}"] = obj
        }
        return map
    }

    private fun parseAnimeResource(
        res: JSONObject,
        included: Map<String, JSONObject>,
        includeDeep: Boolean
    ): Anime {
        val id = res.optString("id").cleanText() ?: error("Missing Kitsu id")
        val attr = res.optJSONObject("attributes") ?: error("Missing Kitsu attributes")
        val titles = attr.optJSONObject("titles")
        val posterObj = attr.optJSONObject("posterImage")
        val coverObj = attr.optJSONObject("coverImage")

        val avgRatingStr = attr.optString("averageRating")
        val score = avgRatingStr.toDoubleOrNull()?.takeIf { !it.isNaN() && it > 0 }?.div(10.0)

        val rels = res.optJSONObject("relationships")
        val genres = mutableListOf<String>()
        val tags = mutableListOf<AnimeTag>()
        rels?.optJSONObject("categories")?.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val ref = arr.optJSONObject(i) ?: continue
                val cat = included["categories:${ref.optString("id")}"]
                val cAttr = cat?.optJSONObject("attributes")
                val title = cAttr?.optString("title")?.cleanText()
                if (!title.isNullOrBlank()) {
                    genres.add(title)
                    tags.add(AnimeTag(name = title, category = "Category", rank = 80, isMediaSpoiler = cAttr.optBoolean("nsfw", false)))
                }
            }
        }
        if (genres.isEmpty()) {
            rels?.optJSONObject("genres")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val ref = arr.optJSONObject(i) ?: continue
                    val g = included["genres:${ref.optString("id")}"]
                    val name = g?.optJSONObject("attributes")?.optString("name")?.cleanText()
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
                    val idStr = arr.optJSONObject(i)?.optString("id") ?: continue
                    val prod = included["animeProductions:$idStr"]
                    val producerRef = prod?.optJSONObject("relationships")?.optJSONObject("producer")?.optJSONObject("data")
                    val producer = producerRef?.let { included["producers:${it.optString("id")}"] }
                    val name = producer?.optJSONObject("attributes")?.optString("name")?.cleanText()
                    if (!name.isNullOrBlank()) studios.add(name)
                }
            }

            rels.optJSONObject("streamingLinks")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val idStr = arr.optJSONObject(i)?.optString("id") ?: continue
                    val linkObj = included["streamingLinks:$idStr"]
                    val url = linkObj?.optJSONObject("attributes")?.optString("url")?.cleanText()
                    if (!url.isNullOrBlank()) {
                        val host = runCatching { java.net.URI(url).host?.removePrefix("www.") ?: "STREAM" }.getOrDefault("STREAM")
                        links.add(ExternalLinkItem(host.uppercase(), url))
                    }
                }
            }

            rels.optJSONObject("mappings")?.optJSONArray("data")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val idStr = arr.optJSONObject(i)?.optString("id") ?: continue
                    val mObj = included["mappings:$idStr"]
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

        val ytId = attr.optString("youtubeVideoId").cleanText()
        val statusNormalized = when (attr.optString("status")) {
            "current" -> "AIRING"
            "finished" -> "FINISHED"
            "upcoming", "tba" -> "UPCOMING"
            else -> attr.optString("status").uppercase().takeIf { it.isNotBlank() && it != "NULL" }
        }
        val startDate = attr.optString("startDate").cleanText()
        val year = startDate?.take(4)?.toIntOrNull()

        val pSmall = posterObj?.optString("small")?.cleanText().orEmpty()
            .ifBlank { posterObj?.optString("tiny")?.cleanText().orEmpty() }
        val pMed = posterObj?.optString("medium")?.cleanText().orEmpty().ifBlank { pSmall }
        val pLarge = posterObj?.optString("large")?.cleanText().orEmpty()
            .ifBlank { posterObj?.optString("original")?.cleanText().orEmpty() }
            .ifBlank { pMed }

        val ageRating = attr.optString("ageRating").cleanText()
        val nsfwFlag = attr.optBoolean("nsfw", false)
        val isAdult = nsfwFlag ||
            ageRating.equals("R18", ignoreCase = true) ||
            genres.any { it.equals("Hentai", true) || it.equals("Erotica", true) }

        return Anime(
            uid = "kitsu:$id",
            source = AnimeSource.KITSU,
            id = id,
            malId = malId,
            anilistId = anilistId,
            kitsuId = id,
            title = AnimeTitle(
                romaji = titles?.optString("en_jp")?.cleanText()
                    ?: attr.optString("canonicalTitle").cleanText(),
                english = titles?.optString("en")?.cleanText(),
                native = titles?.optString("ja_jp")?.cleanText()
            ),
            poster = AnimePoster(
                small = pSmall,
                medium = pMed,
                large = pLarge
            ),
            banner = coverObj?.optString("large")?.cleanText()
                ?: coverObj?.optString("original")?.cleanText(),
            synopsis = attr.optString("synopsis").cleanText(),
            score = score,
            rank = if (attr.isNull("ratingRank")) null else attr.optInt("ratingRank").takeIf { it > 0 },
            popularity = if (attr.isNull("popularityRank")) null else attr.optInt("popularityRank").takeIf { it > 0 },
            popularityRank = if (attr.isNull("popularityRank")) null else attr.optInt("popularityRank").takeIf { it > 0 },
            membersCount = if (attr.isNull("userCount")) null else attr.optInt("userCount").takeIf { it > 0 },
            favorites = if (attr.isNull("favoritesCount")) null else attr.optInt("favoritesCount"),
            format = attr.optString("subtype").uppercase().takeIf { it.isNotBlank() && it != "NULL" },
            status = statusNormalized,
            episodes = if (attr.isNull("episodeCount")) null else attr.optInt("episodeCount").takeIf { it > 0 },
            durationMin = if (attr.isNull("episodeLength")) null else attr.optInt("episodeLength").takeIf { it > 0 },
            year = year,
            startDate = startDate,
            endDate = attr.optString("endDate").cleanText(),
            ageRating = ageRating,
            isAdult = isAdult,
            genres = genres.distinct(),
            tags = tags.distinctBy { it.name },
            studios = studios.distinct(),
            trailerUrl = ytId?.let { "https://www.youtube.com/watch?v=$it" },
            externalLinks = links
        )
    }

    private fun String?.cleanText(): String? =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
}
