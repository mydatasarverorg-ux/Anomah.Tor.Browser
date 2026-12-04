package com.example.browser

import android.net.Uri
import org.mozilla.geckoview.GeckoSession

data class BrowserTabState(
    val id: String,
    val title: String = "New Private Tab",
    val url: String = "",
    val isHome: Boolean = true,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = false,
    val isOnion: Boolean = false,
    val securityHost: String = "",
    val blockedTrackersCount: Int = 0,
    val recentBlockedHosts: List<String> = emptyList(),
    val desktopMode: Boolean = false,
    val isFullscreen: Boolean = false
)

data class FindInPageState(
    val isVisible: Boolean = false,
    val query: String = "",
    val currentMatch: Int = 0,
    val totalMatches: Int = 0
)

enum class DownloadStatus {
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

data class DownloadItem(
    val id: String,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val status: DownloadStatus = DownloadStatus.IN_PROGRESS,
    val savedUri: Uri? = null,
    val errorMessage: String? = null
)

enum class SitePermissionKind {
    CAMERA,
    MICROPHONE,
    LOCATION,
    ANDROID_HARDWARE
}

data class PendingSitePermission(
    val id: String,
    val host: String,
    val kind: SitePermissionKind,
    val androidPermissions: List<String>,
    val onResolve: (Boolean) -> Unit
)

data class ActiveMediaInfo(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "Anomah Tor Media",
    val artist: String = "Playing over Tor",
    val session: GeckoSession? = null
)
