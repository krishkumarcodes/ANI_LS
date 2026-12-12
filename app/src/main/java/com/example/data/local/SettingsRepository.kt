package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.AppFontOption
import com.example.data.model.AppSettings
import com.example.data.model.AppThemeMode
import com.example.data.model.DataSaverMode
import com.example.data.model.FilterPreset
import com.example.data.model.FontSizeScale
import com.example.data.model.HdPostersMode
import com.example.data.model.HomeSectionConfig
import com.example.data.model.HomeSectionId
import com.example.data.model.NameFontOption
import com.example.data.model.PosterFxMode
import com.example.data.model.SortOption
import com.example.data.model.TitleLanguage
import com.example.data.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "anils_settings")

class SettingsRepository(
    private val context: Context,
    private val storeOverride: DataStore<Preferences>? = null
) {
    private val store: DataStore<Preferences>
        get() = storeOverride ?: context.dataStore

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val FONT = stringPreferencesKey("font_option")
        val NAME_FONT = stringPreferencesKey("name_font_option")
        val FONT_SIZE = stringPreferencesKey("font_size")
        val TITLE_LANG = stringPreferencesKey("title_lang")
        val PRIMARY_SOURCE = stringPreferencesKey("primary_source")
        val FALLBACK_CHAIN = booleanPreferencesKey("fallback_chain")
        val SHOW_ADULT = booleanPreferencesKey("show_adult")
        val ADULT_EXPLICIT_SET = booleanPreferencesKey("adult_explicit_set")
        val BLUR_EXPLICIT_POSTERS = booleanPreferencesKey("blur_explicit_posters")
        val POSTER_FX = stringPreferencesKey("poster_fx")
        val GRAIN = booleanPreferencesKey("grain_enabled")
        val SCANLINES = booleanPreferencesKey("scanlines_enabled")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val DEFAULT_VIEW = stringPreferencesKey("default_view")
        val FIND_GRID_COLS = intPreferencesKey("find_grid_cols")
        val DATA_SAVER = stringPreferencesKey("data_saver_mode")
        val HD_POSTERS = stringPreferencesKey("hd_posters_mode")
        val IMAGE_CACHE_MB = intPreferencesKey("image_cache_mb")
        val TAP_TO_LOAD_IMAGES = booleanPreferencesKey("tap_to_load_images")
        val USER_NAME = stringPreferencesKey("user_name")
        val AVATAR_PRESET = intPreferencesKey("avatar_preset")
        val AVATAR_SEED = intPreferencesKey("avatar_seed")
        val GREETING_ENABLED = booleanPreferencesKey("greeting_enabled")
        val PROFILE_ONBOARDED = booleanPreferencesKey("profile_onboarded")
        val ENABLED_PROVIDERS = stringPreferencesKey("enabled_providers_json")
        val PROVIDER_ORDER = stringPreferencesKey("provider_order_json")
        val CUSTOM_BASE_URLS = stringPreferencesKey("custom_base_urls_json")
        val HOME_SECTIONS = stringPreferencesKey("home_sections_json")
        val LAST_FILTER = stringPreferencesKey("last_find_filter_json")
        val FILTER_PRESETS = stringPreferencesKey("filter_presets_json")
        val CMD_HISTORY = stringPreferencesKey("cmd_history_json")
    }

    val settingsFlow: Flow<AppSettings> = store.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs ->
            // Migration rule: existing installs where SHOW_ADULT was never explicitly chosen by user migrate to OFF
            val explicitAdult = prefs[Keys.ADULT_EXPLICIT_SET] ?: false
            val resolvedAdult = if (explicitAdult) (prefs[Keys.SHOW_ADULT] ?: false) else false

            val enabledMap = decodeEnabledProviders(prefs[Keys.ENABLED_PROVIDERS])
            val orderList = decodeProviderOrder(prefs[Keys.PROVIDER_ORDER])
            val customUrls = decodeCustomBaseUrls(prefs[Keys.CUSTOM_BASE_URLS])

            val rawPrimary = prefs[Keys.PRIMARY_SOURCE]?.let { name ->
                AnimeSource.entries.firstOrNull { it.name == name }
            } ?: AnimeSource.ANILIST
            val safePrimary = if (enabledMap[rawPrimary] == false) {
                orderList.firstOrNull { enabledMap[it] != false } ?: AnimeSource.ANILIST
            } else rawPrimary

            AppSettings(
                themeMode = prefs[Keys.THEME]?.let { name ->
                    AppThemeMode.entries.firstOrNull { it.name == name }
                } ?: AppThemeMode.SYSTEM,
                fontOption = prefs[Keys.FONT]?.let { name ->
                    AppFontOption.entries.firstOrNull { it.name == name }
                } ?: AppFontOption.GEIST_MONO,
                nameFontOption = prefs[Keys.NAME_FONT]?.let { name ->
                    NameFontOption.entries.firstOrNull { it.name == name }
                } ?: NameFontOption.DOTO_BLACK,
                fontSizeScale = prefs[Keys.FONT_SIZE]?.let { name ->
                    FontSizeScale.entries.firstOrNull { it.name == name }
                } ?: FontSizeScale.M,
                titleLanguage = prefs[Keys.TITLE_LANG]?.let { name ->
                    TitleLanguage.entries.firstOrNull { it.name == name }
                } ?: TitleLanguage.ROMAJI,
                primarySource = safePrimary,
                fallbackChain = prefs[Keys.FALLBACK_CHAIN] ?: true,
                showAdult = resolvedAdult,
                adultExplicitlySet = explicitAdult,
                blurExplicitPosters = prefs[Keys.BLUR_EXPLICIT_POSTERS] ?: true,
                posterFx = prefs[Keys.POSTER_FX]?.let { name ->
                    PosterFxMode.entries.firstOrNull { it.name == name }
                } ?: PosterFxMode.COLOR,
                grainEnabled = prefs[Keys.GRAIN] ?: true,
                scanlinesEnabled = prefs[Keys.SCANLINES] ?: false,
                hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
                defaultViewMode = prefs[Keys.DEFAULT_VIEW]?.let { name ->
                    ViewMode.entries.firstOrNull { it.name == name }
                } ?: ViewMode.GRID,
                findGridColumns = (prefs[Keys.FIND_GRID_COLS] ?: 2).coerceIn(2, 3),
                dataSaverMode = prefs[Keys.DATA_SAVER]?.let { name ->
                    DataSaverMode.entries.firstOrNull { it.name == name }
                } ?: DataSaverMode.AUTO,
                hdPostersMode = prefs[Keys.HD_POSTERS]?.let { name ->
                    HdPostersMode.entries.firstOrNull { it.name == name }
                } ?: HdPostersMode.WIFI_ONLY,
                imageCacheMb = prefs[Keys.IMAGE_CACHE_MB]?.coerceIn(50, 500) ?: 120,
                tapToLoadImages = prefs[Keys.TAP_TO_LOAD_IMAGES] ?: false,
                userName = prefs[Keys.USER_NAME]?.takeIf { it.isNotBlank() }?.take(16) ?: "OPERATOR",
                avatarPreset = (prefs[Keys.AVATAR_PRESET] ?: 0).coerceIn(0, 12),
                avatarSeed = prefs[Keys.AVATAR_SEED] ?: 0,
                greetingEnabled = prefs[Keys.GREETING_ENABLED] ?: true,
                profileOnboarded = prefs[Keys.PROFILE_ONBOARDED] ?: false,
                enabledProviders = enabledMap,
                providerOrder = orderList,
                customBaseUrls = customUrls,
                homeSections = decodeHomeSections(prefs[Keys.HOME_SECTIONS])
            )
        }

    val lastFilterFlow: Flow<AnimeFilter?> = store.data
        .catch { ex -> if (ex is IOException) emit(emptyPreferences()) else throw ex }
        .map { prefs -> prefs[Keys.LAST_FILTER]?.let { decodeFilter(it) } }

    val filterPresetsFlow: Flow<List<FilterPreset>> = store.data
        .catch { ex -> if (ex is IOException) emit(emptyPreferences()) else throw ex }
        .map { prefs -> decodeFilterPresets(prefs[Keys.FILTER_PRESETS]) }

    val commandHistoryFlow: Flow<List<String>> = store.data
        .catch { ex -> if (ex is IOException) emit(emptyPreferences()) else throw ex }
        .map { prefs -> decodeStringList(prefs[Keys.CMD_HISTORY]) }

    suspend fun migrateAdultPreferenceIfNeeded() {
        runCatching {
            store.edit { prefs ->
                val explicit = prefs[Keys.ADULT_EXPLICIT_SET] ?: false
                if (!explicit && prefs[Keys.SHOW_ADULT] == true) {
                    prefs[Keys.SHOW_ADULT] = false
                }
            }
        }
    }

    suspend fun updateTheme(mode: AppThemeMode) {
        runCatching { store.edit { it[Keys.THEME] = mode.name } }
    }

    suspend fun updateFont(font: AppFontOption) {
        runCatching { store.edit { it[Keys.FONT] = font.name } }
    }

    suspend fun updateNameFont(font: NameFontOption) {
        runCatching { store.edit { it[Keys.NAME_FONT] = font.name } }
    }

    suspend fun updateFontSize(scale: FontSizeScale) {
        runCatching { store.edit { it[Keys.FONT_SIZE] = scale.name } }
    }

    suspend fun updateTitleLang(lang: TitleLanguage) {
        runCatching { store.edit { it[Keys.TITLE_LANG] = lang.name } }
    }

    suspend fun updatePrimarySource(source: AnimeSource) {
        runCatching { store.edit { it[Keys.PRIMARY_SOURCE] = source.name } }
    }

    suspend fun updateFallbackChain(enabled: Boolean) {
        runCatching { store.edit { it[Keys.FALLBACK_CHAIN] = enabled } }
    }

    suspend fun updateShowAdult(enabled: Boolean) {
        runCatching {
            store.edit {
                it[Keys.SHOW_ADULT] = enabled
                it[Keys.ADULT_EXPLICIT_SET] = true
            }
        }
    }

    suspend fun updateBlurExplicitPosters(enabled: Boolean) {
        runCatching { store.edit { it[Keys.BLUR_EXPLICIT_POSTERS] = enabled } }
    }

    suspend fun updateEnabledProviders(map: Map<AnimeSource, Boolean>) {
        // Never allow disabling ALL providers
        val safeMap = if (map.values.none { it }) {
            AnimeSource.entries.associateWith { it == AnimeSource.ANILIST }
        } else {
            AnimeSource.entries.associateWith { map[it] ?: true }
        }
        val json = JSONObject().apply {
            safeMap.forEach { (k, v) -> put(k.name, v) }
        }.toString()
        runCatching { store.edit { it[Keys.ENABLED_PROVIDERS] = json } }
    }

    suspend fun updateProviderOrder(order: List<AnimeSource>) {
        val merged = (order.distinct() + AnimeSource.entries.filterNot { it in order })
        val arr = JSONArray(merged.map { it.name }).toString()
        runCatching { store.edit { it[Keys.PROVIDER_ORDER] = arr } }
    }

    suspend fun updateCustomBaseUrl(source: AnimeSource, url: String) {
        val clean = url.trim().trimEnd('/')
        runCatching {
            store.edit { prefs ->
                val cur = decodeCustomBaseUrls(prefs[Keys.CUSTOM_BASE_URLS]).toMutableMap()
                if (clean.isBlank()) {
                    cur.remove(source)
                } else {
                    cur[source] = clean
                }
                prefs[Keys.CUSTOM_BASE_URLS] = JSONObject().apply {
                    cur.forEach { (k, v) -> put(k.name, v) }
                }.toString()
            }
        }
    }

    suspend fun updatePosterFx(mode: PosterFxMode) {
        runCatching { store.edit { it[Keys.POSTER_FX] = mode.name } }
    }

    suspend fun updateGrain(enabled: Boolean) {
        runCatching { store.edit { it[Keys.GRAIN] = enabled } }
    }

    suspend fun updateScanlines(enabled: Boolean) {
        runCatching { store.edit { it[Keys.SCANLINES] = enabled } }
    }

    suspend fun updateHaptics(enabled: Boolean) {
        runCatching { store.edit { it[Keys.HAPTICS] = enabled } }
    }

    suspend fun updateDefaultViewMode(mode: ViewMode) {
        runCatching { store.edit { it[Keys.DEFAULT_VIEW] = mode.name } }
    }

    suspend fun updateFindGridColumns(cols: Int) {
        runCatching { store.edit { it[Keys.FIND_GRID_COLS] = cols.coerceIn(2, 3) } }
    }

    suspend fun updateDataSaverMode(mode: DataSaverMode) {
        runCatching { store.edit { it[Keys.DATA_SAVER] = mode.name } }
    }

    suspend fun updateHdPostersMode(mode: HdPostersMode) {
        runCatching { store.edit { it[Keys.HD_POSTERS] = mode.name } }
    }

    suspend fun updateImageCacheMb(mb: Int) {
        runCatching { store.edit { it[Keys.IMAGE_CACHE_MB] = mb.coerceIn(50, 500) } }
    }

    suspend fun updateTapToLoadImages(enabled: Boolean) {
        runCatching { store.edit { it[Keys.TAP_TO_LOAD_IMAGES] = enabled } }
    }

    suspend fun updateUserName(name: String, markOnboarded: Boolean = true) {
        val cleaned = name.trim().take(16).ifBlank { "OPERATOR" }.uppercase()
        runCatching {
            store.edit {
                it[Keys.USER_NAME] = cleaned
                if (markOnboarded) it[Keys.PROFILE_ONBOARDED] = true
            }
        }
    }

    suspend fun updateAvatarPreset(preset: Int) {
        runCatching { store.edit { it[Keys.AVATAR_PRESET] = preset.coerceIn(0, 12) } }
    }

    suspend fun randomizeAvatarSeed() {
        val nextSeed = (System.currentTimeMillis() xor System.nanoTime()).toInt()
        runCatching {
            store.edit {
                it[Keys.AVATAR_PRESET] = 0
                it[Keys.AVATAR_SEED] = nextSeed
            }
        }
    }

    suspend fun updateGreetingEnabled(enabled: Boolean) {
        runCatching { store.edit { it[Keys.GREETING_ENABLED] = enabled } }
    }

    suspend fun markProfileOnboarded() {
        runCatching { store.edit { it[Keys.PROFILE_ONBOARDED] = true } }
    }

    suspend fun updateHomeSections(sections: List<HomeSectionConfig>) {
        val json = encodeHomeSections(sections)
        runCatching { store.edit { it[Keys.HOME_SECTIONS] = json } }
    }

    suspend fun saveLastFilter(filter: AnimeFilter) {
        val json = encodeFilter(filter)
        runCatching { store.edit { it[Keys.LAST_FILTER] = json } }
    }

    suspend fun saveFilterPresets(presets: List<FilterPreset>) {
        val arr = JSONArray()
        presets.take(10).forEach { preset ->
            arr.put(JSONObject().apply {
                put("name", preset.name)
                put("filter", JSONObject(encodeFilter(preset.filter)))
            })
        }
        runCatching { store.edit { it[Keys.FILTER_PRESETS] = arr.toString() } }
    }

    suspend fun recordCommandHistory(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isBlank()) return
        runCatching {
            store.edit { prefs ->
                val cur = decodeStringList(prefs[Keys.CMD_HISTORY]).toMutableList()
                cur.removeAll { it.equals(trimmed, ignoreCase = false) }
                cur.add(0, trimmed)
                prefs[Keys.CMD_HISTORY] = JSONArray(cur.take(20)).toString()
            }
        }
    }

    suspend fun resetAll() {
        runCatching { store.edit { it.clear() } }
    }

    private fun decodeEnabledProviders(raw: String?): Map<AnimeSource, Boolean> {
        val defaults = AnimeSource.entries.associateWith { true }
        if (raw.isNullOrBlank()) return defaults
        return runCatching {
            val obj = JSONObject(raw)
            val parsed = AnimeSource.entries.associateWith { src ->
                if (obj.has(src.name)) obj.optBoolean(src.name, true) else true
            }
            if (parsed.values.none { it }) defaults else parsed
        }.getOrElse { defaults }
    }

    private fun decodeProviderOrder(raw: String?): List<AnimeSource> {
        val defaults = AppSettings.defaultProviderOrder()
        if (raw.isNullOrBlank()) return defaults
        return runCatching {
            val arr = JSONArray(raw)
            val list = List(arr.length()) { arr.optString(it) }
                .mapNotNull { name -> AnimeSource.entries.firstOrNull { it.name == name } }
                .distinct()
            if (list.isEmpty()) defaults else (list + defaults.filterNot { it in list })
        }.getOrElse { defaults }
    }

    private fun decodeCustomBaseUrls(raw: String?): Map<AnimeSource, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                AnimeSource.entries.forEach { src ->
                    val v = obj.optString(src.name).trim().trimEnd('/')
                    if (v.isNotBlank() && (v.startsWith("http://") || v.startsWith("https://"))) {
                        put(src, v)
                    }
                }
            }
        }.getOrElse { emptyMap() }
    }

    private fun decodeHomeSections(raw: String?): List<HomeSectionConfig> {
        val defaults = HomeSectionConfig.defaults()
        if (raw.isNullOrBlank()) return defaults
        return runCatching {
            val arr = JSONArray(raw)
            val decoded = mutableListOf<HomeSectionConfig>()
            val seen = mutableSetOf<HomeSectionId>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = HomeSectionId.entries.firstOrNull { it.name == obj.optString("id") } ?: continue
                if (seen.add(id)) {
                    decoded.add(
                        HomeSectionConfig(
                            id = id,
                            visible = obj.optBoolean("visible", true),
                            collapsed = obj.optBoolean("collapsed", false)
                        )
                    )
                }
            }
            defaults.filter { it.id !in seen }.forEach { decoded.add(it) }
            decoded
        }.getOrElse { defaults }
    }

    private fun encodeHomeSections(sections: List<HomeSectionConfig>): String {
        val arr = JSONArray()
        sections.forEach { sec ->
            arr.put(JSONObject().apply {
                put("id", sec.id.name)
                put("visible", sec.visible)
                put("collapsed", sec.collapsed)
            })
        }
        return arr.toString()
    }

    private fun encodeFilter(f: AnimeFilter): String = JSONObject().apply {
        put("query", f.query)
        if (f.format != null) put("format", f.format)
        if (f.status != null) put("status", f.status)
        if (f.season != null) put("season", f.season)
        if (f.year != null) put("year", f.year)
        if (f.yearFrom != null) put("yearFrom", f.yearFrom)
        if (f.yearTo != null) put("yearTo", f.yearTo)
        if (f.studio != null) put("studio", f.studio)
        put("genres", JSONArray(f.genres))
        put("excludedGenres", JSONArray(f.excludedGenres))
        put("tags", JSONArray(f.tags))
        put("excludedTags", JSONArray(f.excludedTags))
        put("sort", f.sort.name)
        put("minScoreTenths", f.minScoreTenths)
    }.toString()

    private fun decodeFilter(raw: String): AnimeFilter? = runCatching {
        val obj = JSONObject(raw)
        AnimeFilter(
            query = obj.optString("query", ""),
            format = obj.optString("format").takeIf { it.isNotBlank() && it != "null" },
            status = obj.optString("status").takeIf { it.isNotBlank() && it != "null" },
            season = obj.optString("season").takeIf { it.isNotBlank() && it != "null" },
            year = obj.optInt("year", 0).takeIf { it > 0 },
            yearFrom = obj.optInt("yearFrom", 0).takeIf { it > 0 },
            yearTo = obj.optInt("yearTo", 0).takeIf { it > 0 },
            studio = obj.optString("studio").takeIf { it.isNotBlank() && it != "null" },
            genres = jsonArrayToList(obj.optJSONArray("genres")),
            excludedGenres = jsonArrayToList(obj.optJSONArray("excludedGenres")),
            tags = jsonArrayToList(obj.optJSONArray("tags")),
            excludedTags = jsonArrayToList(obj.optJSONArray("excludedTags")),
            sort = SortOption.entries.firstOrNull { it.name == obj.optString("sort") } ?: SortOption.TRENDING,
            minScoreTenths = obj.optInt("minScoreTenths", 0)
        )
    }.getOrNull()

    private fun decodeFilterPresets(raw: String?): List<FilterPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val filter = obj.optJSONObject("filter")?.toString()?.let { decodeFilter(it) } ?: return@mapNotNull null
                FilterPreset(name, filter)
            }
        }.getOrElse { emptyList() }
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { jsonArrayToList(JSONArray(raw)) }.getOrElse { emptyList() }
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
    }
}
