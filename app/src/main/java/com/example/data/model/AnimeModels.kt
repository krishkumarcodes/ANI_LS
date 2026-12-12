package com.example.data.model

data class AnimeTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null
) {
    private fun String?.cleanOrNull(): String? =
        this?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

    fun preferred(lang: TitleLanguage): String {
        val en = english.cleanOrNull()
        val ro = romaji.cleanOrNull()
        val na = native.cleanOrNull()
        return when (lang) {
            TitleLanguage.ROMAJI -> ro ?: en ?: na ?: "Untitled"
            TitleLanguage.ENGLISH -> en ?: ro ?: na ?: "Untitled"
            TitleLanguage.NATIVE -> na ?: ro ?: en ?: "Untitled"
        }
    }

    fun secondary(lang: TitleLanguage): String? {
        val main = preferred(lang)
        val candidates = listOfNotNull(
            english.cleanOrNull(),
            romaji.cleanOrNull(),
            native.cleanOrNull()
        ).distinct().filter { it != main }
        return candidates.firstOrNull()
    }
}

data class AnimePoster(
    val small: String = "",
    val medium: String = "",
    val large: String = "",
    val color: String? = null
) {
    val best: String get() = large.ifBlank { medium.ifBlank { small } }
    val thumb: String get() = small.ifBlank { medium.ifBlank { large } }
    val card: String get() = medium.ifBlank { small.ifBlank { large } }

    fun selectForWidth(
        widthDp: Int,
        hdMode: HdPostersMode = HdPostersMode.WIFI_ONLY,
        dataSaverActive: Boolean = false,
        isWifi: Boolean = true,
        allowExtraLarge: Boolean = false
    ): String {
        if (dataSaverActive || hdMode == HdPostersMode.NEVER) {
            return if (widthDp <= 90) thumb else card
        }
        val hdAllowed = hdMode == HdPostersMode.ALWAYS || (hdMode == HdPostersMode.WIFI_ONLY && isWifi)
        return when {
            widthDp <= 84 -> thumb
            widthDp <= 220 -> card
            allowExtraLarge && hdAllowed -> best
            hdAllowed -> card
            else -> card
        }
    }
}

data class NextEpisodeInfo(
    val episode: Int,
    val airingAtSeconds: Long
)

data class ExternalLinkItem(
    val site: String,
    val url: String
)

data class AnimeTag(
    val name: String,
    val category: String = "",
    val rank: Int = 0,
    val isMediaSpoiler: Boolean = false,
    val isAdult: Boolean = false
)

data class FilterCatalogItem(
    val name: String,
    val category: String = "GENRES",
    val slug: String? = null,
    val isAdult: Boolean = false
)

data class FilterPreset(
    val name: String,
    val filter: AnimeFilter
)

data class AnimeScoreBin(
    val score: Int,
    val amount: Int
)

data class AnimeStatusDist(
    val status: String,
    val amount: Int
)

data class AnimeRankingItem(
    val rank: Int,
    val type: String,
    val context: String
)

data class ThemeSongItem(
    val slot: String,
    val title: String,
    val artist: String? = null,
    val openUrl: String? = null
)

data class AnimeThemes(
    val openings: List<String> = emptyList(),
    val endings: List<String> = emptyList(),
    val richItems: List<ThemeSongItem> = emptyList(),
    val animeThemesSlug: String? = null
)

data class AnimeCharacter(
    val name: String,
    val role: String,
    val imageUrl: String?,
    val description: String? = null,
    val voiceActorName: String? = null,
    val voiceActorImageUrl: String? = null
)

data class AnimeRelation(
    val relationType: String,
    val id: String,
    val source: AnimeSource,
    val title: String,
    val coverUrl: String?,
    val format: String?,
    val isAdult: Boolean = false
)

data class AnimeRecommendation(
    val id: String,
    val source: AnimeSource,
    val title: String,
    val coverUrl: String?,
    val score: Double?,
    val isAdult: Boolean = false
)

data class AnimeEpisode(
    val number: Int,
    val title: String?,
    val airDate: String?
)

data class AnimeStaffMember(
    val name: String,
    val role: String
)

enum class DetailSection {
    CHARACTERS,
    RELATIONS_RECS,
    EPISODES,
    PICTURES,
    STATS,
    THEMES
}

data class Anime(
    val uid: String,
    val source: AnimeSource,
    val id: String,
    val malId: Int? = null,
    val anilistId: Int? = null,
    val kitsuId: String? = null,
    val title: AnimeTitle,
    val poster: AnimePoster,
    val banner: String? = null,
    val synopsis: String? = null,
    val score: Double? = null,
    val scoreCount: Int? = null,
    val rank: Int? = null,
    val popularity: Int? = null,
    val popularityRank: Int? = null,
    val membersCount: Int? = null,
    val favorites: Int? = null,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
    val durationMin: Int? = null,
    val season: String? = null,
    val year: Int? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val ageRating: String? = null,
    val isAdult: Boolean = false,
    val sourceMaterial: String? = null,
    val countryOfOrigin: String? = null,
    val synonyms: List<String> = emptyList(),
    val licensedBy: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val tags: List<AnimeTag> = emptyList(),
    val studios: List<String> = emptyList(),
    val producers: List<String> = emptyList(),
    val nextEpisode: NextEpisodeInfo? = null,
    val trailerUrl: String? = null,
    val externalLinks: List<ExternalLinkItem> = emptyList(),
    val characters: List<AnimeCharacter> = emptyList(),
    val relations: List<AnimeRelation> = emptyList(),
    val recommendations: List<AnimeRecommendation> = emptyList(),
    val staff: List<AnimeStaffMember> = emptyList(),
    val episodeList: List<AnimeEpisode> = emptyList(),
    val pictures: List<String> = emptyList(),
    val scoreDistribution: List<AnimeScoreBin> = emptyList(),
    val statusDistribution: List<AnimeStatusDist> = emptyList(),
    val rankings: List<AnimeRankingItem> = emptyList(),
    val themes: AnimeThemes? = null
) {
    val resolvedIsAdult: Boolean
        get() = isAdult ||
            ageRating.equals("R18", ignoreCase = true) ||
            ageRating.equals("Rx", ignoreCase = true) ||
            ageRating?.contains("Hentai", ignoreCase = true) == true ||
            genres.any { it.equals("Hentai", ignoreCase = true) || it.equals("Erotica", ignoreCase = true) }
}

data class AiringScheduleItem(
    val anime: Anime,
    val episode: Int,
    val airingAtSeconds: Long
)

data class CrossSourceScores(
    val anilistScore: Double? = null,
    val malScore: Double? = null,
    val kitsuScore: Double? = null,
    val shikimoriScore: Double? = null,
    val loading: Boolean = false,
    val requested: Boolean = false
)

data class TraceMoeMatch(
    val anilistId: Int,
    val malId: Int?,
    val title: String,
    val episode: Int?,
    val fromSeconds: Double,
    val similarity: Double,
    val previewImageUrl: String?,
    val isAdult: Boolean = false
)

data class SelfTestCheckResult(
    val id: String,
    val label: String,
    val passed: Boolean,
    val httpCode: Int,
    val durationMs: Long,
    val bytes: Int,
    val itemsCount: Int,
    val errorNote: String? = null
)

data class SelfTestReport(
    val ranAtMs: Long,
    val checks: List<SelfTestCheckResult>
) {
    val anyPassed: Boolean get() = checks.any { it.passed }
    val allPassed: Boolean get() = checks.isNotEmpty() && checks.all { it.passed }

    fun toCopyableText(): String = buildString {
        appendLine("ANI_LS DIAGNOSTIC SELF-TEST REPORT")
        appendLine("==================================")
        checks.forEach { c ->
            val st = if (c.passed) "PASS" else "FAIL"
            appendLine("[$st] ${c.label} | HTTP ${c.httpCode} | ${c.durationMs}ms | ${c.bytes}B | items=${c.itemsCount}")
            if (!c.errorNote.isNullOrBlank()) {
                appendLine("       NOTE: ${c.errorNote}")
            }
        }
    }.trim()
}

data class NetworkStatusState(
    val isOnline: Boolean = true,
    val isWifi: Boolean = true,
    val isMetered: Boolean = false,
    val isSystemDataSaver: Boolean = false
)

data class AnimeFilter(
    val query: String = "",
    val format: String? = null,
    val status: String? = null,
    val season: String? = null,
    val year: Int? = null,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val studio: String? = null,
    val genres: List<String> = emptyList(),
    val excludedGenres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val excludedTags: List<String> = emptyList(),
    val sort: SortOption = SortOption.TRENDING,
    val minScore: Int = 0,
    val minScoreTenths: Int = minScore * 10
) {
    val resolvedMinScoreTenths: Int
        get() = if (minScoreTenths > 0) minScoreTenths else minScore * 10

    val activeCount: Int
        get() = listOfNotNull(
            format,
            status,
            season,
            year?.toString(),
            if (year == null && (yearFrom != null || yearTo != null)) "yr" else null,
            studio,
            if (resolvedMinScoreTenths > 0) "s" else null,
            if (sort != SortOption.TRENDING) "sort" else null
        ).size + genres.size + excludedGenres.size + tags.size + excludedTags.size

    val isEmpty: Boolean
        get() = query.isBlank() && activeCount == 0
}

enum class SortOption(val label: String) {
    TRENDING("TRENDING"),
    POPULARITY("POPULARITY"),
    SCORE("SCORE"),
    NEWEST("NEWEST"),
    TITLE_AZ("A-Z")
}

data class PageResult<T>(
    val items: List<T>,
    val hasNextPage: Boolean,
    val actualSource: AnimeSource,
    val isFallback: Boolean = false,
    val isCachedOffline: Boolean = false,
    val totalCount: Int? = null,
    val dropWarning: String? = null
)

data class LibraryEntry(
    val uid: String,
    val source: AnimeSource,
    val id: String,
    val malId: Int?,
    val anilistId: Int?,
    val kitsuId: String?,
    val status: LibraryStatus,
    val episodesWatched: Int,
    val userScore: Int,
    val isFavorite: Boolean,
    val rewatchCount: Int,
    val startDate: String,
    val finishDate: String,
    val notes: String,
    val watchedEpisodes: Set<Int>,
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
    val genres: List<String>,
    val studios: List<String>,
    val meanScore: Double?
) {
    fun displayTitle(lang: TitleLanguage): String =
        AnimeTitle(titleRomaji, titleEnglish, titleNative).preferred(lang)

    fun toSnapshotAnime(): Anime = Anime(
        uid = uid,
        source = source,
        id = id,
        malId = malId,
        anilistId = anilistId,
        kitsuId = kitsuId,
        title = AnimeTitle(titleRomaji, titleEnglish, titleNative),
        poster = AnimePoster(posterSmall, posterMedium, posterLarge, posterColor),
        score = meanScore,
        format = format,
        episodes = totalEpisodes,
        durationMin = durationMin,
        season = season,
        year = year,
        isAdult = genres.any { it.equals("Hentai", true) || it.equals("Erotica", true) },
        genres = genres,
        studios = studios
    )
}
