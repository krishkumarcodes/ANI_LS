package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AnimeSource
import com.example.data.model.AppFontOption
import com.example.data.model.AppSettings
import com.example.data.model.AppThemeMode
import com.example.data.model.FontSizeScale
import com.example.data.model.PosterFxMode
import com.example.data.model.TitleLanguage
import com.example.data.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "anils_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val FONT = stringPreferencesKey("font_option")
        val FONT_SIZE = stringPreferencesKey("font_size")
        val TITLE_LANG = stringPreferencesKey("title_lang")
        val PRIMARY_SOURCE = stringPreferencesKey("primary_source")
        val FALLBACK_CHAIN = booleanPreferencesKey("fallback_chain")
        val SHOW_ADULT = booleanPreferencesKey("show_adult")
        val POSTER_FX = stringPreferencesKey("poster_fx")
        val GRAIN = booleanPreferencesKey("grain_enabled")
        val SCANLINES = booleanPreferencesKey("scanlines_enabled")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val DEFAULT_VIEW = stringPreferencesKey("default_view")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME]?.let { name ->
                AppThemeMode.entries.firstOrNull { it.name == name }
            } ?: AppThemeMode.SYSTEM,
            fontOption = prefs[Keys.FONT]?.let { name ->
                AppFontOption.entries.firstOrNull { it.name == name }
            } ?: AppFontOption.GEIST_MONO,
            fontSizeScale = prefs[Keys.FONT_SIZE]?.let { name ->
                FontSizeScale.entries.firstOrNull { it.name == name }
            } ?: FontSizeScale.M,
            titleLanguage = prefs[Keys.TITLE_LANG]?.let { name ->
                TitleLanguage.entries.firstOrNull { it.name == name }
            } ?: TitleLanguage.ROMAJI,
            primarySource = prefs[Keys.PRIMARY_SOURCE]?.let { name ->
                AnimeSource.entries.firstOrNull { it.name == name }
            } ?: AnimeSource.ANILIST,
            fallbackChain = prefs[Keys.FALLBACK_CHAIN] ?: true,
            showAdult = prefs[Keys.SHOW_ADULT] ?: false,
            posterFx = prefs[Keys.POSTER_FX]?.let { name ->
                PosterFxMode.entries.firstOrNull { it.name == name }
            } ?: PosterFxMode.COLOR,
            grainEnabled = prefs[Keys.GRAIN] ?: true,
            scanlinesEnabled = prefs[Keys.SCANLINES] ?: false,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            defaultViewMode = prefs[Keys.DEFAULT_VIEW]?.let { name ->
                ViewMode.entries.firstOrNull { it.name == name }
            } ?: ViewMode.GRID
        )
    }

    suspend fun updateTheme(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun updateFont(font: AppFontOption) {
        context.dataStore.edit { it[Keys.FONT] = font.name }
    }

    suspend fun updateFontSize(scale: FontSizeScale) {
        context.dataStore.edit { it[Keys.FONT_SIZE] = scale.name }
    }

    suspend fun updateTitleLang(lang: TitleLanguage) {
        context.dataStore.edit { it[Keys.TITLE_LANG] = lang.name }
    }

    suspend fun updatePrimarySource(source: AnimeSource) {
        context.dataStore.edit { it[Keys.PRIMARY_SOURCE] = source.name }
    }

    suspend fun updateFallbackChain(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FALLBACK_CHAIN] = enabled }
    }

    suspend fun updateShowAdult(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_ADULT] = enabled }
    }

    suspend fun updatePosterFx(mode: PosterFxMode) {
        context.dataStore.edit { it[Keys.POSTER_FX] = mode.name }
    }

    suspend fun updateGrain(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GRAIN] = enabled }
    }

    suspend fun updateScanlines(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SCANLINES] = enabled }
    }

    suspend fun updateHaptics(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun updateDefaultViewMode(mode: ViewMode) {
        context.dataStore.edit { it[Keys.DEFAULT_VIEW] = mode.name }
    }

    suspend fun resetAll() {
        context.dataStore.edit { it.clear() }
    }
}
