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
    val certSubject: String = "",
    val certIssuer: String = "",
    val certValidUntil: String = "",
    val isScrollAtTop: Boolean = true,
    val blockedTrackersCount: Int = 0,
    val recentBlockedHosts: List<String> = emptyList(),
    val desktopMode: Boolean = false,
    val isFullscreen: Boolean = false,
    val loadError: TabLoadError? = null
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
    FAILED,
    CANCELLED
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
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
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

data class TabLoadError(
    val uri: String,
    val title: String,
    val summary: String,
    val hint: String,
    val isSslOrCertError: Boolean = false,
    val isHttpsOnlyError: Boolean = false
)

data class PendingExternalLink(
    val uri: String,
    val schemeLabel: String
)

data class PendingContextMenu(
    val linkUri: String?,
    val srcUri: String?,
    val title: String?,
    val altText: String?,
    val mediaType: Int
)

data class PendingShareRequest(
    val title: String,
    val text: String,
    val onResult: (Boolean) -> Unit
)

data class WebChoiceItem(
    val id: String,
    val label: String,
    val selected: Boolean,
    val disabled: Boolean,
    val isSeparator: Boolean,
    val groupLabel: String? = null
)

sealed interface PendingWebPrompt {
    val id: String
    val title: String

    data class Alert(
        override val id: String,
        override val title: String,
        val message: String,
        val onDismiss: () -> Unit
    ) : PendingWebPrompt

    data class Confirm(
        override val id: String,
        override val title: String,
        val message: String,
        val onResolve: (Boolean) -> Unit
    ) : PendingWebPrompt

    data class TextInput(
        override val id: String,
        override val title: String,
        val message: String,
        val defaultValue: String,
        val onConfirm: (String) -> Unit,
        val onDismiss: () -> Unit
    ) : PendingWebPrompt

    data class HttpAuth(
        override val id: String,
        override val title: String,
        val message: String,
        val hostLabel: String,
        val onlyPassword: Boolean,
        val initialUsername: String,
        val onConfirm: (username: String, password: String) -> Unit,
        val onDismiss: () -> Unit
    ) : PendingWebPrompt

    data class Choice(
        override val id: String,
        override val title: String,
        val message: String,
        val multiple: Boolean,
        val items: List<WebChoiceItem>,
        val onConfirm: (List<String>) -> Unit,
        val onDismiss: () -> Unit
    ) : PendingWebPrompt

    data class FilePicker(
        override val id: String,
        override val title: String,
        val multiple: Boolean,
        val mimeTypes: List<String>,
        val onResolve: (List<Uri>) -> Unit
    ) : PendingWebPrompt

    data class DateTime(
        override val id: String,
        override val title: String,
        val inputType: Int,
        val defaultValue: String,
        val minValue: String,
        val maxValue: String,
        val onConfirm: (String) -> Unit,
        val onDismiss: () -> Unit
    ) : PendingWebPrompt

    data class RepostConfirm(
        override val id: String,
        override val title: String,
        val onResolve: (Boolean) -> Unit
    ) : PendingWebPrompt

    data class BeforeUnload(
        override val id: String,
        override val title: String,
        val onResolve: (Boolean) -> Unit
    ) : PendingWebPrompt

    data class Popup(
        override val id: String,
        override val title: String,
        val targetUri: String,
        val onResolve: (Boolean) -> Unit
    ) : PendingWebPrompt
}
