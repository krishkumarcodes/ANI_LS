package com.example.data.repository

import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeEpisode
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeRecommendation
import com.example.data.model.AnimeRelation
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeStaffMember
import com.example.data.model.AnimeTitle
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
        if (a.score != null) put("score", a.score)
        if (a.scoreCount != null) put("scoreCount", a.scoreCount)
        if (a.rank != null) put("rank", a.rank)
        if (a.popularity != null) put("popularity", a.popularity)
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
        put("genres", JSONArray(a.genres))
        put("studios", JSONArray(a.studios))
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
                    if (it.score != null) put("score", it.score)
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
    }

    fun jsonToAnime(o: JSONObject): Anime {
        val tObj = o.optJSONObject("title")
        val pObj = o.optJSONObject("poster")
        val neObj = o.optJSONObject("nextEpisode")
        val src = AnimeSource.entries.firstOrNull { it.name == o.optString("source") } ?: AnimeSource.ANILIST
        return Anime(
            uid = o.getString("uid"),
            source = src,
            id = o.getString("id"),
            malId = if (o.has("malId")) o.getInt("malId") else null,
            anilistId = if (o.has("anilistId")) o.getInt("anilistId") else null,
            kitsuId = o.optString("kitsuId").takeIf { it.isNotBlank() },
            title = AnimeTitle(
                romaji = tObj?.optString("romaji")?.takeIf { it.isNotBlank() },
                english = tObj?.optString("english")?.takeIf { it.isNotBlank() },
                native = tObj?.optString("native")?.takeIf { it.isNotBlank() }
            ),
            poster = AnimePoster(
                small = pObj?.optString("small").orEmpty(),
                medium = pObj?.optString("medium").orEmpty(),
                large = pObj?.optString("large").orEmpty(),
                color = pObj?.optString("color")?.takeIf { it.isNotBlank() }
            ),
            banner = o.optString("banner").takeIf { it.isNotBlank() },
            synopsis = o.optString("synopsis").takeIf { it.isNotBlank() },
            score = if (o.has("score")) o.getDouble("score") else null,
            scoreCount = if (o.has("scoreCount")) o.getInt("scoreCount") else null,
            rank = if (o.has("rank")) o.getInt("rank") else null,
            popularity = if (o.has("popularity")) o.getInt("popularity") else null,
            favorites = if (o.has("favorites")) o.getInt("favorites") else null,
            format = o.optString("format").takeIf { it.isNotBlank() },
            status = o.optString("status").takeIf { it.isNotBlank() },
            episodes = if (o.has("episodes")) o.getInt("episodes") else null,
            durationMin = if (o.has("durationMin")) o.getInt("durationMin") else null,
            season = o.optString("season").takeIf { it.isNotBlank() },
            year = if (o.has("year")) o.getInt("year") else null,
            startDate = o.optString("startDate").takeIf { it.isNotBlank() },
            endDate = o.optString("endDate").takeIf { it.isNotBlank() },
            ageRating = o.optString("ageRating").takeIf { it.isNotBlank() },
            genres = jsonStringList(o.optJSONArray("genres")),
            studios = jsonStringList(o.optJSONArray("studios")),
            nextEpisode = neObj?.let { NextEpisodeInfo(it.getInt("episode"), it.getLong("airingAtSeconds")) },
            trailerUrl = o.optString("trailerUrl").takeIf { it.isNotBlank() },
            externalLinks = o.optJSONArray("externalLinks")?.let { arr ->
                List(arr.length()) {
                    val x = arr.getJSONObject(it)
                    ExternalLinkItem(x.optString("site"), x.optString("url"))
                }
            }.orEmpty(),
            characters = o.optJSONArray("characters")?.let { arr ->
                List(arr.length()) {
                    val x = arr.getJSONObject(it)
                    AnimeCharacter(
                        name = x.optString("name"),
                        role = x.optString("role"),
                        imageUrl = x.optString("imageUrl").takeIf { s -> s.isNotBlank() },
                        voiceActorName = x.optString("voiceActorName").takeIf { s -> s.isNotBlank() },
                        voiceActorImageUrl = x.optString("voiceActorImageUrl").takeIf { s -> s.isNotBlank() }
                    )
                }
            }.orEmpty(),
            relations = o.optJSONArray("relations")?.let { arr ->
                List(arr.length()) {
                    val x = arr.getJSONObject(it)
                    AnimeRelation(
                        relationType = x.optString("relationType"),
                        id = x.optString("id"),
                        source = AnimeSource.entries.firstOrNull { s -> s.name == x.optString("source") } ?: AnimeSource.ANILIST,
                        title = x.optString("title"),
                        coverUrl = x.optString("coverUrl").takeIf { s -> s.isNotBlank() },
                        format = x.optString("format").takeIf { s -> s.isNotBlank() }
                    )
                }
            }.orEmpty(),
            recommendations = o.optJSONArray("recommendations")?.let { arr ->
                List(arr.length()) {
                    val x = arr.getJSONObject(it)
                    AnimeRecommendation(
                        id = x.optString("id"),
                        source = AnimeSource.entries.firstOrNull { s -> s.name == x.optString("source") } ?: AnimeSource.ANILIST,
                        title = x.optString("title"),
                        coverUrl = x.optString("coverUrl").takeIf { s -> s.isNotBlank() },
                        score = if (x.has("score")) x.getDouble("score") else null
                    )
                }
            }.orEmpty(),
            staff = o.optJSONArray("staff")?.let { arr ->
                List(arr.length()) {
                    val x = arr.getJSONObject(it)
                    AnimeStaffMember(x.optString("name"), x.optString("role"))
                }
            }.orEmpty(),
            episodeList = o.optJSONArray("episodeList")?.let { arr ->
                List(arr.length()) {
                    val x = arr.getJSONObject(it)
                    AnimeEpisode(
                        number = x.optInt("number"),
                        title = x.optString("title").takeIf { s -> s.isNotBlank() },
                        airDate = x.optString("airDate").takeIf { s -> s.isNotBlank() }
                    )
                }
            }.orEmpty(),
            pictures = jsonStringList(o.optJSONArray("pictures"))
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
        val list = List(arr.length()) { jsonToAnime(arr.getJSONObject(it)) }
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
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            AiringScheduleItem(
                anime = jsonToAnime(o.getJSONObject("anime")),
                episode = o.optInt("ep", 1),
                airingAtSeconds = o.optLong("at", 0L)
            )
        }
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
    }
}
