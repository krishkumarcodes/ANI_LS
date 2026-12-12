package com.example.data.model

enum class AppThemeMode(val label: String) {
    SYSTEM("SYSTEM (AUTO)"),
    PAPER("PAPER"),
    INK("INK"),
    BLUEPRINT("BLUEPRINT"),
    PHOSPHOR("PHOSPHOR"),
    AMBER("AMBER"),
    SLATE("SLATE"),
    SAKURA("SAKURA"),
    CONCRETE("CONCRETE")
}

enum class AppFontOption(val displayName: String, val licenseTag: String, val isDefault: Boolean = false) {
    GEIST_MONO("Geist Mono", "[OFL]", isDefault = true),
    JETBRAINS_MONO("JetBrains Mono", "[OFL]"),
    FRAGMENT_MONO("Fragment Mono", "[OFL]"),
    IBM_PLEX_MONO("IBM Plex Mono", "[OFL]"),
    SPACE_MONO("Space Mono", "[OFL]"),
    MARTIAN_MONO("Martian Mono", "[OFL]"),
    SILKSCREEN("Silkscreen", "[OFL]")
}

enum class NameFontOption(val displayName: String) {
    DOTO_BLACK("Doto Black"),
    PIXELIFY_SANS("Pixelify Sans"),
    TINY5("Tiny5"),
    SILKSCREEN("Silkscreen"),
    JERSEY_10("Jersey 10"),
    SIXTYFOUR("Sixtyfour")
}

enum class FontSizeScale(val label: String, val multiplier: Float) {
    S("S", 0.90f),
    M("M", 1.00f),
    L("L", 1.12f)
}

enum class TitleLanguage(val label: String) {
    ROMAJI("ROMAJI"),
    ENGLISH("ENGLISH"),
    NATIVE("NATIVE")
}

enum class AnimeSource(val shortCode: String, val displayName: String) {
    ANILIST("AL", "ANILIST"),
    JIKAN("MAL", "JIKAN / MAL"),
    KITSU("KT", "KITSU"),
    SHIKIMORI("SH", "SHIKIMORI")
}

enum class ProviderCapability(val badge: String) {
    LIST("LIST"),
    SEARCH("SEARCH"),
    DETAIL("DETAIL"),
    SCHEDULE("SCHEDULE"),
    CHARACTERS("CHARS"),
    EPISODES("EPISODES"),
    GENRES("GENRES"),
    ADULT("ADULT"),
    THEMES("THEMES"),
    RECOMMENDATIONS("RECS"),
    IMAGE_SEARCH("IMG-ID")
}

data class ProviderConfig(
    val source: AnimeSource?,
    val id: String,
    val label: String,
    val shortCode: String,
    val defaultBaseUrl: String,
    val customBaseUrl: String = "",
    val capabilities: Set<ProviderCapability>,
    val perSecond: Int,
    val perMinute: Int,
    val enabled: Boolean = true,
    val isExtra: Boolean = false
) {
    val activeBaseUrl: String
        get() = customBaseUrl.trim().trimEnd('/').ifBlank { defaultBaseUrl.trimEnd('/') }
}

enum class SourceStatus(val tag: String) {
    OK("OK"),
    SLOW("SLOW"),
    DEGRADED("DEGRADED"),
    DOWN("DOWN"),
    CHECKING("CHECKING")
}

data class SourceHealthInfo(
    val source: AnimeSource,
    val status: SourceStatus = SourceStatus.CHECKING,
    val latencyMs: Long? = null,
    val lastCheckedMs: Long? = null,
    val quotaUsed: Int = 0,
    val quotaLimit: Int = 60,
    val recentOutcomes: List<Boolean> = emptyList(),
    val statusNote: String? = null
)

enum class PosterFxMode(val label: String) {
    COLOR("COLOR"),
    MONO_DITHER("MONO DITHER")
}

enum class ViewMode(val label: String) {
    GRID("GRID"),
    LIST("LIST"),
    TABLE("TABLE")
}

enum class LibraryStatus(val label: String, val shortLabel: String) {
    WATCHING("WATCHING", "WATCH"),
    COMPLETED("COMPLETED", "DONE"),
    ON_HOLD("ON HOLD", "HOLD"),
    DROPPED("DROPPED", "DROP"),
    PLAN_TO_WATCH("PLAN TO WATCH", "PLAN")
}

enum class DataSaverMode(val label: String) {
    AUTO("AUTO"),
    ON("ON"),
    OFF("OFF")
}

enum class HdPostersMode(val label: String) {
    WIFI_ONLY("WIFI ONLY"),
    ALWAYS("ALWAYS"),
    NEVER("NEVER")
}

enum class HomeSectionId(val defaultTitle: String) {
    CONTINUE_WATCHING("CONTINUE WATCHING"),
    AIRING_TODAY("AIRING TODAY"),
    TRENDING("TRENDING NOW"),
    THIS_SEASON("THIS SEASON"),
    RECOMMENDATIONS("BECAUSE YOU WATCHED"),
    UPCOMING("UPCOMING NEXT SEASON"),
    TOP_AIRING("TOP AIRING"),
    TOP_MOVIES("TOP MOVIES"),
    MOST_FAVORITED("MOST FAVORITED"),
    HIDDEN_GEMS("HIDDEN GEMS"),
    UPDATED_THIS_WEEK("NEW EPISODES THIS WEEK"),
    GENRE_SPOTLIGHT("GENRE SPOTLIGHT"),
    FROM_PLAN("FROM YOUR PLAN TO WATCH"),
    TOP_RATED("TOP RATED"),
    MOST_POPULAR("MOST POPULAR")
}

data class HomeSectionConfig(
    val id: HomeSectionId,
    val visible: Boolean = true,
    val collapsed: Boolean = false
) {
    companion object {
        fun defaults(): List<HomeSectionConfig> =
            HomeSectionId.entries.map { HomeSectionConfig(id = it, visible = true, collapsed = false) }
    }
}

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val fontOption: AppFontOption = AppFontOption.GEIST_MONO,
    val nameFontOption: NameFontOption = NameFontOption.DOTO_BLACK,
    val fontSizeScale: FontSizeScale = FontSizeScale.M,
    val titleLanguage: TitleLanguage = TitleLanguage.ROMAJI,
    val primarySource: AnimeSource = AnimeSource.ANILIST,
    val fallbackChain: Boolean = true,
    val showAdult: Boolean = false,
    val adultExplicitlySet: Boolean = false,
    val blurExplicitPosters: Boolean = true,
    val posterFx: PosterFxMode = PosterFxMode.COLOR,
    val grainEnabled: Boolean = true,
    val scanlinesEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val defaultViewMode: ViewMode = ViewMode.GRID,
    val findGridColumns: Int = 2,
    val dataSaverMode: DataSaverMode = DataSaverMode.AUTO,
    val hdPostersMode: HdPostersMode = HdPostersMode.WIFI_ONLY,
    val imageCacheMb: Int = 120,
    val tapToLoadImages: Boolean = false,
    val userName: String = "OPERATOR",
    val avatarPreset: Int = 0, // 0 = procedural hash from name, 1..12 = preset glyphs
    val avatarSeed: Int = 0,
    val greetingEnabled: Boolean = true,
    val profileOnboarded: Boolean = false,
    val enabledProviders: Map<AnimeSource, Boolean> = AnimeSource.entries.associateWith { true },
    val providerOrder: List<AnimeSource> = defaultProviderOrder(),
    val customBaseUrls: Map<AnimeSource, String> = emptyMap(),
    val homeSections: List<HomeSectionConfig> = HomeSectionConfig.defaults()
) {
    fun isProviderEnabled(source: AnimeSource): Boolean = enabledProviders[source] ?: true

    fun orderedEnabledSources(primary: AnimeSource = primarySource): List<AnimeSource> {
        val enabledInOrder = providerOrder.filter { isProviderEnabled(it) }
        val full = if (enabledInOrder.isEmpty()) AnimeSource.entries else enabledInOrder
        return if (isProviderEnabled(primary)) {
            listOf(primary) + full.filterNot { it == primary }
        } else {
            full
        }
    }

    fun resolveDataSaver(network: NetworkStatusState): Boolean = when (dataSaverMode) {
        DataSaverMode.ON -> true
        DataSaverMode.OFF -> false
        DataSaverMode.AUTO -> network.isSystemDataSaver || (!network.isWifi && hdPostersMode == HdPostersMode.WIFI_ONLY && network.isMetered)
    }

    companion object {
        fun defaultProviderOrder(): List<AnimeSource> = listOf(
            AnimeSource.ANILIST,
            AnimeSource.KITSU,
            AnimeSource.SHIKIMORI,
            AnimeSource.JIKAN
        )
    }
}
