package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BookmarkEntity::class, ShortcutEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AnomahDatabase : RoomDatabase() {
    abstract fun anomahDao(): AnomahDao

    companion object {
        @Volatile
        private var INSTANCE: AnomahDatabase? = null

        fun getInstance(context: Context): AnomahDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AnomahDatabase::class.java,
                    "anomah_tor_local.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
