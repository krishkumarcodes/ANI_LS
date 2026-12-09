package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library_entries ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<LibraryEntryEntity>>

    @Query("SELECT * FROM library_entries WHERE uid = :uid LIMIT 1")
    fun observeByUid(uid: String): Flow<LibraryEntryEntity?>

    @Query("SELECT * FROM library_entries WHERE uid = :uid LIMIT 1")
    suspend fun getByUid(uid: String): LibraryEntryEntity?

    @Query("SELECT * FROM library_entries ORDER BY updatedAt DESC")
    suspend fun getAllOnce(): List<LibraryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: LibraryEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<LibraryEntryEntity>)

    @Query("DELETE FROM library_entries WHERE uid = :uid")
    suspend fun deleteByUid(uid: String)

    @Query("DELETE FROM library_entries")
    suspend fun deleteAll()
}

@Dao
interface RecentSearchDao {
    @Query("SELECT * FROM recent_searches ORDER BY timestamp DESC LIMIT 10")
    fun observeRecent(): Flow<List<RecentSearchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: RecentSearchEntity)

    @Query("DELETE FROM recent_searches")
    suspend fun clearAll()
}

@Dao
interface WatchActivityDao {
    @Query("SELECT * FROM watch_activity ORDER BY dateIso DESC LIMIT 120")
    fun observeRecentActivity(): Flow<List<WatchActivityEntity>>

    @Query("SELECT * FROM watch_activity")
    suspend fun getAllOnce(): List<WatchActivityEntity>

    @Query("SELECT * FROM watch_activity WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getByDate(dateIso: String): WatchActivityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(activity: WatchActivityEntity)

    @Query("DELETE FROM watch_activity")
    suspend fun deleteAll()
}

@Dao
interface ApiCacheDao {
    @Query("SELECT * FROM api_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): ApiCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: ApiCacheEntity)

    @Query("DELETE FROM api_cache WHERE cacheKey NOT IN (SELECT cacheKey FROM api_cache ORDER BY updatedAtMs DESC LIMIT :maxKeep)")
    suspend fun pruneOldest(maxKeep: Int = 150)

    @Query("SELECT COUNT(*) FROM api_cache")
    suspend fun count(): Int

    @Query("DELETE FROM api_cache")
    suspend fun clearAll()
}
