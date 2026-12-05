package com.example.data.local

import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow

class BrowserRepository(
    private val dao: AnomahDao,
    val preferences: UserPreferencesRepository
) {
    val bookmarks: Flow<List<BookmarkEntity>> = dao.observeBookmarks()
    val shortcuts: Flow<List<ShortcutEntity>> = dao.observeShortcuts()
    val downloads: Flow<List<DownloadEntity>> = dao.observeDownloads()
    val userPreferences: Flow<UserPreferences> = preferences.preferencesFlow

    suspend fun ensureDefaultShortcuts() {
        if (dao.getShortcutCount() == 0) {
            dao.insertShortcuts(
                listOf(
                    ShortcutEntity(
                        title = "DuckDuckGo Onion",
                        url = "https://duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion",
                        badge = "ONION",
                        sortOrder = 0
                    ),
                    ShortcutEntity(
                        title = "Tor Check",
                        url = "https://check.torproject.org",
                        badge = "VERIFY",
                        sortOrder = 1
                    ),
                    ShortcutEntity(
                        title = "Startpage",
                        url = "https://www.startpage.com",
                        badge = "SEARCH",
                        sortOrder = 2
                    ),
                    ShortcutEntity(
                        title = "Wikipedia",
                        url = "https://en.wikipedia.org",
                        badge = "WIKI",
                        sortOrder = 3
                    ),
                    ShortcutEntity(
                        title = "EFF Privacy",
                        url = "https://www.eff.org",
                        badge = "PRIVACY",
                        sortOrder = 4
                    ),
                    ShortcutEntity(
                        title = "Tor Project",
                        url = "https://www.torproject.org",
                        badge = "TOR",
                        sortOrder = 5
                    )
                )
            )
        }
    }

    suspend fun toggleBookmark(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:")) return
        val cleanTitle = title.ifBlank { url }
        dao.insertBookmark(
            BookmarkEntity(
                title = cleanTitle,
                url = url,
                isOnion = url.contains(".onion", ignoreCase = true)
            )
        )
    }

    suspend fun removeBookmark(id: Long) = dao.deleteBookmarkById(id)

    suspend fun removeBookmarkByUrl(url: String) = dao.deleteBookmarkByUrl(url)

    suspend fun addShortcut(title: String, url: String) {
        val trimmed = url.trim()
        val cleanUrl = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else if (trimmed.contains(".onion", ignoreCase = true)) {
            "http://$trimmed"
        } else {
            "https://$trimmed"
        }
        val badge = if (cleanUrl.contains(".onion", ignoreCase = true)) "ONION" else "WEB"
        dao.insertShortcut(
            ShortcutEntity(
                title = title.ifBlank { cleanUrl },
                url = cleanUrl,
                badge = badge,
                sortOrder = 99
            )
        )
    }

    suspend fun removeShortcut(id: Long) = dao.deleteShortcutById(id)

    suspend fun upsertDownload(download: DownloadEntity) = dao.upsertDownload(download)

    suspend fun removeDownload(id: String) = dao.deleteDownloadById(id)

    suspend fun clearFinishedDownloads() = dao.clearFinishedDownloads()
}
