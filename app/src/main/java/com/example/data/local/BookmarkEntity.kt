package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val isOnion: Boolean = url.contains(".onion", ignoreCase = true),
    val createdAt: Long = System.currentTimeMillis()
)
