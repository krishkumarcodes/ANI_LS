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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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

        // Inject a malformed record alongside a valid record and verify valid item survives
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
    fun `anime filter distinguishes search query and sort modes`() {
        val empty = com.example.data.model.AnimeFilter()
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.activeCount)

        val queryOnly = com.example.data.model.AnimeFilter(query = "Frieren")
        assertTrue(!queryOnly.isEmpty)
        assertEquals(0, queryOnly.activeCount)

        val filtered = com.example.data.model.AnimeFilter(
            query = "Frieren",
            format = "TV",
            genres = listOf("Adventure"),
            sort = com.example.data.model.SortOption.SCORE
        )
        assertTrue(!filtered.isEmpty)
        assertEquals(3, filtered.activeCount)
    }

    @Test
    fun `anime repository health reset initializes unknown state`() {
        val animeRepo = AnimeRepository(db.apiCacheDao())
        val initial = animeRepo.serverHealth.value
        assertEquals(3, initial.size)
        assertEquals(null, initial[AnimeSource.ANILIST])
        assertEquals(null, initial[AnimeSource.JIKAN])
        assertEquals(null, initial[AnimeSource.KITSU])
    }
}
