package com.example.data.api

import com.example.data.model.AnimeThemes
import com.example.data.model.ThemeSongItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

object AnimeThemesProvider {
    private const val BASE = ProviderRegistry.DEFAULT_ANIMETHEMES_BASE

    suspend fun selfTest(): Pair<Boolean, String> {
        return try {
            val raw = NetworkClient.getString(
                url = "$BASE/anime?page[size]=3&include=images",
                headers = mapOf("Accept" to "application/json"),
                maxRetries = 0,
                bypassDedupe = true,
                providerTag = "AT",
                endpointLabel = "selftest:anime"
            )
            val arr = JSONObject(raw).optJSONArray("anime") ?: JSONArray()
            (arr.length() >= 1) to "items=${arr.length()}"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false to (e.message ?: "FAILED")
        }
    }

    /**
     * Fetches OP/ED themes lazily via AnimeThemes API (by title search, matching MAL/AniList resource when available).
     * Never auto-streams video; builds browser [OPEN] links to https://animethemes.moe/anime/<slug>.
     */
    suspend fun getThemes(
        titleQuery: String?,
        malId: Int? = null
    ): AnimeThemes? {
        val cleanTitle = titleQuery?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val encodedQ = URLEncoder.encode(cleanTitle, "UTF-8")
        val url = "$BASE/anime?q=$encodedQ&page[size]=5&include=animethemes.song.artists,resources"
        return try {
            val raw = NetworkClient.getString(
                url = url,
                headers = mapOf("Accept" to "application/json"),
                maxRetries = 1,
                providerTag = "AT",
                endpointLabel = "themes:q",
                priority = RequestPriority.BACKGROUND
            )
            withContext(Dispatchers.Default) {
                parseThemesResponse(raw, malId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseThemesResponse(raw: String, preferredMalId: Int? = null): AnimeThemes? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val animeArr = root.optJSONArray("anime") ?: return null
        if (animeArr.length() == 0) return null

        var chosen: JSONObject? = null
        if (preferredMalId != null) {
            for (i in 0 until animeArr.length()) {
                val cand = animeArr.optJSONObject(i) ?: continue
                val resources = cand.optJSONArray("resources")
                var matched = false
                if (resources != null) {
                    for (r in 0 until resources.length()) {
                        val res = resources.optJSONObject(r) ?: continue
                        val site = res.optString("site")
                        val extId = res.optInt("external_id", -1)
                        if (site.contains("MyAnimeList", ignoreCase = true) && extId == preferredMalId) {
                            matched = true
                            break
                        }
                    }
                }
                if (matched) {
                    chosen = cand
                    break
                }
            }
        }
        val target = chosen ?: animeArr.optJSONObject(0) ?: return null
        val slug = target.optString("slug").takeIf { it.isNotBlank() && it != "null" }
        val pageUrl = slug?.let { "https://animethemes.moe/anime/$it" }

        val themesArr = target.optJSONArray("animethemes") ?: return null
        val openings = mutableListOf<String>()
        val endings = mutableListOf<String>()
        val rich = mutableListOf<ThemeSongItem>()

        for (i in 0 until themesArr.length()) {
            val t = themesArr.optJSONObject(i) ?: continue
            val type = t.optString("type").uppercase() // OP or ED
            val seq = t.optInt("sequence", 1).coerceAtLeast(1)
            val themeSlug = t.optString("slug").takeIf { it.isNotBlank() } ?: "$type$seq"
            val song = t.optJSONObject("song")
            val songTitle = song?.optString("title")?.takeIf { it.isNotBlank() && it != "null" } ?: continue
            val artistsArr = song.optJSONArray("artists")
            val artistNames = buildList {
                if (artistsArr != null) {
                    for (a in 0 until artistsArr.length()) {
                        val name = artistsArr.optJSONObject(a)?.optString("name")?.trim()
                        if (!name.isNullOrBlank()) add(name)
                    }
                }
            }
            val artist = artistNames.joinToString(", ").takeIf { it.isNotBlank() }
            val slot = if (type == "ED") "ED$seq" else "OP$seq"
            val formatted = if (artist != null) "$slot \"$songTitle\" - $artist" else "$slot \"$songTitle\""
            val itemUrl = if (slug != null) "https://animethemes.moe/anime/$slug/$themeSlug" else pageUrl
            if (type == "ED") endings.add(formatted) else openings.add(formatted)
            rich.add(ThemeSongItem(slot = slot, title = songTitle, artist = artist, openUrl = itemUrl))
        }

        if (rich.isEmpty()) return null
        return AnimeThemes(
            openings = openings,
            endings = endings,
            richItems = rich,
            animeThemesSlug = slug
        )
    }
}
