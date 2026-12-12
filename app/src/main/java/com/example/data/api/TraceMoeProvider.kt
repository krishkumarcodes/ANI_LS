package com.example.data.api

import com.example.data.model.TraceMoeMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object TraceMoeProvider {
    private const val ENDPOINT = "${ProviderRegistry.DEFAULT_TRACEMOE_BASE}/search?anilistInfo"

    suspend fun identifyImage(
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg",
        showAdult: Boolean = false
    ): List<TraceMoeMatch> {
        val raw = NetworkClient.postMultipartImage(
            url = ENDPOINT,
            imageBytes = imageBytes,
            mimeType = mimeType,
            providerTag = "TM",
            endpointLabel = "search:screenshot"
        )
        return withContext(Dispatchers.Default) {
            parseMatchesRaw(raw, showAdult)
        }
    }

    internal fun parseMatchesRaw(raw: String, showAdult: Boolean): List<TraceMoeMatch> {
        val root = runCatching { JSONObject(raw) }.getOrElse {
            throw TerminalApiException(500, "ERR TM // MALFORMED JSON RESPONSE")
        }
        val errMsg = root.optString("error").trim()
        if (errMsg.isNotBlank() && errMsg != "null") {
            throw TerminalApiException(400, "ERR TM // ${errMsg.take(56)}")
        }
        val arr = root.optJSONArray("result") ?: JSONArray()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val alObj = item.optJSONObject("anilist")
                val anilistId = when {
                    alObj != null -> alObj.optInt("id", -1)
                    else -> item.optInt("anilist", -1)
                }
                if (anilistId <= 0) continue
                val isAdult = alObj?.optBoolean("isAdult", false) == true
                if (!showAdult && isAdult) continue

                val malId = alObj?.optInt("idMal", -1)?.takeIf { it > 0 }
                val titleObj = alObj?.optJSONObject("title")
                val title = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: item.optString("filename").takeIf { it.isNotBlank() }
                    ?: "AniList #$anilistId"
                val ep = if (item.isNull("episode")) null else item.optInt("episode", -1).takeIf { it > 0 }
                val fromSec = item.optDouble("from", 0.0).takeIf { !it.isNaN() } ?: 0.0
                val sim = item.optDouble("similarity", 0.0).takeIf { !it.isNaN() } ?: 0.0
                val img = item.optString("image").takeIf { it.isNotBlank() && it != "null" }

                add(
                    TraceMoeMatch(
                        anilistId = anilistId,
                        malId = malId,
                        title = title,
                        episode = ep,
                        fromSeconds = fromSec,
                        similarity = sim,
                        previewImageUrl = img,
                        isAdult = isAdult
                    )
                )
            }
        }.sortedByDescending { it.similarity }.take(3)
    }
}
