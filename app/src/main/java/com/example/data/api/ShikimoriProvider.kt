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
import com.example.data.model.FilterCatalogItem
import com.example.data.model.PageResult
import com.example.data.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

object ShikimoriProvider {
    private fun baseUrl(): String = ProviderRegistry.baseUrl(AnimeSource.SHIKIMORI)
    private fun originUrl(): String = ProviderRegistry.hostOrigin(AnimeSource.SHIKIMORI)

    // Shared MAL/Shikimori genre IDs (fallback before /genres loads)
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
        "hentai" to 12,
        "historical" to 13,
        "horror" to 14,
        "kids" to 15,
        "martial arts" to 17,
        "mecha" to 18,
        "music" to 19,
        "parody" to 20,
        "samurai" to 21,
        "romance" to 22,
        "school" to 23,
        "sci-fi" to 24,
        "shoujo" to 25,
        "girls love" to 26,
        "shounen" to 27,
        "boys love" to 28,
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
        "erotica" to 49,
        "gore" to 58,
        "isekai" to 62,
        "mahou shoujo" to 66,
        "reincarnation" to 72,
        "time travel" to 78
    )

    @Volatile
    private var genreIdMap: Map<String, Int> = defaultGenreIdMap

    private suspend fun getRaw(
        pathAndQuery: String,
        endpointLabel: String,
        maxRetries: Int = 1,
        fastPing: Boolean = false,
        bypassDedupe: Boolean = false,
        priority: RequestPriority = RequestPriority.USER,
        failFastOn429: Boolean = false
    ): String = NetworkClient.getString(
        url = "${baseUrl()}$pathAndQuery",
        headers = mapOf("Accept" to "application/json"),
        maxRetries = maxRetries,
        fastPing = fastPing,
        bypassDedupe = bypassDedupe,
        source = AnimeSource.SHIKIMORI,
        endpointLabel = endpointLabel,
        priority = priority,
        failFastOn429 = failFastOn429
    )

    suspend fun ping(): Boolean {
        return try {
            val raw = getRaw(
                pathAndQuery = "/animes?limit=1&order=popularity&censored=true",
                endpointLabel = "ping:animes",
                maxRetries = 0,
                fastPing = true
            )
            JSONArray(raw).length() >= 0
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
        val params = mutableListOf(
            "page=$page",
            "limit=${limit.coerceIn(1, 50)}",
            "censored=${!showAdult}"
        )
        val combinedText = listOfNotNull(
            filter.query.trim().takeIf { it.isNotBlank() },
            filter.studio?.trim()?.takeIf { it.isNotBlank() }
        ).joinToString(" ")
        if (combinedText.isNotBlank()) {
            params.add("search=${URLEncoder.encode(combinedText, "UTF-8")}")
        }

        val order = when (filter.sort) {
            SortOption.TRENDING -> "popularity"
            SortOption.POPULARITY -> "popularity"
            SortOption.SCORE -> "ranked"
            SortOption.NEWEST -> "aired_on"
            SortOption.TITLE_AZ -> "name"
        }
        params.add("order=$order")

        filter.format?.let { fmt ->
            val kind = when (fmt.uppercase()) {
                "TV", "TV_SHORT" -> "tv"
                "MOVIE" -> "movie"
                "OVA" -> "ova"
                "ONA" -> "ona"
                "SPECIAL" -> "special"
                "MUSIC" -> "music"
                else -> fmt.lowercase()
            }
            params.add("kind=$kind")
        }

        filter.status?.let { st ->
            val mapped = when (st.uppercase()) {
                "AIRING", "RELEASING" -> "ongoing"
                "FINISHED" -> "released"
                "UPCOMING", "NOT_YET_RELEASED" -> "anons"
                else -> st.lowercase()
            }
            params.add("status=$mapped")
        }

        if (filter.year != null && filter.season != null) {
            params.add("season=${filter.season.lowercase()}_${filter.year}")
        } else if (filter.year != null) {
            params.add("season=${filter.year}")
        } else if (filter.yearFrom != null || filter.yearTo != null) {
            val from = filter.yearFrom ?: 1970
            val to = filter.yearTo ?: 2030
            params.add("season=${from}_${to}")
        }

        val tenths = filter.resolvedMinScoreTenths
        if (tenths > 0) {
            params.add("score=${(tenths / 10).coerceIn(1, 9)}")
        }

        val includeNames = (filter.genres + filter.tags).distinct()
        val excludeNames = (filter.excludedGenres + filter.excludedTags).distinct()
        val genreTokens = buildList {
            resolveGenreIds(includeNames).forEach { add(it.toString()) }
            resolveGenreIds(excludeNames).forEach { add("!$it") }
        }
        if (genreTokens.isNotEmpty()) {
            params.add("genre=${genreTokens.joinToString(",")}")
        }

        val label = if (combinedText.isNotBlank()) "animes:search:p$page" else "animes:$order:p$page"
        val raw = getRaw(
            pathAndQuery = "/animes?${params.joinToString("&")}",
            endpointLabel = label,
            maxRetries = maxRetries,
            bypassDedupe = bypassDedupe,
            priority = priority,
            failFastOn429 = failFastOn429
        )
        return withContext(Dispatchers.Default) {
            val parsed = parseAnimeListRaw(raw, originUrl(), limit, showAdult)
            if (parsed.dropWarning != null) {
                HttpDebugLog.recordError("SH WARNING: ${parsed.dropWarning}")
            }
            parsed
        }
    }

    suspend fun getDetailCore(id: Int, priority: RequestPriority = RequestPriority.USER): Anime {
        val raw = getRaw("/animes/$id", "animes:$id", priority = priority)
        return withContext(Dispatchers.Default) {
            val obj = runCatching { JSONObject(raw) }.getOrElse {
                throw TerminalApiException(500, "ERR SH // MALFORMED JSON RESPONSE")
            }
            parseAnimeDetail(obj, originUrl())
        }
    }

    suspend fun getRoles(id: Int): Pair<List<AnimeCharacter>, List<AnimeStaffMember>> {
        val raw = getRaw("/animes/$id/roles", "animes:$id:roles", maxRetries = 1)
        return withContext(Dispatchers.Default) { parseRolesRaw(raw, originUrl()) }
    }

    suspend fun getSimilarAndRelated(id: Int, showAdult: Boolean = false): Pair<List<AnimeRelation>, List<AnimeRecommendation>> {
        val rawRel = runCatching { getRaw("/animes/$id/related", "animes:$id:related", maxRetries = 1) }.getOrNull()
        val rawSim = runCatching { getRaw("/animes/$id/similar", "animes:$id:similar", maxRetries = 1) }.getOrNull()
        return withContext(Dispatchers.Default) {
            val relations = if (rawRel != null) parseRelatedRaw(rawRel, originUrl(), showAdult) else emptyList()
            val similar = if (rawSim != null) parseSimilarRaw(rawSim, originUrl(), showAdult) else emptyList()
            relations to similar
        }
    }

    suspend fun getCalendar(
        showAdult: Boolean = false,
        maxRetries: Int = 1,
        failFastOn429: Boolean = false
    ): List<AiringScheduleItem> {
        val raw = getRaw("/calendar", "calendar", maxRetries = maxRetries, failFastOn429 = failFastOn429)
        return withContext(Dispatchers.Default) {
            parseCalendarRaw(raw, originUrl(), showAdult)
        }
    }

    suspend fun getFilterCatalog(showAdult: Boolean = false): List<FilterCatalogItem> {
        val raw = getRaw("/genres", "genres", maxRetries = 0, priority = RequestPriority.BACKGROUND, failFastOn429 = true)
        return withContext(Dispatchers.Default) {
            val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
            val updated = defaultGenreIdMap.toMutableMap()
            val out = mutableListOf<FilterCatalogItem>()
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                if (!g.optString("kind").equals("anime", ignoreCase = true) && g.optString("entry_type").lowercase() != "anime") continue
                val id = g.optInt("id", -1)
                val name = g.optString("name").cleanText() ?: continue
                val adult = id == 12 || id == 49 || name.equals("Hentai", true) || name.equals("Erotica", true)
                if (!showAdult && adult) continue
                if (id > 0) updated[name.lowercase()] = id
                out.add(FilterCatalogItem(name = name, category = if (adult) "MATURE (18+)" else "GENRES", isAdult = adult))
            }
            genreIdMap = updated
            out.distinctBy { it.name.lowercase() }
        }
    }

    suspend fun getScoreQuick(malId: Int, priority: RequestPriority = RequestPriority.BACKGROUND): Double? {
        return try {
            val raw = getRaw("/animes/$malId", "score:$malId", maxRetries = 0, priority = priority)
            val obj = JSONObject(raw)
            obj.optString("score").toDoubleOrNull()?.takeIf { !it.isNaN() && it > 0.0 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getRandomPopular(showAdult: Boolean = false): Anime? {
        val page = Random.nextInt(1, 6)
        return browse(AnimeFilter(sort = SortOption.POPULARITY), page = page, limit = 20, showAdult = showAdult)
            .items.randomOrNull()
    }

    private suspend fun resolveGenreIds(names: List<String>): List<Int> {
        val currentMap = genreIdMap
        val mapped = names.mapNotNull { n ->
            val key = n.trim().lowercase()
            currentMap[key] ?: when (key) {
                "thriller" -> currentMap["suspense"]
                "science fiction" -> currentMap["sci-fi"]
                else -> null
            }
        }
        if (mapped.size == names.size) return mapped
        return try {
            getFilterCatalog(showAdult = true)
            names.mapNotNull { genreIdMap[it.trim().lowercase()] }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mapped
        }
    }

    internal fun parseAnimeListRaw(
        raw: String,
        origin: String,
        limit: Int,
        showAdult: Boolean
    ): PageResult<Anime> {
        val arr = runCatching { JSONArray(raw) }.getOrElse {
            throw TerminalApiException(500, "ERR SH // MALFORMED JSON RESPONSE")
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
                val item = runCatching { parseAnimeSummary(obj, origin) }.getOrNull()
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
        HttpDebugLog.recordRequest("SH", "parse:list", 200, 1L, raw.length, cacheHit = true, note = "parsed $parsed / dropped $dropped")
        if (arr.length() > 0 && dropped * 2 > arr.length()) {
            throw TerminalApiException(500, "ERR SH // PAYLOAD SCHEMA DRIFT (dropped $dropped/${arr.length()})")
        }
        val warning = if (dropped > 0 && arr.length() > 0) "SH dropped $dropped/${arr.length()} malformed items" else null
        return PageResult(
            items = list,
            hasNextPage = arr.length() >= limit,
            actualSource = AnimeSource.SHIKIMORI,
            dropWarning = warning
        )
    }

    internal fun parseAnimeSummary(a: JSONObject, origin: String): Anime {
        val id = a.optInt("id", -1)
        require(id > 0) { "Missing Shikimori id" }
        val img = a.optJSONObject("image")
        val preview = prefixOrigin(img?.optString("preview")?.cleanText(), origin)
        val x96 = prefixOrigin(img?.optString("x96")?.cleanText(), origin)
        val original = prefixOrigin(img?.optString("original")?.cleanText(), origin)
        val score = a.optString("score").cleanText()?.toDoubleOrNull()?.takeIf { !it.isNaN() && it > 0.0 }
        val romaji = a.optString("name").cleanText()
        val english = a.optJSONArray("english")?.optString(0)?.cleanText()
        val japanese = a.optJSONArray("japanese")?.optString(0)?.cleanText()
        require(romaji != null || english != null || japanese != null) { "Missing title" }

        val airedOn = a.optString("aired_on").cleanText()
        val releasedOn = a.optString("released_on").cleanText()
        val year = airedOn?.take(4)?.toIntOrNull() ?: releasedOn?.take(4)?.toIntOrNull()

        val rating = a.optString("rating").cleanText()
        val isRx = rating.equals("rx", ignoreCase = true)

        return Anime(
            uid = "shikimori:$id",
            source = AnimeSource.SHIKIMORI,
            id = id.toString(),
            malId = id,
            title = AnimeTitle(
                romaji = romaji,
                english = english,
                native = japanese
            ),
            poster = AnimePoster(
                small = x96.ifBlank { preview },
                medium = preview.ifBlank { original },
                large = original.ifBlank { preview }
            ),
            score = score,
            format = normalizeKind(a.optString("kind").cleanText()),
            status = normalizeStatus(a.optString("status").cleanText()),
            episodes = a.optInt("episodes", 0).takeIf { it > 0 }
                ?: a.optInt("episodes_aired", 0).takeIf { it > 0 },
            year = year,
            startDate = airedOn,
            endDate = releasedOn,
            ageRating = rating?.uppercase(),
            isAdult = isRx
        )
    }

    internal fun parseAnimeDetail(a: JSONObject, origin: String): Anime {
        val base = parseAnimeSummary(a, origin)
        val genresArr = a.optJSONArray("genres") ?: JSONArray()
        val genres = buildList {
            for (i in 0 until genresArr.length()) {
                val n = genresArr.optJSONObject(i)?.optString("name")?.cleanText()
                if (!n.isNullOrBlank()) add(n)
            }
        }
        val studiosArr = a.optJSONArray("studios") ?: JSONArray()
        val studios = buildList {
            for (i in 0 until studiosArr.length()) {
                val n = studiosArr.optJSONObject(i)?.optString("name")?.cleanText()
                if (!n.isNullOrBlank()) add(n)
            }
        }
        val synArr = a.optJSONArray("synonyms") ?: JSONArray()
        val synonyms = List(synArr.length()) { synArr.optString(it) }
            .filter { it.isNotBlank() && !it.equals("null", true) }
            .take(4)

        val rawDesc = a.optString("description").cleanText()
            ?: cleanHtml(a.optString("description_html").cleanText())

        val adultFlag = base.isAdult ||
            genres.any { it.equals("Hentai", true) || it.equals("Erotica", true) }

        val duration = a.optInt("duration", 0).takeIf { it > 0 }
        val nextAtRaw = a.optString("next_episode_at").cleanText()
        val nextEpSec = parseIsoToEpochSec(nextAtRaw)
        val nextEpisode = if (nextEpSec != null && nextEpSec > System.currentTimeMillis() / 1000L) {
            val epNum = (a.optInt("episodes_aired", 0) + 1).coerceAtLeast(1)
            com.example.data.model.NextEpisodeInfo(epNum, nextEpSec)
        } else null

        val screenshotsArr = a.optJSONArray("screenshots") ?: JSONArray()
        val pics = buildList {
            for (i in 0 until minOf(screenshotsArr.length(), 8)) {
                val p = screenshotsArr.optJSONObject(i)?.optString("original")?.cleanText()
                if (!p.isNullOrBlank()) add(prefixOrigin(p, origin))
            }
        }

        return base.copy(
            synopsis = rawDesc,
            durationMin = duration,
            genres = genres.distinct(),
            studios = studios.distinct(),
            synonyms = synonyms,
            isAdult = adultFlag,
            nextEpisode = nextEpisode,
            pictures = pics
        )
    }

    internal fun parseRolesRaw(raw: String, origin: String): Pair<List<AnimeCharacter>, List<AnimeStaffMember>> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList<AnimeCharacter>() to emptyList()
        val chars = mutableListOf<AnimeCharacter>()
        val staff = mutableListOf<AnimeStaffMember>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rolesArr = item.optJSONArray("roles") ?: JSONArray()
            val roleLabel = List(rolesArr.length()) { rolesArr.optString(it) }
                .filter { it.isNotBlank() }
                .joinToString(", ")
                .ifBlank { "SUPPORTING" }
            val charObj = item.optJSONObject("character")
            val personObj = item.optJSONObject("person")
            if (charObj != null) {
                val cName = charObj.optString("name").cleanText() ?: continue
                val cImg = prefixOrigin(charObj.optJSONObject("image")?.optString("preview")?.cleanText(), origin)
                    .ifBlank { prefixOrigin(charObj.optJSONObject("image")?.optString("original")?.cleanText(), origin) }
                chars.add(
                    AnimeCharacter(
                        name = cName,
                        role = roleLabel.uppercase(),
                        imageUrl = cImg.ifBlank { null }
                    )
                )
            } else if (personObj != null) {
                val pName = personObj.optString("name").cleanText() ?: continue
                staff.add(AnimeStaffMember(name = pName, role = roleLabel))
            }
        }
        return chars.take(20) to staff.take(12)
    }

    internal fun parseRelatedRaw(raw: String, origin: String, showAdult: Boolean): List<AnimeRelation> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val animeObj = entry.optJSONObject("anime") ?: continue
                val parsed = runCatching { parseAnimeSummary(animeObj, origin) }.getOrNull() ?: continue
                if (!showAdult && parsed.resolvedIsAdult) continue
                add(
                    AnimeRelation(
                        relationType = entry.optString("relation").cleanText() ?: "Related",
                        id = parsed.id,
                        source = AnimeSource.SHIKIMORI,
                        title = parsed.title.romaji ?: parsed.title.english ?: "Untitled",
                        coverUrl = parsed.poster.card.ifBlank { null },
                        format = parsed.format,
                        isAdult = parsed.resolvedIsAdult
                    )
                )
            }
        }
    }

    internal fun parseSimilarRaw(raw: String, origin: String, showAdult: Boolean): List<AnimeRecommendation> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val parsed = runCatching { parseAnimeSummary(obj, origin) }.getOrNull() ?: continue
                if (!showAdult && parsed.resolvedIsAdult) continue
                add(
                    AnimeRecommendation(
                        id = parsed.id,
                        source = AnimeSource.SHIKIMORI,
                        title = parsed.title.romaji ?: parsed.title.english ?: "Untitled",
                        coverUrl = parsed.poster.card.ifBlank { null },
                        score = parsed.score,
                        isAdult = parsed.resolvedIsAdult
                    )
                )
            }
        }
    }

    internal fun parseCalendarRaw(raw: String, origin: String, showAdult: Boolean): List<AiringScheduleItem> {
        val arr = runCatching { JSONArray(raw) }.getOrElse {
            throw TerminalApiException(500, "ERR SH // MALFORMED CALENDAR JSON")
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val animeObj = item.optJSONObject("anime") ?: continue
                val anime = runCatching { parseAnimeSummary(animeObj, origin) }.getOrNull() ?: continue
                if (!showAdult && anime.resolvedIsAdult) continue
                val ep = item.optInt("next_episode", 1).coerceAtLeast(1)
                val sec = parseIsoToEpochSec(item.optString("next_episode_at").cleanText())
                    ?: (System.currentTimeMillis() / 1000L)
                add(AiringScheduleItem(anime = anime, episode = ep, airingAtSeconds = sec))
            }
        }
    }

    private fun prefixOrigin(path: String?, origin: String): String {
        val clean = path?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: return ""
        return when {
            clean.startsWith("http://") || clean.startsWith("https://") -> clean
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("/") -> "$origin$clean"
            else -> "$origin/$clean"
        }
    }

    private fun normalizeKind(raw: String?): String? = when (raw?.lowercase()) {
        "tv" -> "TV"
        "tv_13", "tv_24", "tv_48" -> "TV"
        "movie" -> "MOVIE"
        "ova" -> "OVA"
        "ona" -> "ONA"
        "special", "tv_special" -> "SPECIAL"
        "music" -> "MUSIC"
        else -> raw?.uppercase()
    }

    private fun normalizeStatus(raw: String?): String? = when (raw?.lowercase()) {
        "anons" -> "UPCOMING"
        "ongoing" -> "AIRING"
        "released" -> "FINISHED"
        else -> raw?.uppercase()
    }

    private fun parseIsoToEpochSec(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time?.div(1000L)
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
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

    private fun String?.cleanText(): String? =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
}
