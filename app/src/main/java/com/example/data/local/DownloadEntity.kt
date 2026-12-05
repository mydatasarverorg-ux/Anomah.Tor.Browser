package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val status: String,
    val savedUri: String?,
    val errorMessage: String?,
    val createdAt: Long = System.currentTimeMillis()
)
