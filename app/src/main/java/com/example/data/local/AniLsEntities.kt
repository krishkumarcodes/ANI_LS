package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.AnimeSource
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus

@Entity(tableName = "library_entries")
data class LibraryEntryEntity(
    @PrimaryKey val uid: String,
    val source: String,
    val id: String,
    val malId: Int?,
    val anilistId: Int?,
    val kitsuId: String?,
    val status: String,
    val episodesWatched: Int,
    val userScore: Int,
    val isFavorite: Boolean,
    val rewatchCount: Int,
    val startDate: String,
    val finishDate: String,
    val notes: String,
    val watchedEpisodesCsv: String,
    val updatedAt: Long,
    val titleRomaji: String?,
    val titleEnglish: String?,
    val titleNative: String?,
    val posterSmall: String,
    val posterMedium: String,
    val posterLarge: String,
    val posterColor: String?,
    val format: String?,
    val totalEpisodes: Int?,
    val durationMin: Int?,
    val year: Int?,
    val season: String?,
    val genresCsv: String,
    val studiosCsv: String,
    val meanScore: Double?
) {
    fun toDomain(): LibraryEntry = LibraryEntry(
        uid = uid,
        source = AnimeSource.entries.firstOrNull { it.name == source } ?: AnimeSource.ANILIST,
        id = id,
        malId = malId,
        anilistId = anilistId,
        kitsuId = kitsuId,
        status = LibraryStatus.entries.firstOrNull { it.name == status } ?: LibraryStatus.PLAN_TO_WATCH,
        episodesWatched = episodesWatched,
        userScore = userScore,
        isFavorite = isFavorite,
        rewatchCount = rewatchCount,
        startDate = startDate,
        finishDate = finishDate,
        notes = notes,
        watchedEpisodes = watchedEpisodesCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet(),
        updatedAt = updatedAt,
        titleRomaji = titleRomaji,
        titleEnglish = titleEnglish,
        titleNative = titleNative,
        posterSmall = posterSmall,
        posterMedium = posterMedium,
        posterLarge = posterLarge,
        posterColor = posterColor,
        format = format,
        totalEpisodes = totalEpisodes,
        durationMin = durationMin,
        year = year,
        season = season,
        genres = genresCsv.split("||").filter { it.isNotBlank() },
        studios = studiosCsv.split("||").filter { it.isNotBlank() },
        meanScore = meanScore
    )
}

fun LibraryEntry.toEntity(): LibraryEntryEntity = LibraryEntryEntity(
    uid = uid,
    source = source.name,
    id = id,
    malId = malId,
    anilistId = anilistId,
    kitsuId = kitsuId,
    status = status.name,
    episodesWatched = episodesWatched,
    userScore = userScore,
    isFavorite = isFavorite,
    rewatchCount = rewatchCount,
    startDate = startDate,
    finishDate = finishDate,
    notes = notes,
    watchedEpisodesCsv = watchedEpisodes.sorted().joinToString(","),
    updatedAt = updatedAt,
    titleRomaji = titleRomaji,
    titleEnglish = titleEnglish,
    titleNative = titleNative,
    posterSmall = posterSmall,
    posterMedium = posterMedium,
    posterLarge = posterLarge,
    posterColor = posterColor,
    format = format,
    totalEpisodes = totalEpisodes,
    durationMin = durationMin,
    year = year,
    season = season,
    genresCsv = genres.joinToString("||"),
    studiosCsv = studios.joinToString("||"),
    meanScore = meanScore
)

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey val query: String,
    val timestamp: Long
)

@Entity(tableName = "watch_activity")
data class WatchActivityEntity(
    @PrimaryKey val dateIso: String, // YYYY-MM-DD
    val count: Int
)

@Entity(tableName = "api_cache")
data class ApiCacheEntity(
    @PrimaryKey val cacheKey: String,
    val payloadJson: String,
    val updatedAtMs: Long
)
