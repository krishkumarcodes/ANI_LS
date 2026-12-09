package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AniLsDatabase
import com.example.data.model.Anime
import com.example.data.model.AnimePoster
import com.example.data.model.AnimeSource
import com.example.data.model.AnimeTitle
import com.example.data.model.LibraryStatus
import com.example.data.repository.AnimeJsonMapper
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
    fun `anime json mapper preserves core fields`() {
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
        val animeRepo = com.example.data.repository.AnimeRepository(db.apiCacheDao())
        val initial = animeRepo.serverHealth.value
        assertEquals(3, initial.size)
        assertEquals(null, initial[AnimeSource.ANILIST])
        assertEquals(null, initial[AnimeSource.JIKAN])
        assertEquals(null, initial[AnimeSource.KITSU])
    }
}
