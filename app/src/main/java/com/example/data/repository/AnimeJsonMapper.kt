package com.example.data.repository

import com.example.data.api.HttpDebugLog
import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeEpisode
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeRankingItem
import com.example.data.model.AnimeRecommendation
import com.example.data.model.AnimeRelation
import com.example.data.model.AnimeScoreBin
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeStaffMember
import com.example.data.model.AnimeStatusDist
import com.example.data.model.AnimeTag
import com.example.data.model.AnimeThemes
import com.example.data.model.AnimeTitle
import com.example.data.model.CrossSourceScores
import com.example.data.model.ExternalLinkItem
import com.example.data.model.NextEpisodeInfo
import org.json.JSONArray
import org.json.JSONObject

object AnimeJsonMapper {
    fun animeToJson(a: Anime): JSONObject = JSONObject().apply {
        put("uid", a.uid)
        put("source", a.source.name)
        put("id", a.id)
        if (a.malId != null) put("malId", a.malId)
        if (a.anilistId != null) put("anilistId", a.anilistId)
        if (a.kitsuId != null) put("kitsuId", a.kitsuId)
        put("title", JSONObject().apply {
            if (a.title.romaji != null) put("romaji", a.title.romaji)
            if (a.title.english != null) put("english", a.title.english)
            if (a.title.native != null) put("native", a.title.native)
        })
        put("poster", JSONObject().apply {
            put("small", a.poster.small)
            put("medium", a.poster.medium)
            put("large", a.poster.large)
            if (a.poster.color != null) put("color", a.poster.color)
        })
        if (a.banner != null) put("banner", a.banner)
        if (a.synopsis != null) put("synopsis", a.synopsis)
        if (a.score != null && !a.score.isNaN()) put("score", a.score)
        if (a.scoreCount != null) put("scoreCount", a.scoreCount)
        if (a.rank != null) put("rank", a.rank)
        if (a.popularity != null) put("popularity", a.popularity)
        if (a.popularityRank != null) put("popularityRank", a.popularityRank)
        if (a.membersCount != null) put("membersCount", a.membersCount)
        if (a.favorites != null) put("favorites", a.favorites)
        if (a.format != null) put("format", a.format)
        if (a.status != null) put("status", a.status)
        if (a.episodes != null) put("episodes", a.episodes)
        if (a.durationMin != null) put("durationMin", a.durationMin)
        if (a.season != null) put("season", a.season)
        if (a.year != null) put("year", a.year)
        if (a.startDate != null) put("startDate", a.startDate)
        if (a.endDate != null) put("endDate", a.endDate)
        if (a.ageRating != null) put("ageRating", a.ageRating)
        put("isAdult", a.isAdult)
        if (a.sourceMaterial != null) put("sourceMaterial", a.sourceMaterial)
        if (a.countryOfOrigin != null) put("countryOfOrigin", a.countryOfOrigin)
        put("synonyms", JSONArray(a.synonyms))
        put("licensedBy", JSONArray(a.licensedBy))
        put("genres", JSONArray(a.genres))
        put("tags", JSONArray().apply {
            a.tags.forEach {
                put(JSONObject().put("name", it.name).put("category", it.category).put("rank", it.rank).put("spoiler", it.isMediaSpoiler))
            }
        })
        put("studios", JSONArray(a.studios))
        put("producers", JSONArray(a.producers))
        if (a.nextEpisode != null) {
            put("nextEpisode", JSONObject().apply {
                put("episode", a.nextEpisode.episode)
                put("airingAtSeconds", a.nextEpisode.airingAtSeconds)
            })
        }
        if (a.trailerUrl != null) put("trailerUrl", a.trailerUrl)
        put("externalLinks", JSONArray().apply {
            a.externalLinks.forEach {
                put(JSONObject().put("site", it.site).put("url", it.url))
            }
        })
        put("characters", JSONArray().apply {
            a.characters.forEach {
                put(JSONObject().apply {
                    put("name", it.name)
                    put("role", it.role)
                    if (it.imageUrl != null) put("imageUrl", it.imageUrl)
                    if (it.description != null) put("description", it.description)
                    if (it.voiceActorName != null) put("voiceActorName", it.voiceActorName)
                    if (it.voiceActorImageUrl != null) put("voiceActorImageUrl", it.voiceActorImageUrl)
                })
            }
        })
        put("relations", JSONArray().apply {
            a.relations.forEach {
                put(JSONObject().apply {
                    put("relationType", it.relationType)
                    put("id", it.id)
                    put("source", it.source.name)
                    put("title", it.title)
                    if (it.coverUrl != null) put("coverUrl", it.coverUrl)
                    if (it.format != null) put("format", it.format)
                })
            }
        })
        put("recommendations", JSONArray().apply {
            a.recommendations.forEach {
                put(JSONObject().apply {
                    put("id", it.id)
                    put("source", it.source.name)
                    put("title", it.title)
                    if (it.coverUrl != null) put("coverUrl", it.coverUrl)
                    if (it.score != null && !it.score.isNaN()) put("score", it.score)
                })
            }
        })
        put("staff", JSONArray().apply {
            a.staff.forEach {
                put(JSONObject().put("name", it.name).put("role", it.role))
            }
        })
        put("episodeList", JSONArray().apply {
            a.episodeList.forEach {
                put(JSONObject().apply {
                    put("number", it.number)
                    if (it.title != null) put("title", it.title)
                    if (it.airDate != null) put("airDate", it.airDate)
                })
            }
        })
        put("pictures", JSONArray(a.pictures))
        put("scoreDistribution", JSONArray().apply {
            a.scoreDistribution.forEach { put(JSONObject().put("score", it.score).put("amount", it.amount)) }
        })
        put("statusDistribution", JSONArray().apply {
            a.statusDistribution.forEach { put(JSONObject().put("status", it.status).put("amount", it.amount)) }
        })
        put("rankings", JSONArray().apply {
            a.rankings.forEach { put(JSONObject().put("rank", it.rank).put("type", it.type).put("context", it.context)) }
        })
        if (a.themes != null) {
            put("themes", JSONObject().apply {
                put("openings", JSONArray(a.themes.openings))
                put("endings", JSONArray(a.themes.endings))
                if (a.themes.animeThemesSlug != null) put("slug", a.themes.animeThemesSlug)
                put("rich", JSONArray().apply {
                    a.themes.richItems.forEach { r ->
                        put(JSONObject().apply {
                            put("slot", r.slot)
                            put("title", r.title)
                            if (r.artist != null) put("artist", r.artist)
                            if (r.openUrl != null) put("url", r.openUrl)
                        })
                    }
                })
            })
        }
    }

    fun jsonToAnime(o: JSONObject): Anime {
        val tObj = o.optJSONObject("title")
        val pObj = o.optJSONObject("poster")
        val neObj = o.optJSONObject("nextEpisode")
        val src = AnimeSource.entries.firstOrNull { it.name == o.optString("source") } ?: AnimeSource.ANILIST
        val idStr = o.optString("id").ifBlank { "0" }
        val uidStr = o.optString("uid").ifBlank { "${src.name.lowercase()}:$idStr" }
        return Anime(
            uid = uidStr,
            source = src,
            id = idStr,
            malId = if (o.has("malId") && !o.isNull("malId")) o.optInt("malId").takeIf { it > 0 } else null,
            anilistId = if (o.has("anilistId") && !o.isNull("anilistId")) o.optInt("anilistId").takeIf { it > 0 } else null,
            kitsuId = o.optString("kitsuId").takeIf { it.isNotBlank() && it != "null" },
            title = AnimeTitle(
                romaji = tObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" },
                english = tObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" },
                native = tObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
            ),
            poster = AnimePoster(
                small = pObj?.optString("small").orEmpty(),
                medium = pObj?.optString("medium").orEmpty(),
                large = pObj?.optString("large").orEmpty(),
                color = pObj?.optString("color")?.takeIf { it.isNotBlank() && it != "null" }
            ),
            banner = o.optString("banner").takeIf { it.isNotBlank() && it != "null" },
            synopsis = o.optString("synopsis").takeIf { it.isNotBlank() && it != "null" },
            score = if (o.has("score") && !o.isNull("score")) o.optDouble("score", Double.NaN).takeIf { !it.isNaN() } else null,
            scoreCount = if (o.has("scoreCount") && !o.isNull("scoreCount")) o.optInt("scoreCount") else null,
            rank = if (o.has("rank") && !o.isNull("rank")) o.optInt("rank") else null,
            popularity = if (o.has("popularity") && !o.isNull("popularity")) o.optInt("popularity") else null,
            popularityRank = if (o.has("popularityRank") && !o.isNull("popularityRank")) o.optInt("popularityRank") else null,
            membersCount = if (o.has("membersCount") && !o.isNull("membersCount")) o.optInt("membersCount") else null,
            favorites = if (o.has("favorites") && !o.isNull("favorites")) o.optInt("favorites") else null,
            format = o.optString("format").takeIf { it.isNotBlank() && it != "null" },
            status = o.optString("status").takeIf { it.isNotBlank() && it != "null" },
            episodes = if (o.has("episodes") && !o.isNull("episodes")) o.optInt("episodes") else null,
            durationMin = if (o.has("durationMin") && !o.isNull("durationMin")) o.optInt("durationMin") else null,
            season = o.optString("season").takeIf { it.isNotBlank() && it != "null" },
            year = if (o.has("year") && !o.isNull("year")) o.optInt("year") else null,
            startDate = o.optString("startDate").takeIf { it.isNotBlank() && it != "null" },
            endDate = o.optString("endDate").takeIf { it.isNotBlank() && it != "null" },
            ageRating = o.optString("ageRating").takeIf { it.isNotBlank() && it != "null" },
            isAdult = o.optBoolean("isAdult", false),
            sourceMaterial = o.optString("sourceMaterial").takeIf { it.isNotBlank() && it != "null" },
            countryOfOrigin = o.optString("countryOfOrigin").takeIf { it.isNotBlank() && it != "null" },
            synonyms = jsonStringList(o.optJSONArray("synonyms")),
            licensedBy = jsonStringList(o.optJSONArray("licensedBy")),
            genres = jsonStringList(o.optJSONArray("genres")),
            tags = o.optJSONArray("tags")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeTag(
                        name = x?.optString("name").orEmpty(),
                        category = x?.optString("category").orEmpty(),
                        rank = x?.optInt("rank") ?: 0,
                        isMediaSpoiler = x?.optBoolean("spoiler") ?: false
                    )
                }.filter { it.name.isNotBlank() }
            }.orEmpty(),
            studios = jsonStringList(o.optJSONArray("studios")),
            producers = jsonStringList(o.optJSONArray("producers")),
            nextEpisode = neObj?.let { NextEpisodeInfo(it.optInt("episode"), it.optLong("airingAtSeconds")) },
            trailerUrl = o.optString("trailerUrl").takeIf { it.isNotBlank() && it != "null" },
            externalLinks = o.optJSONArray("externalLinks")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    ExternalLinkItem(x?.optString("site").orEmpty(), x?.optString("url").orEmpty())
                }.filter { it.url.isNotBlank() }
            }.orEmpty(),
            characters = o.optJSONArray("characters")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeCharacter(
                        name = x?.optString("name").orEmpty(),
                        role = x?.optString("role").orEmpty(),
                        imageUrl = x?.optString("imageUrl")?.takeIf { s -> s.isNotBlank() },
                        description = x?.optString("description")?.takeIf { s -> s.isNotBlank() },
                        voiceActorName = x?.optString("voiceActorName")?.takeIf { s -> s.isNotBlank() },
                        voiceActorImageUrl = x?.optString("voiceActorImageUrl")?.takeIf { s -> s.isNotBlank() }
                    )
                }.filter { it.name.isNotBlank() }
            }.orEmpty(),
            relations = o.optJSONArray("relations")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeRelation(
                        relationType = x?.optString("relationType").orEmpty(),
                        id = x?.optString("id").orEmpty(),
                        source = AnimeSource.entries.firstOrNull { s -> s.name == x?.optString("source") } ?: AnimeSource.ANILIST,
                        title = x?.optString("title").orEmpty(),
                        coverUrl = x?.optString("coverUrl")?.takeIf { s -> s.isNotBlank() },
                        format = x?.optString("format")?.takeIf { s -> s.isNotBlank() }
                    )
                }.filter { it.id.isNotBlank() }
            }.orEmpty(),
            recommendations = o.optJSONArray("recommendations")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeRecommendation(
                        id = x?.optString("id").orEmpty(),
                        source = AnimeSource.entries.firstOrNull { s -> s.name == x?.optString("source") } ?: AnimeSource.ANILIST,
                        title = x?.optString("title").orEmpty(),
                        coverUrl = x?.optString("coverUrl")?.takeIf { s -> s.isNotBlank() },
                        score = if (x?.has("score") == true && !x.isNull("score")) x.optDouble("score", Double.NaN).takeIf { d -> !d.isNaN() } else null
                    )
                }.filter { it.id.isNotBlank() }
            }.orEmpty(),
            staff = o.optJSONArray("staff")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeStaffMember(x?.optString("name").orEmpty(), x?.optString("role").orEmpty())
                }.filter { it.name.isNotBlank() }
            }.orEmpty(),
            episodeList = o.optJSONArray("episodeList")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeEpisode(
                        number = x?.optInt("number") ?: (it + 1),
                        title = x?.optString("title")?.takeIf { s -> s.isNotBlank() },
                        airDate = x?.optString("airDate")?.takeIf { s -> s.isNotBlank() }
                    )
                }
            }.orEmpty(),
            pictures = jsonStringList(o.optJSONArray("pictures")),
            scoreDistribution = o.optJSONArray("scoreDistribution")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeScoreBin(x?.optInt("score") ?: 0, x?.optInt("amount") ?: 0)
                }.filter { it.score > 0 }
            }.orEmpty(),
            statusDistribution = o.optJSONArray("statusDistribution")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeStatusDist(x?.optString("status").orEmpty(), x?.optInt("amount") ?: 0)
                }.filter { it.status.isNotBlank() }
            }.orEmpty(),
            rankings = o.optJSONArray("rankings")?.let { arr ->
                List(arr.length()) {
                    val x = arr.optJSONObject(it)
                    AnimeRankingItem(x?.optInt("rank") ?: 0, x?.optString("type").orEmpty(), x?.optString("context").orEmpty())
                }.filter { it.rank > 0 }
            }.orEmpty(),
            themes = o.optJSONObject("themes")?.let { th ->
                val richArr = th.optJSONArray("rich")
                val rich = if (richArr != null) {
                    List(richArr.length()) { idx ->
                        val ro = richArr.optJSONObject(idx)
                        com.example.data.model.ThemeSongItem(
                            slot = ro?.optString("slot").orEmpty(),
                            title = ro?.optString("title").orEmpty(),
                            artist = ro?.optString("artist")?.takeIf { it.isNotBlank() && it != "null" },
                            openUrl = ro?.optString("url")?.takeIf { it.isNotBlank() && it != "null" }
                        )
                    }.filter { it.title.isNotBlank() }
                } else emptyList()
                AnimeThemes(
                    openings = jsonStringList(th.optJSONArray("openings")),
                    endings = jsonStringList(th.optJSONArray("endings")),
                    richItems = rich,
                    animeThemesSlug = th.optString("slug").takeIf { it.isNotBlank() && it != "null" }
                )
            }
        )
    }

    fun listToJsonString(list: List<Anime>, hasNext: Boolean, source: AnimeSource): String {
        val arr = JSONArray()
        list.forEach { arr.put(animeToJson(it)) }
        return JSONObject()
            .put("hasNext", hasNext)
            .put("source", source.name)
            .put("items", arr)
            .toString()
    }

    fun jsonStringToList(raw: String): Triple<List<Anime>, Boolean, AnimeSource> {
        val o = JSONObject(raw)
        val hasNext = o.optBoolean("hasNext", false)
        val src = AnimeSource.entries.firstOrNull { it.name == o.optString("source") } ?: AnimeSource.ANILIST
        val arr = o.optJSONArray("items") ?: JSONArray()
        val list = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                runCatching {
                    val obj = arr.optJSONObject(i) ?: return@runCatching
                    add(jsonToAnime(obj))
                }.onFailure {
                    HttpDebugLog.recordError("CACHE SKIP CORRUPT LIST ITEM: ${it.message}")
                }
            }
        }
        return Triple(list, hasNext, src)
    }

    fun scheduleListToJson(list: List<AiringScheduleItem>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("ep", it.episode)
                    .put("at", it.airingAtSeconds)
                    .put("anime", animeToJson(it.anime))
            )
        }
        return arr.toString()
    }

    fun jsonToScheduleList(raw: String): List<AiringScheduleItem> {
        val arr = JSONArray(raw)
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.optJSONObject(i) ?: return@runCatching
                    val aObj = o.optJSONObject("anime") ?: return@runCatching
                    add(
                        AiringScheduleItem(
                            anime = jsonToAnime(aObj),
                            episode = o.optInt("ep", 1),
                            airingAtSeconds = o.optLong("at", 0L)
                        )
                    )
                }
            }
        }
    }

    fun crossScoresToJson(s: CrossSourceScores): String = JSONObject().apply {
        if (s.anilistScore != null) put("al", s.anilistScore)
        if (s.malScore != null) put("mal", s.malScore)
        if (s.kitsuScore != null) put("kt", s.kitsuScore)
        if (s.shikimoriScore != null) put("sh", s.shikimoriScore)
    }.toString()

    fun jsonToCrossScores(raw: String): CrossSourceScores {
        val o = JSONObject(raw)
        return CrossSourceScores(
            anilistScore = if (o.has("al")) o.optDouble("al", Double.NaN).takeIf { !it.isNaN() } else null,
            malScore = if (o.has("mal")) o.optDouble("mal", Double.NaN).takeIf { !it.isNaN() } else null,
            kitsuScore = if (o.has("kt")) o.optDouble("kt", Double.NaN).takeIf { !it.isNaN() } else null,
            shikimoriScore = if (o.has("sh")) o.optDouble("sh", Double.NaN).takeIf { !it.isNaN() } else null,
            loading = false,
            requested = true
        )
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() && it != "null" }
    }
}
