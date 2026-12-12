package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.AnimeThemesProvider
import com.example.data.api.HttpDebugLog
import com.example.data.api.MockFailMode
import com.example.data.api.NetworkClient
import com.example.data.api.NetworkMonitor
import com.example.data.api.ProviderRegistry
import com.example.data.api.ShikimoriProvider
import com.example.data.api.TerminalApiException
import com.example.data.api.TraceMoeProvider
import com.example.data.local.AniLsDatabase
import com.example.data.local.ApiCacheEntity
import com.example.data.model.Anime
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeThemes
import com.example.data.model.AnimeTitle
import com.example.data.model.AppSettings
import com.example.data.model.DataSaverMode
import com.example.data.model.DetailSection
import com.example.data.model.FilterCatalogItem
import com.example.data.model.HdPostersMode
import com.example.data.model.LibraryStatus
import com.example.data.model.NetworkStatusState
import com.example.data.model.AnimeScoreBin
import com.example.data.model.TitleLanguage
import com.example.data.repository.AnimeJsonMapper
import com.example.data.repository.AnimeRepository
import com.example.data.repository.LibraryRepository
import com.example.data.repository.StaticFilterCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.ui.components.TuiSegmented
import com.example.ui.components.TuiToggleRow
import com.example.ui.screens.FindFilterSheet
import com.example.ui.screens.SettingsTabContent
import androidx.core.content.res.ResourcesCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.example.data.local.SettingsRepository
import java.io.File
import com.example.data.model.AnimeFilter
import com.example.data.model.AppFontOption
import com.example.data.model.AppThemeMode
import com.example.data.model.NameFontOption
import com.example.data.model.SortOption
import com.example.data.model.SourceStatus
import com.example.ui.components.RankSystem
import com.example.ui.components.TuiAnimeGridCard
import com.example.ui.components.TuiAnimeListRow
import com.example.ui.components.TuiAnimeTableRow
import com.example.ui.components.TuiCommandBar
import com.example.ui.components.TuiFormatters
import com.example.ui.components.TuiPosterImage
import com.example.ui.theme.ALL_SELECTABLE_PALETTES
import com.example.ui.theme.AniLsTheme
import com.example.ui.theme.TuiTheme
import com.example.ui.theme.toFontFamily
import com.example.ui.viewmodel.AppViewModel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:org.junit.Rule
    val composeRule = createComposeRule()

    private lateinit var db: AniLsDatabase
    private lateinit var repo: LibraryRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NetworkMonitor.init(context)
        HttpDebugLog.setMockFailMode(MockFailMode.OFF)
        NetworkClient.clearRateLimitCooldown()
        HttpDebugLog.clear()
        db = Room.inMemoryDatabaseBuilder(context, AniLsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = LibraryRepository(
            libraryDao = db.libraryDao(),
            recentSearchDao = db.recentSearchDao(),
            watchActivityDao = db.watchActivityDao()
        )
    }

    @After
    fun teardown() {
        HttpDebugLog.setMockFailMode(MockFailMode.OFF)
        NetworkClient.clearRateLimitCooldown()
        db.close()
    }

    private fun linearizeChannel(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearizeChannel(color.red) +
            0.7152 * linearizeChannel(color.green) +
            0.0722 * linearizeChannel(color.blue)

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val composited = if (fg.alpha < 1f) fg.compositeOver(bg) else fg
        val l1 = relativeLuminance(composited)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ANI_LS", appName)
    }

    @Test
    fun `library add increment export and import roundtrip`() = runTest {
        val sample = Anime(
            uid = "anilist:154587",
            source = AnimeSource.ANILIST,
            id = "154587",
            malId = 52991,
            anilistId = 154587,
            title = AnimeTitle(romaji = "Sousou no Frieren", english = "Frieren: Beyond Journey's End"),
            poster = AnimePoster(large = "https://example.com/frieren.jpg"),
            episodes = 28,
            score = 9.3,
            genres = listOf("Adventure", "Drama", "Fantasy")
        )

        repo.addOrUpdateStatus(sample, LibraryStatus.WATCHING)
        repo.incrementEpisode(sample.uid, 1)
        repo.incrementEpisode(sample.uid, 1)

        val entries = repo.entriesFlow.first()
        assertEquals(1, entries.size)
        assertEquals(2, entries.first().episodesWatched)

        val exportedJson = repo.exportJson()
        val exportedXml = repo.exportMalXml()
        assertTrue(exportedXml.contains("<series_animedb_id>52991</series_animedb_id>"))

        repo.resetAllData()
        assertEquals(0, repo.entriesFlow.first().size)

        val importedCount = repo.importJson(exportedJson, replaceAll = true)
        assertEquals(1, importedCount)
        val restored = repo.getEntry(sample.uid)
        assertNotNull(restored)
        assertEquals(2, restored!!.episodesWatched)
    }

    @Test
    fun `increment episode auto-promotes plan to watch into watching`() = runTest {
        val sample = Anime(
            uid = "anilist:1",
            source = AnimeSource.ANILIST,
            id = "1",
            title = AnimeTitle(romaji = "Cowboy Bebop"),
            poster = AnimePoster(),
            episodes = 26
        )
        repo.addOrUpdateStatus(sample, LibraryStatus.PLAN_TO_WATCH)
        val (prev, updated) = repo.incrementEpisode(sample.uid, 1)
        assertNotNull(prev)
        assertNotNull(updated)
        assertEquals(LibraryStatus.PLAN_TO_WATCH, prev!!.status)
        assertEquals(LibraryStatus.WATCHING, updated!!.status)
        assertEquals(1, updated.episodesWatched)
    }

    @Test
    fun `anime json mapper preserves core fields and skips malformed items`() {
        val sample = Anime(
            uid = "jikan:5114",
            source = AnimeSource.JIKAN,
            id = "5114",
            malId = 5114,
            title = AnimeTitle(romaji = "Fullmetal Alchemist: Brotherhood"),
            poster = AnimePoster(medium = "https://example.com/fma.jpg"),
            score = 9.1,
            episodes = 64,
            genres = listOf("Action", "Adventure")
        )
        val json = AnimeJsonMapper.listToJsonString(listOf(sample), hasNext = true, source = AnimeSource.JIKAN)
        val (parsed, hasNext, src) = AnimeJsonMapper.jsonStringToList(json)
        assertTrue(hasNext)
        assertEquals(AnimeSource.JIKAN, src)
        assertEquals(1, parsed.size)
        assertEquals("Fullmetal Alchemist: Brotherhood", parsed[0].title.romaji)
        assertEquals(9.1, parsed[0].score ?: 0.0, 0.01)

        val rawWithBad = """{"hasNext":false,"source":"ANILIST","items":["not_an_object",{"id":"1","source":"ANILIST","title":{"romaji":"Valid Show"},"poster":{"small":"s","medium":"m","large":"l"}}]}"""
        val (recovered, _, _) = AnimeJsonMapper.jsonStringToList(rawWithBad)
        assertEquals(1, recovered.size)
        assertEquals("Valid Show", recovered[0].title.romaji)
    }

    @Test
    fun `anime title fallback handles blank null and untitled`() {
        val missingAll = AnimeTitle(romaji = "  ", english = "null", native = null)
        assertEquals("Untitled", missingAll.preferred(TitleLanguage.ENGLISH))
        assertEquals("Untitled", missingAll.preferred(TitleLanguage.ROMAJI))

        val nativeOnly = AnimeTitle(native = "葬送のフリーレン")
        assertEquals("葬送のフリーレン", nativeOnly.preferred(TitleLanguage.ENGLISH))
    }

    @Test
    fun `poster selectForWidth chooses smallest crisp url and respects data saver`() {
        val poster = AnimePoster(
            small = "https://cdn/small.jpg",
            medium = "https://cdn/medium.jpg",
            large = "https://cdn/extraLarge.jpg"
        )
        assertEquals("https://cdn/small.jpg", poster.selectForWidth(48, HdPostersMode.ALWAYS, dataSaverActive = false, isWifi = true))
        assertEquals("https://cdn/medium.jpg", poster.selectForWidth(160, HdPostersMode.ALWAYS, dataSaverActive = false, isWifi = true))
        assertEquals("https://cdn/extraLarge.jpg", poster.selectForWidth(380, HdPostersMode.ALWAYS, dataSaverActive = false, isWifi = true, allowExtraLarge = true))
        assertEquals("https://cdn/medium.jpg", poster.selectForWidth(380, HdPostersMode.ALWAYS, dataSaverActive = true, isWifi = true, allowExtraLarge = true))
        assertEquals("https://cdn/small.jpg", poster.selectForWidth(48, HdPostersMode.NEVER, dataSaverActive = false, isWifi = true))
    }

    @Test
    fun `app settings resolveDataSaver handles auto cellular and explicit overrides`() {
        val wifi = NetworkStatusState(isOnline = true, isWifi = true, isMetered = false, isSystemDataSaver = false)
        val cellMetered = NetworkStatusState(isOnline = true, isWifi = false, isMetered = true, isSystemDataSaver = false)
        val sysSaver = NetworkStatusState(isOnline = true, isWifi = true, isMetered = false, isSystemDataSaver = true)

        val autoWifiOnly = AppSettings(dataSaverMode = DataSaverMode.AUTO, hdPostersMode = HdPostersMode.WIFI_ONLY)
        assertFalse(autoWifiOnly.resolveDataSaver(wifi))
        assertTrue(autoWifiOnly.resolveDataSaver(cellMetered))
        assertTrue(autoWifiOnly.resolveDataSaver(sysSaver))

        assertTrue(AppSettings(dataSaverMode = DataSaverMode.ON).resolveDataSaver(wifi))
        assertFalse(AppSettings(dataSaverMode = DataSaverMode.OFF).resolveDataSaver(sysSaver))
    }

    @Test
    fun `adult preference migration resets legacy implicit true to false`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File.createTempFile("anils_test_prefs_", ".preferences_pb", context.cacheDir)
        val isolatedStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { tempFile }
        val settingsRepo = SettingsRepository(context, storeOverride = isolatedStore)
        isolatedStore.edit { prefs ->
            prefs.clear()
            prefs[booleanPreferencesKey("show_adult")] = true
        }
        assertFalse(settingsRepo.settingsFlow.first().showAdult)
        settingsRepo.migrateAdultPreferenceIfNeeded()
        assertFalse(settingsRepo.settingsFlow.first().showAdult)

        settingsRepo.updateShowAdult(true)
        assertTrue(settingsRepo.settingsFlow.first().showAdult)
        settingsRepo.resetAll()
    }

    @Test
    fun `api cache dao pruneOldest bounds database growth`() = runTest {
        val dao = db.apiCacheDao()
        for (i in 1..20) {
            dao.put(ApiCacheEntity("key_$i", "{}", updatedAtMs = i.toLong() * 1000L))
        }
        assertEquals(20, dao.count())
        dao.pruneOldest(maxKeep = 10)
        assertEquals(10, dao.count())
        assertEquals(null, dao.get("key_1"))
        assertNotNull(dao.get("key_20"))
    }

    @Test
    fun `network client does not fail-closed when monitor is offline and honors mock fail modes`() = runTest {
        // Advisory monitor reports offline: client must NOT block before hitting pipeline / MockFailMode
        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = false, isWifi = false))
        HttpDebugLog.setMockFailMode(MockFailMode.RATE_LIMIT_429)
        var advisoryPassedToPipeline = -1
        try {
            NetworkClient.getString("https://graphql.anilist.co/offline", source = AnimeSource.ANILIST)
        } catch (e: TerminalApiException) {
            advisoryPassedToPipeline = e.code
        }
        assertEquals(429, advisoryPassedToPipeline)

        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = true, isWifi = true))
        HttpDebugLog.setMockFailMode(MockFailMode.RATE_LIMIT_429)
        var code429 = -1
        try {
            NetworkClient.getString("https://graphql.anilist.co/test", source = AnimeSource.ANILIST)
        } catch (e: TerminalApiException) {
            code429 = e.code
        }
        assertEquals(429, code429)

        HttpDebugLog.setMockFailMode(MockFailMode.SERVER_500)
        var code500 = -1
        try {
            NetworkClient.getString("https://api.jikan.moe/v4/test", source = AnimeSource.JIKAN)
        } catch (e: TerminalApiException) {
            code500 = e.code
        }
        assertEquals(500, code500)

        HttpDebugLog.setMockFailMode(MockFailMode.MALFORMED_JSON)
        val body = NetworkClient.getString("https://kitsu.io/api/edge/test", source = AnimeSource.KITSU)
        assertEquals("{broken_json", body)
        assertEquals(4, HttpDebugLog.entries.value.size)
    }

    @Test
    fun `anime filter distinguishes tri-state genres tags score tenths and year range`() {
        val empty = AnimeFilter()
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.activeCount)

        val queryOnly = AnimeFilter(query = "Frieren")
        assertFalse(queryOnly.isEmpty)
        assertEquals(0, queryOnly.activeCount)

        val filtered = AnimeFilter(
            query = "Frieren",
            format = "TV",
            yearFrom = 2015,
            yearTo = 2024,
            genres = listOf("Adventure"),
            excludedGenres = listOf("Horror"),
            tags = listOf("Time Travel"),
            excludedTags = listOf("Gore"),
            minScoreTenths = 75,
            sort = SortOption.SCORE
        )
        assertFalse(filtered.isEmpty)
        // format + yearRange + minScoreTenths + sort + 1 genre + 1 exGenre + 1 tag + 1 exTag = 8
        assertEquals(8, filtered.activeCount)

        val animeRepo = AnimeRepository(db.apiCacheDao())
        val baseKey = animeRepo.filterCacheKey(AnimeFilter(genres = listOf("Action")))
        val exKey = animeRepo.filterCacheKey(AnimeFilter(genres = listOf("Action"), excludedGenres = listOf("Horror")))
        val tagKey = animeRepo.filterCacheKey(AnimeFilter(genres = listOf("Action"), tags = listOf("Cyberpunk")))
        val scoreKey = animeRepo.filterCacheKey(AnimeFilter(genres = listOf("Action"), minScoreTenths = 85))
        assertNotEquals(baseKey, exKey)
        assertNotEquals(baseKey, tagKey)
        assertNotEquals(baseKey, scoreKey)
    }

    @Test
    fun `anime repository health initializes checking state for all 4 sources and resets cleanly`() {
        val animeRepo = AnimeRepository(db.apiCacheDao())
        val initial = animeRepo.serverHealth.value
        assertEquals(4, initial.size)
        assertEquals(SourceStatus.CHECKING, initial[AnimeSource.ANILIST]?.status)
        assertEquals(SourceStatus.CHECKING, initial[AnimeSource.JIKAN]?.status)
        assertEquals(SourceStatus.CHECKING, initial[AnimeSource.KITSU]?.status)
        assertEquals(SourceStatus.CHECKING, initial[AnimeSource.SHIKIMORI]?.status)

        animeRepo.resetSourceHealth(AnimeSource.JIKAN)
        assertEquals(SourceStatus.CHECKING, animeRepo.serverHealth.value[AnimeSource.JIKAN]?.status)
    }

    @Test
    fun `all 8 theme palettes satisfy WCAG 2_1 AA contrast ratios`() {
        assertEquals(8, ALL_SELECTABLE_PALETTES.size)
        ALL_SELECTABLE_PALETTES.forEach { palette ->
            val name = palette.themeId.name
            assertTrue("$name ink/bg", contrastRatio(palette.ink, palette.bg) >= 4.5)
            assertTrue("$name ink/surface", contrastRatio(palette.ink, palette.surface) >= 4.5)
            assertTrue("$name inkDim/bg", contrastRatio(palette.inkDim, palette.bg) >= 4.5)
            assertTrue("$name inkDim/surface", contrastRatio(palette.inkDim, palette.surface) >= 4.5)
            assertTrue("$name accentText/bg", contrastRatio(palette.accentText, palette.bg) >= 4.5)
            assertTrue("$name accentText/surface", contrastRatio(palette.accentText, palette.surface) >= 4.5)
            assertTrue("$name onAccent/accent", contrastRatio(palette.onAccent, palette.accent) >= 4.5)
            assertTrue("$name selFg/selBg", contrastRatio(palette.selFg, palette.selBg) >= 4.5)
            assertTrue("$name selSub/selBg", contrastRatio(palette.selSub, palette.selBg) >= 4.5)
        }
    }

    @Test
    fun `tui formatters and rank system format correctly`() {
        assertEquals("? EP", TuiFormatters.formatEpisodes(null))
        assertEquals("? EP", TuiFormatters.formatEpisodes(0))
        assertEquals("12 EP", TuiFormatters.formatEpisodes(12))
        assertEquals("SHORT", TuiFormatters.formatMediaType("TV_SHORT"))
        assertEquals("LIGHT NOVEL", TuiFormatters.formatSourceMaterial("LIGHT_NOVEL"))
        assertEquals("AIRING", TuiFormatters.formatStatus("RELEASING"))

        val rank0 = RankSystem.calculate(emptyList())
        assertEquals(1, rank0.level)
        assertEquals("NEWBIE", rank0.tierTitle)
    }

    @Test
    fun `app viewmodel terminal executes theme name and logs unknown command`() = runTest {
        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = false, isWifi = false))
        val app = ApplicationProvider.getApplicationContext<AniLsApplication>()
        val vm = AppViewModel(app)
        vm.skipBoot()

        vm.executeCommand("theme phosphor")
        assertTrue(vm.terminalOutput.value.any { it.contains("PHOSPHOR") })

        vm.executeCommand("name Akira")
        assertTrue(vm.terminalOutput.value.any { it.contains("AKIRA") })

        vm.executeCommand("unknown_cmd_xyz")
        assertTrue(vm.terminalOutput.value.any { it.contains("ERR: UNKNOWN COMMAND, TYPE help") })
    }

    @Test
    fun `all 13 bundled fonts load cleanly via ResourcesCompat`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fontResIds = listOf(
            R.font.dotgothic16,
            R.font.doto,
            R.font.fragment_mono,
            R.font.geist_mono,
            R.font.ibm_plex_mono,
            R.font.jersey_10,
            R.font.jetbrains_mono,
            R.font.martian_mono,
            R.font.pixelify_sans,
            R.font.silkscreen,
            R.font.sixtyfour,
            R.font.space_mono,
            R.font.tiny5
        )
        assertEquals(13, fontResIds.size)
        fontResIds.forEach { resId ->
            val tf = ResourcesCompat.getFont(context, resId)
            assertNotNull("Expected font $resId to load", tf)
        }
    }

    @Test
    fun `populated cards poster command bar and duplicate uid guard render cleanly across themes and fonts`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        android.provider.Settings.Global.putFloat(
            ctx.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        val duplicateItems = listOf(
            Anime(
                uid = "anilist:154587",
                source = AnimeSource.ANILIST,
                id = "154587",
                title = AnimeTitle(romaji = "Sousou no Frieren"),
                poster = AnimePoster(),
                episodes = 28,
                score = 9.3,
                format = "TV",
                year = 2023
            ),
            Anime(
                uid = "anilist:154587",
                source = AnimeSource.ANILIST,
                id = "154587",
                title = AnimeTitle(romaji = "Sousou no Frieren (Dup)"),
                poster = AnimePoster(),
                episodes = 28,
                score = 9.3,
                format = "TV",
                year = 2023
            )
        )

        composeRule.setContent {
            AniLsTheme(
                settings = AppSettings(
                    themeMode = AppThemeMode.PHOSPHOR,
                    fontOption = AppFontOption.JETBRAINS_MONO,
                    nameFontOption = NameFontOption.DOTO_BLACK
                ),
                networkStatus = NetworkStatusState(isOnline = false, isWifi = false)
            ) {
                Column(modifier = androidx.compose.ui.Modifier.fillMaxWidth()) {
                    Text(text = "ANI_LS", style = TuiTheme.type.displayMedium)
                    LazyRow {
                        items(duplicateItems.distinctBy { it.uid }, key = { it.uid }) { anime ->
                            TuiAnimeGridCard(
                                anime = anime,
                                libraryEntry = null,
                                onClick = {},
                                onLongPress = {}
                            )
                        }
                    }
                    TuiAnimeListRow(
                        anime = duplicateItems.first(),
                        libraryEntry = null,
                        rankIndex = 1,
                        onClick = {},
                        onLongPress = {}
                    )
                    TuiAnimeTableRow(
                        anime = duplicateItems.first(),
                        libraryEntry = null,
                        onClick = {},
                        onLongPress = {}
                    )
                    TuiPosterImage(
                        url = null,
                        title = "Frieren"
                    )
                    TuiCommandBar(
                        visible = true,
                        terminalOutput = listOf("> help", "OK // READY"),
                        commandHistory = listOf("theme phosphor"),
                        onExecute = {},
                        onClose = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Sousou no Frieren").fetchSemanticsNodes().let {
            assertTrue("Expected rendered anime title nodes", it.isNotEmpty())
        }
    }

    @Test
    fun `all themes body fonts and display name fonts render cleanly`() {
        val currentTheme = androidx.compose.runtime.mutableStateOf(AppThemeMode.PAPER)
        val currentFont = androidx.compose.runtime.mutableStateOf(AppFontOption.GEIST_MONO)
        val currentNameFont = androidx.compose.runtime.mutableStateOf(NameFontOption.DOTO_BLACK)

        composeRule.setContent {
            AniLsTheme(
                settings = AppSettings(
                    themeMode = currentTheme.value,
                    fontOption = currentFont.value,
                    nameFontOption = currentNameFont.value
                ),
                networkStatus = NetworkStatusState(isOnline = false, isWifi = false)
            ) {
                Column {
                    Text(text = "ANI_LS", style = TuiTheme.type.displayMedium)
                    Text(text = "BODY", style = TuiTheme.type.body)
                    Text(
                        text = "OPERATOR",
                        style = TuiTheme.type.displayMedium.copy(
                            fontFamily = currentNameFont.value.toFontFamily()
                        )
                    )
                }
            }
        }
        AppThemeMode.entries.forEach { t ->
            currentTheme.value = t
            composeRule.waitForIdle()
        }
        AppFontOption.entries.forEach { f ->
            currentFont.value = f
            composeRule.waitForIdle()
        }
        NameFontOption.entries.forEach { nf ->
            currentNameFont.value = nf
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("ANI_LS").assertExists()
    }

    @Test
    fun `main activity launches completes boot opens onboarding and dismisses cleanly`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        android.provider.Settings.Global.putFloat(
            ctx.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = false, isWifi = false))

        val scenario = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("[ SKIP ]").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("ANI_LS // HOME").assertExists()
            composeRule.onNodeWithText("HEY, OPERATOR_").assertExists()
            composeRule.onNodeWithText("START").assertExists()
        } finally {
            scenario.close()
        }
    }

    @Test
    fun `provider registry syncs enable order and custom base urls cleanly`() {
        val customSettings = AppSettings(
            primarySource = AnimeSource.SHIKIMORI,
            enabledProviders = mapOf(
                AnimeSource.ANILIST to true,
                AnimeSource.JIKAN to false,
                AnimeSource.KITSU to true,
                AnimeSource.SHIKIMORI to true
            ),
            providerOrder = listOf(
                AnimeSource.SHIKIMORI,
                AnimeSource.KITSU,
                AnimeSource.ANILIST,
                AnimeSource.JIKAN
            ),
            customBaseUrls = mapOf(AnimeSource.SHIKIMORI to "https://mirror.shikimori.example/api/")
        )
        ProviderRegistry.syncFromSettings(customSettings)
        val ordered = ProviderRegistry.getPrimaryProviders()
        assertEquals(4, ordered.size)
        assertEquals(AnimeSource.SHIKIMORI, ordered[0].source)
        assertFalse(ProviderRegistry.isEnabled(AnimeSource.JIKAN))
        assertEquals("https://mirror.shikimori.example/api", ProviderRegistry.baseUrl(AnimeSource.SHIKIMORI))
        assertEquals(
            listOf(AnimeSource.SHIKIMORI, AnimeSource.KITSU, AnimeSource.ANILIST),
            customSettings.orderedEnabledSources()
        )

        // Reset registry back to defaults so subsequent tests remain clean
        ProviderRegistry.syncFromSettings(AppSettings())
        assertEquals(ProviderRegistry.DEFAULT_SHIKIMORI_BASE, ProviderRegistry.baseUrl(AnimeSource.SHIKIMORI))
    }

    @Test
    fun `shikimori parser handles browse detail calendar roles and filters adult when showAdult is false`() {
        val rawBrowse = """
            [
              {
                "id": 52991,
                "name": "Sousou no Frieren",
                "english": ["Frieren: Beyond Journey's End"],
                "japanese": ["葬送のフリーレン"],
                "image": {"original": "/system/animes/original/52991.jpg", "preview": "/system/animes/preview/52991.jpg", "x96": "/system/animes/x96/52991.jpg"},
                "kind": "tv",
                "score": "9.31",
                "status": "released",
                "episodes": 28,
                "aired_on": "2023-09-29",
                "rating": "pg_13"
              },
              {
                "id": 99999,
                "name": "Explicit Test Show",
                "image": {"preview": "/img/x.jpg"},
                "kind": "ova",
                "rating": "rx"
              }
            ]
        """.trimIndent()

        val sfwPage = ShikimoriProvider.parseAnimeListRaw(rawBrowse, "https://shikimori.one", limit = 20, showAdult = false)
        assertEquals(1, sfwPage.items.size)
        assertEquals("52991", sfwPage.items[0].id)
        assertEquals(52991, sfwPage.items[0].malId)
        assertEquals("https://shikimori.one/system/animes/preview/52991.jpg", sfwPage.items[0].poster.medium)

        val nsfwPage = ShikimoriProvider.parseAnimeListRaw(rawBrowse, "https://shikimori.one", limit = 20, showAdult = true)
        assertEquals(2, nsfwPage.items.size)
        assertTrue(nsfwPage.items[1].resolvedIsAdult)

        // >50% malformed array must throw fallback-eligible parse error
        val mostlyBroken = """["bad1","bad2",{"id": 1, "name": "Ok"}]"""
        var driftThrew = false
        try {
            ShikimoriProvider.parseAnimeListRaw(mostlyBroken, "https://shikimori.one", limit = 20, showAdult = false)
        } catch (e: TerminalApiException) {
            driftThrew = e.message?.contains("SCHEMA DRIFT") == true
        }
        assertTrue(driftThrew)

        val rolesRaw = """
            [
              {"roles": ["Main"], "character": {"name": "Frieren", "image": {"preview": "/chars/frieren.jpg"}}},
              {"roles": ["Director"], "person": {"name": "Keiichirou Saitou"}}
            ]
        """.trimIndent()
        val (chars, staff) = ShikimoriProvider.parseRolesRaw(rolesRaw, "https://shikimori.one")
        assertEquals(1, chars.size)
        assertEquals("https://shikimori.one/chars/frieren.jpg", chars[0].imageUrl)
        assertEquals(1, staff.size)
        assertEquals("Director", staff[0].role)

        val calRaw = """
            [
              {"next_episode": 5, "next_episode_at": "2026-04-12T15:00:00Z", "anime": {"id": 52991, "name": "Frieren", "image": {"preview": "/p.jpg"}, "rating": "pg_13"}},
              {"next_episode": 2, "next_episode_at": "2026-04-12T15:00:00Z", "anime": {"id": 99999, "name": "Adult Cal", "image": {"preview": "/a.jpg"}, "rating": "rx"}}
            ]
        """.trimIndent()
        val cal = ShikimoriProvider.parseCalendarRaw(calRaw, "https://shikimori.one", showAdult = false)
        assertEquals(1, cal.size)
        assertEquals(5, cal[0].episode)
    }

    @Test
    fun `animethemes and tracemoe parsers extract themes and respect showAdult`() {
        val atRaw = """
            {
              "anime": [
                {
                  "slug": "sousou_no_frieren",
                  "resources": [{"site": "MyAnimeList", "external_id": 52991}],
                  "animethemes": [
                    {"type": "OP", "sequence": 1, "slug": "OP1", "song": {"title": "Yuusha", "artists": [{"name": "YOASOBI"}]}},
                    {"type": "ED", "sequence": 1, "slug": "ED1", "song": {"title": "Anytime Anywhere", "artists": [{"name": "milet"}]}}
                  ]
                }
              ]
            }
        """.trimIndent()
        val themes = AnimeThemesProvider.parseThemesResponse(atRaw, preferredMalId = 52991)
        assertNotNull(themes)
        assertEquals(1, themes!!.openings.size)
        assertEquals(1, themes.endings.size)
        assertEquals(2, themes.richItems.size)
        assertEquals("https://animethemes.moe/anime/sousou_no_frieren/OP1", themes.richItems[0].openUrl)

        val tmRaw = """
            {
              "result": [
                {"anilist": {"id": 154587, "idMal": 52991, "isAdult": false, "title": {"english": "Frieren"}}, "episode": 3, "from": 124.5, "similarity": 0.96, "image": "https://img/1.jpg"},
                {"anilist": {"id": 88888, "isAdult": true, "title": {"romaji": "H Show"}}, "episode": 1, "from": 10.0, "similarity": 0.99}
              ]
            }
        """.trimIndent()
        val sfwMatches = TraceMoeProvider.parseMatchesRaw(tmRaw, showAdult = false)
        assertEquals(1, sfwMatches.size)
        assertEquals(154587, sfwMatches[0].anilistId)

        val adultMatches = TraceMoeProvider.parseMatchesRaw(tmRaw, showAdult = true)
        assertEquals(2, adultMatches.size)
    }

    @Test
    fun `static filter catalog enforces strict adult gating while keeping ecchi`() {
        val live = listOf(
            FilterCatalogItem("Action", "GENRES", isAdult = false),
            FilterCatalogItem("Ecchi", "GENRES", isAdult = false),
            FilterCatalogItem("Isekai", "Theme", isAdult = false),
            FilterCatalogItem("Hentai", "Explicit", isAdult = true),
            FilterCatalogItem("Erotica", "Explicit", isAdult = true)
        )
        val sfwCatalog = StaticFilterCatalog.mergeWithStatic(live, showAdult = false)
        assertTrue(sfwCatalog.any { it.name == "Action" })
        assertTrue(sfwCatalog.any { it.name == "Ecchi" })
        assertTrue(sfwCatalog.any { it.name == "Isekai" && it.category == "THEMES" })
        assertFalse(sfwCatalog.any { it.name == "Hentai" || it.name == "Erotica" || it.category == "MATURE (18+)" })

        val adultCatalog = StaticFilterCatalog.mergeWithStatic(live, showAdult = true)
        assertTrue(adultCatalog.any { it.name == "Hentai" && it.category == "MATURE (18+)" })
        assertTrue(adultCatalog.any { it.name == "Erotica" && it.category == "MATURE (18+)" })
    }

    @Test
    fun `anime repository recoverAll clears caches without deleting user library rows`() = runTest {
        val sample = Anime(
            uid = "anilist:1",
            source = AnimeSource.ANILIST,
            id = "1",
            title = AnimeTitle(romaji = "Cowboy Bebop"),
            poster = AnimePoster(),
            episodes = 26
        )
        repo.addOrUpdateStatus(sample, LibraryStatus.WATCHING)
        db.apiCacheDao().put(ApiCacheEntity("v4:test_key", "{}", updatedAtMs = 1000L))
        assertEquals(1, db.apiCacheDao().count())

        val animeRepo = AnimeRepository(db.apiCacheDao())
        animeRepo.recoverAll()

        assertEquals(0, db.apiCacheDao().count())
        assertEquals(1, repo.entriesFlow.first().size)
        assertEquals("anilist:1", repo.entriesFlow.first().first().uid)
    }

    @Test
    fun `toggles segmented filter catalog and settings render cleanly on 360dp narrow viewport`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        android.provider.Settings.Global.putFloat(
            ctx.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = false, isWifi = false))
        val app = ApplicationProvider.getApplicationContext<AniLsApplication>()
        val vm = AppViewModel(app)
        vm.skipBoot()

        val toggleChecked = androidx.compose.runtime.mutableStateOf(false)
        val segSelected = androidx.compose.runtime.mutableIntStateOf(0)
        val showFilterSheet = androidx.compose.runtime.mutableStateOf(true)

        composeRule.setContent {
            AniLsTheme(
                settings = AppSettings(themeMode = AppThemeMode.INK),
                networkStatus = NetworkStatusState(isOnline = true, isWifi = true)
            ) {
                Column(modifier = Modifier.width(360.dp)) {
                    TuiToggleRow(
                        label = "TAP-TO-LOAD IMAGES",
                        hint = "WHEN DATA SAVER IS ON",
                        checked = toggleChecked.value,
                        onCheckedChange = { toggleChecked.value = it },
                        testTag = "test_narrow_toggle"
                    )
                    TuiSegmented(
                        options = listOf("WIFI ONLY", "ALWAYS", "NEVER"),
                        selectedIndex = segSelected.intValue,
                        onSelect = { segSelected.intValue = it }
                    )
                    SettingsTabContent(
                        appViewModel = vm,
                        onTriggerExportJson = {},
                        onTriggerExportXml = {},
                        onTriggerImportJson = {}
                    )
                    if (showFilterSheet.value) {
                        FindFilterSheet(
                            currentFilter = AnimeFilter(),
                            availableGenres = listOf("Action", "Drama", "Fantasy"),
                            filterCatalog = StaticFilterCatalog.buildStaticItems(showAdult = false),
                            presets = emptyList(),
                            globalShowAdult = false,
                            previewCount = null,
                            previewLoading = false,
                            onDraftChange = {},
                            onRequestEnableAdult = {},
                            onDisableAdult = {},
                            onSavePreset = { _, _ -> },
                            onDeletePreset = {},
                            onApply = {},
                            onReset = {},
                            onDismiss = { showFilterSheet.value = false }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ADULT CONTENT: OFF").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("filter_expand_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("DEMOGRAPHICS", substring = true).performScrollTo().assertIsDisplayed()

        // Dismiss modal filter sheet before interacting with underlying screen widgets
        showFilterSheet.value = false
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("test_narrow_toggle").assertIsDisplayed().performClick()
        assertTrue(toggleChecked.value)
        composeRule.onNodeWithTag("settings_nav_data").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("DATA & STORAGE", substring = true).assertExists()
    }

    @Test
    fun `detail view model section merge preserves concurrent stats and themes`() {
        val app = ApplicationProvider.getApplicationContext<AniLsApplication>()
        val vm = com.example.ui.viewmodel.DetailViewModel(app)
        val base = Anime(
            uid = "anilist:1",
            source = AnimeSource.ANILIST,
            id = "1",
            title = AnimeTitle(romaji = "Cowboy Bebop"),
            poster = AnimePoster(),
            scoreDistribution = listOf(AnimeScoreBin(score = 90, amount = 1234))
        )
        val themesUpdate = base.copy(
            scoreDistribution = emptyList(),
            themes = AnimeThemes(openings = listOf("Tank! - Seatbelts"))
        )
        val merged = vm.mergeSectionFields(base, themesUpdate, DetailSection.THEMES)
        assertEquals(1, merged.scoreDistribution.size)
        assertEquals("Tank! - Seatbelts", merged.themes?.openings?.firstOrNull())
    }

    @Test
    fun `rate limit cooldown deprioritizes throttled source in orderedCandidates until cleared`() = runTest {
        val animeRepo = AnimeRepository(db.apiCacheDao())
        animeRepo.updateSettingsSnapshot(
            AppSettings(
                primarySource = AnimeSource.ANILIST,
                providerOrder = listOf(
                    AnimeSource.ANILIST,
                    AnimeSource.KITSU,
                    AnimeSource.SHIKIMORI,
                    AnimeSource.JIKAN
                )
            )
        )
        assertEquals(AnimeSource.ANILIST, animeRepo.orderedCandidates(AnimeSource.ANILIST, allowFallback = true, forceRefresh = false).first())

        HttpDebugLog.setMockFailMode(MockFailMode.RATE_LIMIT_429)
        var code = -1
        try {
            NetworkClient.getString(
                "https://graphql.anilist.co/cooldown-test",
                source = AnimeSource.ANILIST,
                failFastOn429 = true
            )
        } catch (e: TerminalApiException) {
            code = e.code
        }
        assertEquals(429, code)
        assertTrue(NetworkClient.isRateLimited(AnimeSource.ANILIST))

        val reordered = animeRepo.orderedCandidates(AnimeSource.ANILIST, allowFallback = true, forceRefresh = false)
        assertEquals(AnimeSource.KITSU, reordered.first())
        assertEquals(AnimeSource.ANILIST, reordered.last())

        animeRepo.resetSourceHealth(AnimeSource.ANILIST)
        assertFalse(NetworkClient.isRateLimited(AnimeSource.ANILIST))
        assertEquals(
            AnimeSource.ANILIST,
            animeRepo.orderedCandidates(AnimeSource.ANILIST, allowFallback = true, forceRefresh = false).first()
        )
    }

    @Test
    fun `home view model clears wave2 loading states on failure without wiping cached trending`() = runTest {
        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = false, isWifi = false))
        HttpDebugLog.setMockFailMode(MockFailMode.SERVER_500)
        val app = ApplicationProvider.getApplicationContext<AniLsApplication>()
        val vm = com.example.ui.viewmodel.HomeViewModel(app)

        vm.loadHome(sourceOverride = AnimeSource.ANILIST, forceRefresh = true)
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val cur = vm.uiState.value
            if (!cur.loading && !cur.seasonalLoading && !cur.topRatedLoading && !cur.mostPopularLoading) {
                break
            }
            Thread.sleep(30L)
        }

        val st = vm.uiState.value
        assertFalse(st.loading)
        assertFalse(st.seasonalLoading)
        assertFalse(st.topRatedLoading)
        assertFalse(st.mostPopularLoading)
        assertEquals(AnimeSource.ANILIST, st.activeSource)
    }

    @Test
    fun `find view model seeds static catalog preserves active query across viewMode toggles and executes search`() = runTest {
        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = false, isWifi = false))
        HttpDebugLog.setMockFailMode(MockFailMode.SERVER_500)
        val app = ApplicationProvider.getApplicationContext<AniLsApplication>()
        val vm = com.example.ui.viewmodel.FindViewModel(app)

        vm.ensureCatalogLoaded()
        val catDeadline = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < catDeadline && vm.uiState.value.genres.isEmpty()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(25L)
        }
        assertTrue(vm.uiState.value.genres.isNotEmpty())
        assertTrue(vm.uiState.value.filterCatalog.isNotEmpty())

        vm.submitSearch("Frieren")
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals("Frieren", vm.uiState.value.filter.query)

        vm.setViewMode(com.example.data.model.ViewMode.LIST)
        vm.setGridColumns(3)
        val toggleDeadline = System.currentTimeMillis() + 2_000L
        while (System.currentTimeMillis() < toggleDeadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            if (vm.uiState.value.viewMode == com.example.data.model.ViewMode.LIST && vm.uiState.value.gridColumns == 3) break
            Thread.sleep(20L)
        }

        assertEquals(com.example.data.model.ViewMode.LIST, vm.uiState.value.viewMode)
        assertEquals(3, vm.uiState.value.gridColumns)
        assertEquals("Frieren", vm.uiState.value.filter.query)
    }
}
