package com.example.data.model

enum class AppThemeMode(val label: String) {
    SYSTEM("SYSTEM (AUTO)"),
    PAPER("PAPER"),
    INK("INK"),
    BLUEPRINT("BLUEPRINT")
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
    KITSU("KT", "KITSU")
}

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

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val fontOption: AppFontOption = AppFontOption.GEIST_MONO,
    val fontSizeScale: FontSizeScale = FontSizeScale.M,
    val titleLanguage: TitleLanguage = TitleLanguage.ROMAJI,
    val primarySource: AnimeSource = AnimeSource.ANILIST,
    val fallbackChain: Boolean = true,
    val showAdult: Boolean = false,
    val posterFx: PosterFxMode = PosterFxMode.COLOR,
    val grainEnabled: Boolean = true,
    val scanlinesEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val defaultViewMode: ViewMode = ViewMode.GRID,
    val dataSaverMode: DataSaverMode = DataSaverMode.AUTO,
    val hdPostersMode: HdPostersMode = HdPostersMode.WIFI_ONLY,
    val imageCacheMb: Int = 120,
    val tapToLoadImages: Boolean = false
) {
    fun resolveDataSaver(network: NetworkStatusState): Boolean = when (dataSaverMode) {
        DataSaverMode.ON -> true
        DataSaverMode.OFF -> false
        DataSaverMode.AUTO -> network.isSystemDataSaver || (!network.isWifi && hdPostersMode == HdPostersMode.WIFI_ONLY && network.isMetered)
    }
}
