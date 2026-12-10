package com.example.data.repository

import com.example.data.api.HttpDebugLog
import com.example.data.local.LibraryDao
import com.example.data.local.RecentSearchDao
import com.example.data.local.RecentSearchEntity
import com.example.data.local.WatchActivityDao
import com.example.data.local.WatchActivityEntity
import com.example.data.local.toEntity
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LibraryRepository(
    private val libraryDao: LibraryDao,
    private val recentSearchDao: RecentSearchDao,
    private val watchActivityDao: WatchActivityDao
) {
    private val coalesceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activityFlushLock = Any()
    private var pendingActivityCount = 0
    private var activityFlushJob: Job? = null

    val entriesFlow: Flow<List<LibraryEntry>> = libraryDao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .catch { e ->
            HttpDebugLog.recordError("DB READ ERR: ${e.message ?: "library"}")
            emit(emptyList())
        }

    val recentSearchesFlow: Flow<List<String>> = recentSearchDao.observeRecent()
        .map { list -> list.map { it.query } }
        .catch { emit(emptyList()) }

    val activityHeatmapFlow: Flow<Map<String, Int>> = watchActivityDao.observeRecentActivity()
        .map { list -> list.associate { it.dateIso to it.count } }
        .catch { emit(emptyMap()) }

    fun observeEntry(uid: String): Flow<LibraryEntry?> =
        libraryDao.observeByUid(uid)
            .map { it?.toDomain() }
            .catch { emit(null) }

    suspend fun getEntry(uid: String): LibraryEntry? =
        runCatching { libraryDao.getByUid(uid)?.toDomain() }.getOrNull()

    suspend fun addOrUpdateStatus(anime: Anime, status: LibraryStatus): LibraryEntry? {
        val existing = getEntry(anime.uid)
        val now = System.currentTimeMillis()
        val today = todayIso()
        val newEntry = if (existing != null) {
            existing.copy(
                status = status,
                episodesWatched = if (status == LibraryStatus.COMPLETED && anime.episodes != null) {
                    anime.episodes
                } else existing.episodesWatched,
                startDate = if (status == LibraryStatus.WATCHING && existing.startDate.isBlank()) today else existing.startDate,
                finishDate = if (status == LibraryStatus.COMPLETED && existing.finishDate.isBlank()) today else existing.finishDate,
                updatedAt = now
            )
        } else {
            LibraryEntry(
                uid = anime.uid,
                source = anime.source,
                id = anime.id,
                malId = anime.malId,
                anilistId = anime.anilistId,
                kitsuId = anime.kitsuId,
                status = status,
                episodesWatched = if (status == LibraryStatus.COMPLETED && anime.episodes != null) anime.episodes else 0,
                userScore = 0,
                isFavorite = false,
                rewatchCount = 0,
                startDate = if (status == LibraryStatus.WATCHING || status == LibraryStatus.COMPLETED) today else "",
                finishDate = if (status == LibraryStatus.COMPLETED) today else "",
                notes = "",
                watchedEpisodes = emptySet(),
                updatedAt = now,
                titleRomaji = anime.title.romaji,
                titleEnglish = anime.title.english,
                titleNative = anime.title.native,
                posterSmall = anime.poster.small,
                posterMedium = anime.poster.medium,
                posterLarge = anime.poster.large,
                posterColor = anime.poster.color,
                format = anime.format,
                totalEpisodes = anime.episodes,
                durationMin = anime.durationMin,
                year = anime.year,
                season = anime.season,
                genres = anime.genres,
                studios = anime.studios,
                meanScore = anime.score
            )
        }
        safeUpsert(newEntry)
        scheduleCoalescedActivity()
        return existing
    }

    suspend fun upsertEntry(entry: LibraryEntry, recordWatchEvent: Boolean = true) {
        safeUpsert(entry.copy(updatedAt = System.currentTimeMillis()))
        if (recordWatchEvent) scheduleCoalescedActivity()
    }

    suspend fun restoreSnapshot(entry: LibraryEntry?) {
        if (entry != null) {
            safeUpsert(entry)
        }
    }

    /**
     * Increments/decrements watched episodes.
     * Moving +1 on a PLAN_TO_WATCH item automatically promotes it to WATCHING and sets startDate.
     */
    suspend fun incrementEpisode(uid: String, delta: Int): Pair<LibraryEntry?, LibraryEntry?> {
        val current = getEntry(uid) ?: return null to null
        val maxEp = current.totalEpisodes ?: Int.MAX_VALUE
        val nextEp = (current.episodesWatched + delta).coerceIn(0, maxEp)
        if (nextEp == current.episodesWatched) return current to current

        val today = todayIso()
        val promotedStatus = if (delta > 0 && current.status == LibraryStatus.PLAN_TO_WATCH) {
            LibraryStatus.WATCHING
        } else {
            current.status
        }
        val nextStart = if (promotedStatus == LibraryStatus.WATCHING && current.startDate.isBlank()) {
            today
        } else {
            current.startDate
        }
        val updated = current.copy(
            status = promotedStatus,
            startDate = nextStart,
            episodesWatched = nextEp,
            updatedAt = System.currentTimeMillis()
        )
        safeUpsert(updated)
        if (delta > 0) scheduleCoalescedActivity()
        return current to updated
    }

    suspend fun markEpisodesUpTo(uid: String, upToEpisode: Int): Pair<LibraryEntry?, LibraryEntry?> {
        val current = getEntry(uid) ?: return null to null
        val capped = upToEpisode.coerceIn(1, current.totalEpisodes ?: upToEpisode)
        val set = current.watchedEpisodes.toMutableSet()
        for (i in 1..capped) set.add(i)
        val today = todayIso()
        val promotedStatus = if (current.status == LibraryStatus.PLAN_TO_WATCH) LibraryStatus.WATCHING else current.status
        val nextStart = if (promotedStatus == LibraryStatus.WATCHING && current.startDate.isBlank()) today else current.startDate
        val updated = current.copy(
            status = promotedStatus,
            startDate = nextStart,
            watchedEpisodes = set,
            episodesWatched = maxOf(current.episodesWatched, capped).coerceIn(0, current.totalEpisodes ?: Int.MAX_VALUE),
            updatedAt = System.currentTimeMillis()
        )
        safeUpsert(updated)
        scheduleCoalescedActivity()
        return current to updated
    }

    suspend fun toggleEpisodeChecked(uid: String, episodeNum: Int): LibraryEntry? {
        val current = getEntry(uid) ?: return null
        val set = current.watchedEpisodes.toMutableSet()
        val added = set.add(episodeNum)
        if (!added) set.remove(episodeNum)
        val maxWatched = maxOf(set.size, set.maxOrNull() ?: 0)
        val today = todayIso()
        val promotedStatus = if (added && current.status == LibraryStatus.PLAN_TO_WATCH) LibraryStatus.WATCHING else current.status
        val nextStart = if (promotedStatus == LibraryStatus.WATCHING && current.startDate.isBlank()) today else current.startDate
        val updated = current.copy(
            status = promotedStatus,
            startDate = nextStart,
            watchedEpisodes = set,
            episodesWatched = maxWatched.coerceIn(0, current.totalEpisodes ?: Int.MAX_VALUE),
            updatedAt = System.currentTimeMillis()
        )
        safeUpsert(updated)
        if (added) scheduleCoalescedActivity()
        return updated
    }

    suspend fun toggleFavorite(anime: Anime): Boolean {
        val existing = getEntry(anime.uid)
        return if (existing != null) {
            val next = !existing.isFavorite
            safeUpsert(existing.copy(isFavorite = next, updatedAt = System.currentTimeMillis()))
            next
        } else {
            addOrUpdateStatus(anime, LibraryStatus.PLAN_TO_WATCH)
            val created = getEntry(anime.uid)
            if (created != null) {
                safeUpsert(created.copy(isFavorite = true))
            }
            true
        }
    }

    suspend fun toggleFavoriteByUid(uid: String): Boolean {
        val existing = getEntry(uid) ?: return false
        val next = !existing.isFavorite
        safeUpsert(existing.copy(isFavorite = next, updatedAt = System.currentTimeMillis()))
        return next
    }

    suspend fun removeEntry(uid: String): LibraryEntry? {
        val existing = getEntry(uid)
        runCatching { libraryDao.deleteByUid(uid) }
            .onFailure { HttpDebugLog.recordError("DB DELETE ERR: ${it.message}") }
        return existing
    }

    suspend fun saveRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length >= 2) {
            runCatching { recentSearchDao.insert(RecentSearchEntity(clean, System.currentTimeMillis())) }
        }
    }

    suspend fun clearRecentSearches() {
        runCatching { recentSearchDao.clearAll() }
    }

    suspend fun resetAllData() {
        runCatching {
            libraryDao.deleteAll()
            recentSearchDao.clearAll()
            watchActivityDao.deleteAll()
        }.onFailure { HttpDebugLog.recordError("DB RESET ERR: ${it.message}") }
    }

    suspend fun exportJson(): String {
        val entries = runCatching { libraryDao.getAllOnce().map { it.toDomain() } }.getOrDefault(emptyList())
        val activity = runCatching { watchActivityDao.getAllOnce() }.getOrDefault(emptyList())
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("uid", e.uid)
                put("source", e.source.name)
                put("id", e.id)
                if (e.malId != null) put("malId", e.malId)
                if (e.anilistId != null) put("anilistId", e.anilistId)
                if (e.kitsuId != null) put("kitsuId", e.kitsuId)
                put("status", e.status.name)
                put("episodesWatched", e.episodesWatched)
                put("userScore", e.userScore)
                put("isFavorite", e.isFavorite)
                put("rewatchCount", e.rewatchCount)
                put("startDate", e.startDate)
                put("finishDate", e.finishDate)
                put("notes", e.notes)
                put("watchedEpisodes", JSONArray(e.watchedEpisodes.sorted()))
                put("updatedAt", e.updatedAt)
                put("titleRomaji", e.titleRomaji ?: JSONObject.NULL)
                put("titleEnglish", e.titleEnglish ?: JSONObject.NULL)
                put("titleNative", e.titleNative ?: JSONObject.NULL)
                put("posterSmall", e.posterSmall)
                put("posterMedium", e.posterMedium)
                put("posterLarge", e.posterLarge)
                put("posterColor", e.posterColor ?: JSONObject.NULL)
                put("format", e.format ?: JSONObject.NULL)
                put("totalEpisodes", e.totalEpisodes ?: JSONObject.NULL)
                put("durationMin", e.durationMin ?: JSONObject.NULL)
                put("year", e.year ?: JSONObject.NULL)
                put("season", e.season ?: JSONObject.NULL)
                put("genres", JSONArray(e.genres))
                put("studios", JSONArray(e.studios))
                put("meanScore", e.meanScore ?: JSONObject.NULL)
            })
        }
        val actArr = JSONArray()
        activity.forEach {
            actArr.put(JSONObject().put("dateIso", it.dateIso).put("count", it.count))
        }
        return JSONObject()
            .put("app", "ANI_LS")
            .put("version", 1)
            .put("exportedAt", System.currentTimeMillis())
            .put("entries", arr)
            .put("activity", actArr)
            .toString(2)
    }

    suspend fun exportMalXml(): String {
        val entries = runCatching { libraryDao.getAllOnce().map { it.toDomain() } }.getOrDefault(emptyList())
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<myanimelist>\n")
        sb.append("  <myinfo>\n    <user_export_type>1</user_export_type>\n  </myinfo>\n")
        entries.forEach { e ->
            val malStatus = when (e.status) {
                LibraryStatus.WATCHING -> "Watching"
                LibraryStatus.COMPLETED -> "Completed"
                LibraryStatus.ON_HOLD -> "On-Hold"
                LibraryStatus.DROPPED -> "Dropped"
                LibraryStatus.PLAN_TO_WATCH -> "Plan to Watch"
            }
            val title = escapeXml(e.titleRomaji ?: e.titleEnglish ?: e.uid)
            sb.append("  <anime>\n")
            sb.append("    <series_animedb_id>${e.malId ?: 0}</series_animedb_id>\n")
            sb.append("    <series_title><![CDATA[$title]]></series_title>\n")
            sb.append("    <series_episodes>${e.totalEpisodes ?: 0}</series_episodes>\n")
            sb.append("    <my_watched_episodes>${e.episodesWatched}</my_watched_episodes>\n")
            sb.append("    <my_score>${e.userScore}</my_score>\n")
            sb.append("    <my_status>$malStatus</my_status>\n")
            sb.append("    <my_comments><![CDATA[${e.notes}]]></my_comments>\n")
            sb.append("    <update_on_import>1</update_on_import>\n")
            sb.append("  </anime>\n")
        }
        sb.append("</myanimelist>\n")
        return sb.toString()
    }

    suspend fun importJson(jsonString: String, replaceAll: Boolean): Int {
        val root = JSONObject(jsonString)
        val arr = root.getJSONArray("entries")
        val parsed = buildList {
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.getJSONObject(i)
                    val genresArr = o.optJSONArray("genres") ?: JSONArray()
                    val studiosArr = o.optJSONArray("studios") ?: JSONArray()
                    val watchedArr = o.optJSONArray("watchedEpisodes") ?: JSONArray()
                    add(
                        LibraryEntry(
                            uid = o.getString("uid"),
                            source = AnimeSource.entries.firstOrNull { it.name == o.optString("source") } ?: AnimeSource.ANILIST,
                            id = o.getString("id"),
                            malId = if (o.isNull("malId")) null else o.optInt("malId"),
                            anilistId = if (o.isNull("anilistId")) null else o.optInt("anilistId"),
                            kitsuId = o.optString("kitsuId").takeIf { it.isNotBlank() && it != "null" },
                            status = LibraryStatus.entries.firstOrNull { it.name == o.optString("status") } ?: LibraryStatus.PLAN_TO_WATCH,
                            episodesWatched = o.optInt("episodesWatched", 0),
                            userScore = o.optInt("userScore", 0),
                            isFavorite = o.optBoolean("isFavorite", false),
                            rewatchCount = o.optInt("rewatchCount", 0),
                            startDate = o.optString("startDate", ""),
                            finishDate = o.optString("finishDate", ""),
                            notes = o.optString("notes", ""),
                            watchedEpisodes = List(watchedArr.length()) { watchedArr.optInt(it) }.toSet(),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            titleRomaji = o.optString("titleRomaji").takeIf { it.isNotBlank() && it != "null" },
                            titleEnglish = o.optString("titleEnglish").takeIf { it.isNotBlank() && it != "null" },
                            titleNative = o.optString("titleNative").takeIf { it.isNotBlank() && it != "null" },
                            posterSmall = o.optString("posterSmall", ""),
                            posterMedium = o.optString("posterMedium", ""),
                            posterLarge = o.optString("posterLarge", ""),
                            posterColor = o.optString("posterColor").takeIf { it.isNotBlank() && it != "null" },
                            format = o.optString("format").takeIf { it.isNotBlank() && it != "null" },
                            totalEpisodes = if (o.isNull("totalEpisodes")) null else o.optInt("totalEpisodes"),
                            durationMin = if (o.isNull("durationMin")) null else o.optInt("durationMin"),
                            year = if (o.isNull("year")) null else o.optInt("year"),
                            season = o.optString("season").takeIf { it.isNotBlank() && it != "null" },
                            genres = List(genresArr.length()) { genresArr.optString(it) }.filter { it.isNotBlank() },
                            studios = List(studiosArr.length()) { studiosArr.optString(it) }.filter { it.isNotBlank() },
                            meanScore = if (o.isNull("meanScore")) null else o.optDouble("meanScore")
                        ).toEntity()
                    )
                }.onFailure {
                    HttpDebugLog.recordError("SKIP BAD IMPORT ITEM: ${it.message}")
                }
            }
        }
        if (replaceAll) {
            libraryDao.deleteAll()
        }
        libraryDao.upsertAll(parsed)
        return parsed.size
    }

    private suspend fun safeUpsert(entry: LibraryEntry) {
        runCatching { libraryDao.upsert(entry.toEntity()) }
            .onFailure { HttpDebugLog.recordError("DB WRITE ERR: ${it.message}") }
    }

    private fun scheduleCoalescedActivity() {
        synchronized(activityFlushLock) {
            pendingActivityCount++
            activityFlushJob?.cancel()
            activityFlushJob = coalesceScope.launch {
                delay(300L)
                val delta = synchronized(activityFlushLock) {
                    val d = pendingActivityCount
                    pendingActivityCount = 0
                    d
                }
                if (delta > 0) {
                    runCatching {
                        val date = todayIso()
                        val existing = watchActivityDao.getByDate(date)
                        watchActivityDao.upsert(WatchActivityEntity(date, (existing?.count ?: 0) + delta))
                    }
                }
            }
        }
    }

    private fun todayIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun escapeXml(s: String): String = s.replace("]]>", "]]]]><![CDATA[>")
}
