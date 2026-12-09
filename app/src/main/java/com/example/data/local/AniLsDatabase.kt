package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LibraryEntryEntity::class,
        RecentSearchEntity::class,
        WatchActivityEntity::class,
        ApiCacheEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AniLsDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun watchActivityDao(): WatchActivityDao
    abstract fun apiCacheDao(): ApiCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AniLsDatabase? = null

        fun getInstance(context: Context): AniLsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: runCatching {
                    Room.databaseBuilder(
                        context.applicationContext,
                        AniLsDatabase::class.java,
                        "anils_db"
                    )
                        .fallbackToDestructiveMigrationOnDowngrade(false)
                        .build()
                }.getOrElse {
                    // Fallback to in-memory DB if disk DB cannot open
                    Room.inMemoryDatabaseBuilder(
                        context.applicationContext,
                        AniLsDatabase::class.java
                    ).build()
                }.also { INSTANCE = it }
            }
        }
    }
}
