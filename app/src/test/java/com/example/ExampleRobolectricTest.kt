package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.HttpDebugLog
import com.example.data.api.MockFailMode
import com.example.data.api.NetworkClient
import com.example.data.api.NetworkMonitor
import com.example.data.api.TerminalApiException
import com.example.data.local.AniLsDatabase
import com.example.data.local.ApiCacheEntity
import com.example.data.model.Anime
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeTitle
import com.example.data.model.AppSettings
import com.example.data.model.DataSaverMode
import com.example.data.model.HdPostersMode
import com.example.data.model.LibraryStatus
import com.example.data.model.NetworkStatusState
import com.example.data.model.TitleLanguage
import com.example.data.repository.AnimeJsonMapper
import com.example.data.repository.AnimeRepository
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.example.data.local.SettingsRepository
import java.io.File
import com.example.data.model.AnimeFilter
import com.example.data.model.SortOption
import com.example.data.model.SourceStatus
import com.example.ui.components.RankSystem
import com.example.ui.components.TuiFormatters
import com.example.ui.theme.ALL_SELECTABLE_PALETTES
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

    private lateinit var db: AniLsDatabase
    private lateinit var repo: LibraryRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NetworkMonitor.init(context)
        HttpDebugLog.setMockFailMode(MockFailMode.OFF)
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
    fun `network client handles offline fast-fail and mock fail modes with logging`() = runTest {
        NetworkMonitor.setStatusForTest(NetworkStatusState(isOnline = false, isWifi = false))
        var offlineCode = -1
        try {
            NetworkClient.getString("https://graphql.anilist.co/offline", source = AnimeSource.ANILIST)
        } catch (e: TerminalApiException) {
            offlineCode = e.code
        }
        assertEquals(0, offlineCode)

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
    fun `anime repository health initializes checking state and resets cleanly`() {
        val animeRepo = AnimeRepository(db.apiCacheDao())
        val initial = animeRepo.serverHealth.value
        assertEquals(3, initial.size)
        assertEquals(SourceStatus.CHECKING, initial[AnimeSource.ANILIST]?.status)
        assertEquals(SourceStatus.CHECKING, initial[AnimeSource.JIKAN]?.status)
        assertEquals(SourceStatus.CHECKING, initial[AnimeSource.KITSU]?.status)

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
}
