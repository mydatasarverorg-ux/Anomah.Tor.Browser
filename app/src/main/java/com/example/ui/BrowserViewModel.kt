package com.example.ui

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AnomahApplication
import com.example.browser.BrowserTabState
import com.example.browser.DownloadItem
import com.example.browser.DownloadStatus
import com.example.browser.FindInPageState
import com.example.browser.PendingContextMenu
import com.example.browser.PendingExternalLink
import com.example.browser.PendingShareRequest
import com.example.browser.PendingSitePermission
import com.example.browser.PendingWebPrompt
import com.example.browser.SitePermissionKind
import com.example.browser.TabLoadError
import com.example.browser.WebChoiceItem
import com.example.data.local.BookmarkEntity
import com.example.data.local.DownloadEntity
import com.example.data.local.ShortcutEntity
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.BridgeType
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.SecurityLevel
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.WallpaperStyle
import com.example.tor.TorConnectionStatus
import com.example.tor.TorUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import javax.security.auth.x500.X500Principal

enum class ActiveModalSheet {
    NONE,
    TABS,
    BOOKMARKS,
    CIRCUIT_VIEWER,
    SETTINGS,
    DOWNLOADS,
    BRIDGES,
    ADD_SHORTCUT,
    SHIELD,
    PAGE_INFO
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AnomahApplication
    private val repository = app.repository
    private val torManager = app.torManager
    private val geckoManager = app.geckoEngineManager

    val torState: StateFlow<TorUiState> = torManager.torState

    val preferences: StateFlow<UserPreferences> = repository.userPreferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferences()
    )

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val shortcuts: StateFlow<List<ShortcutEntity>> = repository.shortcuts.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val activeDownloadJobs = mutableMapOf<String, Job>()

    val downloads: StateFlow<List<DownloadItem>> = repository.downloads
        .map { entities ->
            entities.map { entity ->
                val rawStatus = runCatching { DownloadStatus.valueOf(entity.status) }
                    .getOrDefault(DownloadStatus.FAILED)
                val resolvedStatus = if (rawStatus == DownloadStatus.IN_PROGRESS &&
                    activeDownloadJobs[entity.id]?.isActive != true
                ) {
                    DownloadStatus.CANCELLED
                } else {
                    rawStatus
                }
                DownloadItem(
                    id = entity.id,
                    fileName = entity.fileName,
                    url = entity.url,
                    mimeType = entity.mimeType,
                    bytesDownloaded = entity.bytesDownloaded,
                    totalBytes = entity.totalBytes,
                    status = resolvedStatus,
                    savedUri = entity.savedUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
                    errorMessage = entity.errorMessage,
                    createdAt = entity.createdAt
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val sessionMap = mutableMapOf<String, GeckoSession>()

    private val initialTabId = UUID.randomUUID().toString()
    private val _tabs = MutableStateFlow(listOf(BrowserTabState(id = initialTabId)))
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(initialTabId)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _activeGeckoSession = MutableStateFlow<GeckoSession?>(null)
    val activeGeckoSession: StateFlow<GeckoSession?> = _activeGeckoSession.asStateFlow()

    val activeTab: StateFlow<BrowserTabState> = combine(_tabs, _activeTabId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.first()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BrowserTabState(id = initialTabId)
    )

    private val _activeSheet = MutableStateFlow(ActiveModalSheet.NONE)
    val activeSheet: StateFlow<ActiveModalSheet> = _activeSheet.asStateFlow()

    private val _findInPage = MutableStateFlow(FindInPageState())
    val findInPage: StateFlow<FindInPageState> = _findInPage.asStateFlow()

    private val _pendingPermission = MutableStateFlow<PendingSitePermission?>(null)
    val pendingPermission: StateFlow<PendingSitePermission?> = _pendingPermission.asStateFlow()

    private val _pendingExternalLink = MutableStateFlow<PendingExternalLink?>(null)
    val pendingExternalLink: StateFlow<PendingExternalLink?> = _pendingExternalLink.asStateFlow()

    private val _pendingContextMenu = MutableStateFlow<PendingContextMenu?>(null)
    val pendingContextMenu: StateFlow<PendingContextMenu?> = _pendingContextMenu.asStateFlow()

    private val _pendingWebPrompt = MutableStateFlow<PendingWebPrompt?>(null)
    val pendingWebPrompt: StateFlow<PendingWebPrompt?> = _pendingWebPrompt.asStateFlow()

    private val _pendingShareRequest = MutableStateFlow<PendingShareRequest?>(null)
    val pendingShareRequest: StateFlow<PendingShareRequest?> = _pendingShareRequest.asStateFlow()

    private val _showNewIdentityConfirm = MutableStateFlow(false)
    val showNewIdentityConfirm: StateFlow<Boolean> = _showNewIdentityConfirm.asStateFlow()

    private val _showClearDataConfirm = MutableStateFlow(false)
    val showClearDataConfirm: StateFlow<Boolean> = _showClearDataConfirm.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var pendingUrlOnTorReady: String? = null

    init {
        geckoManager.onTrackerBlocked = { host ->
            val currentId = _activeTabId.value
            recordBlockedHost(currentId, host)
        }

        // Auto-bootstrap Tor on startup if enabled
        viewModelScope.launch {
            val prefs = repository.userPreferences.first()
            torManager.configureBridges(prefs.bridgeType, prefs.customBridgeLines)
            if (prefs.autoConnectTor) {
                torManager.connect(prefs.bridgeType, prefs.customBridgeLines)
            }
        }

        // Observe Tor connection becoming ready to sync dynamic SOCKS port and load queued URL
        viewModelScope.launch {
            torState.collect { state ->
                if (state.status == TorConnectionStatus.CONNECTED) {
                    if (state.socksPort > 0) {
                        geckoManager.syncSocksPort(preferences.value, state.socksPort)
                    }
                    val queued = pendingUrlOnTorReady
                    if (!queued.isNullOrBlank()) {
                        pendingUrlOnTorReady = null
                        loadUrlInActiveTab(queued)
                    }
                }
            }
        }

        // Listen for New Identity actions triggered from the foreground notification
        viewModelScope.launch {
            app.newIdentityEvents.collect {
                resetTabsForNewIdentity()
                _statusBanner.value = "New Tor identity active — circuits rotated & session cleared"
            }
        }
    }

    fun connectTor() {
        val prefs = preferences.value
        val forceClean = torState.value.status == TorConnectionStatus.ERROR
        torManager.connect(
            bridgeType = prefs.bridgeType,
            customLines = prefs.customBridgeLines,
            forceResetCache = forceClean
        )
    }

    fun disconnectTor() {
        pendingUrlOnTorReady = null
        geckoManager.stopBackgroundMediaService()
        torManager.disconnect()
    }

    fun openUrlOrSearch(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val prefs = preferences.value
        val effectiveEngine = if (prefs.onionOnlyMode) {
            SearchEngine.DUCKDUCKGO_ONION
        } else {
            prefs.searchEngine
        }
        val resolvedUrl = resolveUserInputToUrl(trimmed, effectiveEngine)
        if (prefs.onionOnlyMode &&
            !resolvedUrl.startsWith("about:", ignoreCase = true) &&
            !isOnionHost(resolvedUrl)
        ) {
            _statusBanner.value = "Blocked clearnet site — .onion Only Mode is active"
            return
        }
        if (torState.value.status != TorConnectionStatus.CONNECTED) {
            pendingUrlOnTorReady = resolvedUrl
            _statusBanner.value = "Waiting for Tor circuit (fail-closed)..."
            if (torState.value.status == TorConnectionStatus.DISCONNECTED ||
                torState.value.status == TorConnectionStatus.ERROR
            ) {
                connectTor()
            }
            return
        }
        loadUrlInActiveTab(resolvedUrl)
    }

    private fun loadUrlInActiveTab(url: String) {
        val tabId = _activeTabId.value
        val session = getOrCreateSessionForTab(tabId)
        _activeGeckoSession.value = session
        updateTab(tabId) {
            it.copy(
                isHome = false,
                url = url,
                isOnion = url.contains(".onion", ignoreCase = true),
                isLoading = true,
                progress = 10,
                blockedTrackersCount = 0,
                recentBlockedHosts = emptyList(),
                certSubject = "",
                certIssuer = "",
                certValidUntil = "",
                isScrollAtTop = true,
                loadError = null
            )
        }
        session.loadUri(url)
    }

    fun retryActiveTabError() {
        val tab = activeTab.value
        val target = tab.loadError?.uri?.takeIf { it.isNotBlank() } ?: tab.url
        if (target.isBlank()) return
        if (torState.value.status != TorConnectionStatus.CONNECTED) {
            pendingUrlOnTorReady = target
            connectTor()
            return
        }
        loadUrlInActiveTab(target)
    }

    fun goHome() {
        val tabId = _activeTabId.value
        updateTab(tabId) {
            it.copy(
                isHome = true,
                isLoading = false,
                progress = 0,
                title = "New Private Tab",
                blockedTrackersCount = 0,
                recentBlockedHosts = emptyList(),
                isScrollAtTop = true,
                loadError = null
            )
        }
        hideFindInPage()
    }

    fun goBack(): Boolean {
        val tab = activeTab.value
        if (!tab.isHome && tab.canGoBack) {
            sessionMap[tab.id]?.goBack()
            return true
        }
        if (!tab.isHome && !tab.canGoBack) {
            goHome()
            return true
        }
        return false
    }

    fun goForward() {
        val tab = activeTab.value
        if (!tab.isHome && tab.canGoForward) {
            sessionMap[tab.id]?.goForward()
        }
    }

    fun reloadOrStop() {
        val tab = activeTab.value
        if (tab.loadError != null) {
            retryActiveTabError()
            return
        }
        val session = sessionMap[tab.id] ?: return
        if (tab.isLoading) {
            runCatching { session.stop() }
            updateTab(tab.id) { it.copy(isLoading = false, progress = 0) }
        } else if (!tab.isHome && tab.url.isNotBlank()) {
            reloadTabUrl(tab)
        }
    }

    fun refreshActivePage() {
        val tab = activeTab.value
        if (tab.isHome || tab.url.isBlank()) return
        if (tab.loadError != null) {
            retryActiveTabError()
            return
        }
        reloadTabUrl(tab)
    }

    private fun reloadTabUrl(tab: BrowserTabState) {
        val session = sessionMap[tab.id] ?: return
        if (torState.value.status != TorConnectionStatus.CONNECTED) {
            pendingUrlOnTorReady = tab.url
            connectTor()
            return
        }
        if (session.isOpen) {
            updateTab(tab.id) { it.copy(loadError = null) }
            runCatching { session.reload() }
        } else {
            loadUrlInActiveTab(tab.url)
        }
    }

    fun createNewTab(openHome: Boolean = true, initialUrl: String? = null) {
        val newId = UUID.randomUUID().toString()
        val newTab = BrowserTabState(
            id = newId,
            desktopMode = preferences.value.desktopModeDefault,
            isHome = openHome && initialUrl == null
        )
        _tabs.update { it + newTab }
        _activeTabId.value = newId
        _activeGeckoSession.value = sessionMap[newId]
        _activeSheet.value = ActiveModalSheet.NONE
        hideFindInPage()
        if (!initialUrl.isNullOrBlank()) {
            openUrlOrSearch(initialUrl)
        }
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.none { it.id == tabId }) return
        _activeTabId.value = tabId
        val tab = _tabs.value.first { it.id == tabId }
        _activeGeckoSession.value = if (tab.isHome) sessionMap[tabId] else getOrCreateSessionForTab(tabId)
        _activeSheet.value = ActiveModalSheet.NONE
        hideFindInPage()
    }

    fun closeTab(tabId: String) {
        sessionMap.remove(tabId)?.close()
        val remaining = _tabs.value.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val freshId = UUID.randomUUID().toString()
            _tabs.value = listOf(
                BrowserTabState(id = freshId, desktopMode = preferences.value.desktopModeDefault)
            )
            _activeTabId.value = freshId
            _activeGeckoSession.value = null
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val next = remaining.last()
                _activeTabId.value = next.id
                _activeGeckoSession.value = sessionMap[next.id]
            }
        }
    }

    fun closeAllTabs() {
        sessionMap.values.forEach { runCatching { it.close() } }
        sessionMap.clear()
        val freshId = UUID.randomUUID().toString()
        _tabs.value = listOf(
            BrowserTabState(id = freshId, desktopMode = preferences.value.desktopModeDefault)
        )
        _activeTabId.value = freshId
        _activeGeckoSession.value = null
        _activeSheet.value = ActiveModalSheet.NONE
    }

    fun toggleActiveTabDesktopMode() {
        val tab = activeTab.value
        val nextDesktop = !tab.desktopMode
        updateTab(tab.id) { it.copy(desktopMode = nextDesktop) }
        val session = sessionMap[tab.id] ?: return
        runCatching {
            session.settings.userAgentMode = if (nextDesktop) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            session.settings.viewportMode = if (nextDesktop) {
                GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            }
            if (!tab.isHome && session.isOpen) {
                session.reload()
            }
        }
        _statusBanner.value = if (nextDesktop) "Desktop Site enabled" else "Mobile Site enabled"
    }

    fun requestNewIdentityConfirmed() {
        _showNewIdentityConfirm.value = false
        viewModelScope.launch {
            val rotated = torManager.requestNewIdentity()
            geckoManager.clearAllSessionData()
            geckoManager.stopBackgroundMediaService()
            resetTabsForNewIdentity()
            _statusBanner.value = if (rotated) {
                "New Tor identity active — circuits rotated & session wiped"
            } else {
                "Session data wiped — Tor circuit reset queued"
            }
        }
    }

    fun clearSessionDataConfirmed() {
        _showClearDataConfirm.value = false
        geckoManager.clearAllSessionData()
        geckoManager.stopBackgroundMediaService()
        resetTabsForNewIdentity()
        _statusBanner.value = "All cookies, cache, and private tabs cleared"
    }

    private fun resetTabsForNewIdentity() {
        sessionMap.values.forEach { runCatching { it.close() } }
        sessionMap.clear()
        val freshId = UUID.randomUUID().toString()
        _tabs.value = listOf(
            BrowserTabState(id = freshId, desktopMode = preferences.value.desktopModeDefault)
        )
        _activeTabId.value = freshId
        _activeGeckoSession.value = null
        _activeSheet.value = ActiveModalSheet.NONE
        hideFindInPage()
    }

    // Find in page
    fun showFindInPage() {
        if (activeTab.value.isHome) return
        _findInPage.update { it.copy(isVisible = true) }
    }

    fun hideFindInPage() {
        sessionMap[_activeTabId.value]?.finder?.clear()
        _findInPage.value = FindInPageState()
    }

    fun updateFindQuery(query: String) {
        _findInPage.update { it.copy(query = query) }
        val session = sessionMap[_activeTabId.value] ?: return
        if (query.isBlank()) {
            session.finder.clear()
            _findInPage.update { it.copy(currentMatch = 0, totalMatches = 0) }
            return
        }
        session.finder.find(query, GeckoSession.FINDER_FIND_FORWARD).accept { res ->
            if (res != null) {
                _findInPage.update {
                    it.copy(currentMatch = res.current, totalMatches = res.total)
                }
            }
        }
    }

    fun findNext(forward: Boolean) {
        val query = _findInPage.value.query
        if (query.isBlank()) return
        val session = sessionMap[_activeTabId.value] ?: return
        val flags = if (forward) GeckoSession.FINDER_FIND_FORWARD else GeckoSession.FINDER_FIND_BACKWARDS
        session.finder.find(null, flags).accept { res ->
            if (res != null) {
                _findInPage.update {
                    it.copy(currentMatch = res.current, totalMatches = res.total)
                }
            }
        }
    }

    // Bookmarks & Shortcuts (Room)
    fun toggleBookmarkCurrentPage() {
        val tab = activeTab.value
        if (tab.isHome || tab.url.isBlank()) return
        val existing = bookmarks.value.any { it.url == tab.url }
        viewModelScope.launch {
            if (existing) {
                repository.removeBookmarkByUrl(tab.url)
                _statusBanner.value = "Bookmark removed"
            } else {
                repository.toggleBookmark(tab.title, tab.url)
                _statusBanner.value = "Saved to Bookmarks"
            }
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repository.removeBookmark(id) }
    }

    fun addShortcut(title: String, url: String) {
        if (url.isBlank()) return
        viewModelScope.launch { repository.addShortcut(title, url) }
    }

    fun deleteShortcut(id: Long) {
        viewModelScope.launch { repository.removeShortcut(id) }
    }

    // Preferences mutations
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch {
        repository.preferences.setThemeMode(mode)
        syncGeckoSettings()
    }

    fun setWallpaperStyle(style: WallpaperStyle) = viewModelScope.launch {
        repository.preferences.setWallpaperStyle(style)
    }

    fun setSearchEngine(engine: SearchEngine) = viewModelScope.launch {
        repository.preferences.setSearchEngine(engine)
    }

    fun setSecurityLevel(level: SecurityLevel) = viewModelScope.launch {
        repository.preferences.setSecurityLevel(level)
        syncGeckoSettings()
    }

    fun setTrackingShield(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setTrackingShield(enabled)
        syncGeckoSettings()
    }

    fun setAggressiveAdBlock(enabled: Boolean) = viewModelScope.launch {
        if (enabled && !preferences.value.trackingShieldEnabled) {
            repository.preferences.setTrackingShield(true)
        }
        repository.preferences.setAggressiveAdBlock(enabled)
        syncGeckoSettings()
    }

    fun setHttpsOnly(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setHttpsOnly(enabled)
        val runtimeActive = geckoManager.hasRuntime()
        syncGeckoSettings()
        _statusBanner.value = when {
            runtimeActive && enabled -> "HTTPS-Only saved (restart app to apply to active engine)"
            runtimeActive && !enabled -> "HTTPS-Only disabled (restart app to apply to active engine)"
            enabled -> "HTTPS-Only Mode enabled"
            else -> "HTTPS-Only Mode disabled"
        }
    }

    fun setResistFingerprinting(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setResistFingerprinting(enabled)
        val runtimeActive = geckoManager.hasRuntime()
        syncGeckoSettings()
        _statusBanner.value = when {
            runtimeActive && enabled -> "Anti-Fingerprinting saved (restart app to apply to active engine)"
            runtimeActive && !enabled -> "Anti-Fingerprinting disabled (restart app to apply to active engine)"
            enabled -> "Anti-Fingerprinting enabled"
            else -> "Anti-Fingerprinting disabled"
        }
    }

    fun setWebRtcLock(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setWebRtcLock(enabled)
        syncGeckoSettings()
    }

    fun setDesktopModeDefault(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setDesktopModeDefault(enabled)
    }

    fun setBackgroundMedia(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setBackgroundMedia(enabled)
        if (!enabled) geckoManager.stopBackgroundMediaService()
    }

    fun setAutoConnectTor(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setAutoConnectTor(enabled)
    }

    fun setOnionOnlyMode(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setOnionOnlyMode(enabled)
        _statusBanner.value = if (enabled) {
            ".onion Only Mode active — clearnet sites blocked"
        } else {
            ".onion Only Mode disabled"
        }
    }

    fun setShowShortcutsOnHome(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setShowShortcutsOnHome(enabled)
    }

    fun setScreenSecurity(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setScreenSecurity(enabled)
        _statusBanner.value = if (enabled) {
            "Screenshot & Recents lock enabled"
        } else {
            "Screenshot & Recents lock disabled"
        }
    }

    fun setForceDarkWebsites(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setForceDarkWebsites(enabled)
        syncGeckoSettings()
        val tab = activeTab.value
        val session = sessionMap[tab.id]
        if (!tab.isHome && session != null && session.isOpen) {
            runCatching { session.reload() }
        }
        _statusBanner.value = if (enabled) {
            "Force Dark Mode for websites enabled"
        } else {
            "Force Dark Mode for websites disabled"
        }
    }

    fun setPageZoomPercent(percent: Int) = viewModelScope.launch {
        val clamped = percent.coerceIn(70, 175)
        repository.preferences.setPageZoomPercent(clamped)
        syncGeckoSettings()
    }

    fun isHostWhitelisted(host: String): Boolean {
        return geckoManager.isHostWhitelisted(host, preferences.value.shieldDisabledHosts)
    }

    fun toggleShieldForCurrentSite() {
        val tab = activeTab.value
        if (tab.isHome) return
        val rawHost = tab.securityHost.takeIf { it.isNotBlank() }
            ?: runCatching { Uri.parse(tab.url).host.orEmpty() }.getOrDefault("")
        val normalized = UserPreferencesRepository.normalizeHost(rawHost)
        if (normalized.isEmpty()) return

        viewModelScope.launch {
            val nowWhitelisted = repository.preferences.toggleShieldDisabledHost(normalized)
            syncGeckoSettings()
            sessionMap[tab.id]?.let { session ->
                if (session.isOpen && !tab.isHome) {
                    runCatching { session.reload() }
                }
            }
            _statusBanner.value = if (nowWhitelisted) {
                "Shield paused for $normalized"
            } else {
                "Shield active for $normalized"
            }
        }
    }

    fun clearWhitelistedSites() = viewModelScope.launch {
        repository.preferences.clearShieldDisabledHosts()
        syncGeckoSettings()
        _statusBanner.value = "All whitelisted sites reset — Shield active everywhere"
    }

    fun dismissExternalLink() {
        _pendingExternalLink.value = null
    }

    fun notifyExternalLinkHandled(message: String) {
        _pendingExternalLink.value = null
        _statusBanner.value = message
    }

    fun dismissContextMenu() {
        _pendingContextMenu.value = null
    }

    fun dismissWebPrompt() {
        _pendingWebPrompt.value = null
    }

    fun completeShareRequest(succeeded: Boolean) {
        val current = _pendingShareRequest.value ?: return
        _pendingShareRequest.value = null
        current.onResult(succeeded)
    }

    fun showStatusMessage(message: String) {
        _statusBanner.value = message
    }

    fun saveBridgeConfiguration(type: BridgeType, customLines: String, reconnectNow: Boolean) {
        viewModelScope.launch {
            repository.preferences.setBridgeConfig(type, customLines)
            torManager.configureBridges(type, customLines)
            if (reconnectNow) {
                torManager.reconnectWithBridges(type, customLines)
            }
            _activeSheet.value = ActiveModalSheet.NONE
            _statusBanner.value = "Bridge settings saved (${type.displayName})"
        }
    }

    fun refreshCircuits() {
        viewModelScope.launch { torManager.refreshCircuits() }
    }

    fun openSheet(sheet: ActiveModalSheet) {
        _activeSheet.value = sheet
        if (sheet == ActiveModalSheet.CIRCUIT_VIEWER) {
            refreshCircuits()
        }
    }

    fun closeSheet() {
        _activeSheet.value = ActiveModalSheet.NONE
    }

    fun setShowNewIdentityConfirm(show: Boolean) {
        _showNewIdentityConfirm.value = show
    }

    fun setShowClearDataConfirm(show: Boolean) {
        _showClearDataConfirm.value = show
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun resolvePendingPermission(granted: Boolean) {
        val current = _pendingPermission.value ?: return
        _pendingPermission.value = null
        current.onResolve(granted)
    }

    fun exitFullscreen() {
        val tab = activeTab.value
        if (tab.isFullscreen) {
            sessionMap[tab.id]?.exitFullScreen()
            updateTab(tab.id) { it.copy(isFullscreen = false) }
        }
    }

    // Download management (Cancel, Retry, Delete, Direct URL Download via Tor)
    fun downloadUrlViaTor(url: String, suggestedName: String? = null) {
        if (url.isBlank()) return
        if (torState.value.status != TorConnectionStatus.CONNECTED) {
            _statusBanner.value = "Connect to Tor before downloading files"
            return
        }
        val id = UUID.randomUUID().toString()
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val rawPathName = parsed?.lastPathSegment?.takeIf { it.isNotBlank() }
            ?: suggestedName?.takeIf { it.isNotBlank() }
            ?: "anomah_file"
        val cleanName = sanitizeFileName(rawPathName)
        val ext = MimeTypeMap.getFileExtensionFromUrl(url)
        val mime = if (!ext.isNullOrBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }
        val fileName = if (cleanName.contains(".")) cleanName
        else if (!ext.isNullOrBlank()) "$cleanName.$ext"
        else cleanName

        launchDownloadJob(
            id = id,
            fileName = fileName,
            url = url,
            mimeType = mime,
            preOpenedResponse = null
        )
    }

    fun cancelDownload(id: String) {
        activeDownloadJobs.remove(id)?.cancel()
        val existing = downloads.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.upsertDownload(
                DownloadEntity(
                    id = existing.id,
                    fileName = existing.fileName,
                    url = existing.url,
                    mimeType = existing.mimeType,
                    bytesDownloaded = existing.bytesDownloaded,
                    totalBytes = existing.totalBytes,
                    status = DownloadStatus.CANCELLED.name,
                    savedUri = null,
                    errorMessage = "Cancelled",
                    createdAt = existing.createdAt
                )
            )
        }
        _statusBanner.value = "Cancelled ${existing.fileName}"
    }

    fun retryDownload(id: String) {
        val existing = downloads.value.firstOrNull { it.id == id } ?: return
        if (torState.value.status != TorConnectionStatus.CONNECTED) {
            _statusBanner.value = "Connect to Tor before retrying download"
            return
        }
        launchDownloadJob(
            id = existing.id,
            fileName = existing.fileName,
            url = existing.url,
            mimeType = existing.mimeType,
            preOpenedResponse = null,
            createdAt = existing.createdAt
        )
    }

    fun deleteDownload(id: String) {
        activeDownloadJobs.remove(id)?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeDownload(id)
        }
    }

    fun clearFinishedDownloads() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearFinishedDownloads()
        }
    }

    private suspend fun syncGeckoSettings() {
        val latest = repository.userPreferences.first()
        geckoManager.applyPendingPreferences(latest, torState.value.socksPort)
        _tabs.value.forEach { tab ->
            val session = sessionMap[tab.id] ?: return@forEach
            if (session.isOpen) {
                val activeForTab = if (tab.isHome || tab.url.isBlank()) {
                    latest.trackingShieldEnabled
                } else {
                    geckoManager.isShieldActiveForUrl(latest, tab.url)
                }
                runCatching { session.settings.useTrackingProtection = activeForTab }
            }
        }
    }

    private fun getOrCreateSessionForTab(tabId: String): GeckoSession {
        sessionMap[tabId]?.let { return it }

        val tab = _tabs.value.firstOrNull { it.id == tabId }
        val prefs = preferences.value
        val session = geckoManager.createSession(
            prefs = prefs,
            socksPort = torState.value.socksPort,
            desktopMode = tab?.desktopMode ?: prefs.desktopModeDefault,
            initialUrl = tab?.url.orEmpty()
        )

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                updateTab(tabId) {
                    it.copy(
                        isHome = false,
                        url = url,
                        isOnion = url.contains(".onion", ignoreCase = true),
                        isLoading = true,
                        progress = 10,
                        isScrollAtTop = true,
                        loadError = null
                    )
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                updateTab(tabId) { it.copy(isLoading = false, progress = 100) }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                updateTab(tabId) { it.copy(progress = progress) }
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                val secure = securityInfo.securityMode != GeckoSession.ProgressDelegate.SecurityInformation.SECURITY_MODE_UNKNOWN
                val cert = securityInfo.certificate
                val subject = cert?.let { extractCommonName(it.subjectX500Principal) }.orEmpty()
                val issuer = cert?.let { extractCommonName(it.issuerX500Principal) }.orEmpty()
                val validUntil = cert?.notAfter?.let {
                    runCatching {
                        SimpleDateFormat("MMM dd, yyyy", Locale.US).format(it)
                    }.getOrDefault("")
                }.orEmpty()

                updateTab(tabId) {
                    it.copy(
                        isSecure = secure || it.url.contains(".onion", ignoreCase = true),
                        securityHost = securityInfo.host ?: "",
                        certSubject = subject,
                        certIssuer = issuer,
                        certValidUntil = validUntil
                    )
                }
            }
        }

        session.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                val atTop = scrollY <= 2
                updateTab(tabId) { current ->
                    if (current.isScrollAtTop == atTop) current else current.copy(isScrollAtTop = atTop)
                }
            }
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                updateTab(tabId) { it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                updateTab(tabId) { it.copy(canGoForward = canGoForward) }
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val uri = request.uri
                val lowerUri = uri.lowercase()
                val isWebScheme = lowerUri.startsWith("http://") ||
                    lowerUri.startsWith("https://") ||
                    lowerUri.startsWith("about:") ||
                    lowerUri.startsWith("blob:") ||
                    lowerUri.startsWith("data:") ||
                    lowerUri.startsWith("javascript:")
                if (!isWebScheme) {
                    val scheme = uri.substringBefore(":", "external").lowercase()
                    val schemeLabel = when (scheme) {
                        "mailto" -> "Email (mailto:)"
                        "tel" -> "Phone (tel:)"
                        "sms" -> "SMS (sms:)"
                        "geo" -> "Maps (geo:)"
                        "magnet" -> "Magnet link"
                        "intent" -> "External App (intent:)"
                        else -> "External App ($scheme:)"
                    }
                    _pendingExternalLink.value = PendingExternalLink(uri = uri, schemeLabel = schemeLabel)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                // Fail-closed: never allow network request unless Tor daemon is CONNECTED
                if (!lowerUri.startsWith("about:") && torState.value.status != TorConnectionStatus.CONNECTED) {
                    pendingUrlOnTorReady = uri
                    _statusBanner.value = "Blocked request until Tor circuit is connected"
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                // .onion Only Mode: strictly block non-.onion clearnet navigation
                if (preferences.value.onionOnlyMode &&
                    (lowerUri.startsWith("http://") || lowerUri.startsWith("https://")) &&
                    !isOnionHost(uri)
                ) {
                    _statusBanner.value = "Blocked clearnet link — .onion Only Mode is active"
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                // Sync per-site Shield setting on each top-level navigation
                runCatching {
                    session.settings.useTrackingProtection =
                        geckoManager.isShieldActiveForUrl(preferences.value, uri)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onSubframeLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val lowerUri = request.uri.lowercase()
                val isWebScheme = lowerUri.startsWith("http://") ||
                    lowerUri.startsWith("https://") ||
                    lowerUri.startsWith("about:") ||
                    lowerUri.startsWith("blob:") ||
                    lowerUri.startsWith("data:")
                if (!isWebScheme) {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                if (preferences.value.onionOnlyMode &&
                    (lowerUri.startsWith("http://") || lowerUri.startsWith("https://")) &&
                    !isOnionHost(request.uri)
                ) {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                val targetUri = uri ?: _tabs.value.firstOrNull { it.id == tabId }?.url.orEmpty()
                val mapped = mapWebRequestError(targetUri, error)
                updateTab(tabId) {
                    it.copy(
                        isLoading = false,
                        progress = 0,
                        loadError = mapped
                    )
                }
                return GeckoResult.fromValue(null)
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String
            ): GeckoResult<GeckoSession> {
                val newId = UUID.randomUUID().toString()
                val newTab = BrowserTabState(
                    id = newId,
                    url = uri,
                    isHome = false,
                    isOnion = uri.contains(".onion", ignoreCase = true),
                    desktopMode = preferences.value.desktopModeDefault
                )
                _tabs.update { it + newTab }
                _activeTabId.value = newId
                val newSession = getOrCreateSessionForTab(newId)
                _activeGeckoSession.value = newSession
                return GeckoResult.fromValue(newSession)
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) {
                    updateTab(tabId) { it.copy(title = title) }
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                updateTab(tabId) { it.copy(isFullscreen = fullScreen) }
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement
            ) {
                if (element.linkUri.isNullOrBlank() && element.srcUri.isNullOrBlank()) return
                _pendingContextMenu.value = PendingContextMenu(
                    linkUri = element.linkUri?.takeIf { it.isNotBlank() },
                    srcUri = element.srcUri?.takeIf { it.isNotBlank() },
                    title = element.title?.takeIf { it.isNotBlank() } ?: element.textContent?.takeIf { it.isNotBlank() },
                    altText = element.altText?.takeIf { it.isNotBlank() },
                    mediaType = element.type
                )
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                handleTorDownload(response)
            }

            override fun onCrash(session: GeckoSession) {
                handleSessionProcessCrash(tabId, "Video/page process recovered — reloading")
            }

            override fun onKill(session: GeckoSession) {
                handleSessionProcessCrash(tabId, "Tab reloaded after system memory cleanup")
            }
        }

        session.promptDelegate = createPromptDelegate(tabId)

        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(
                session: GeckoSession,
                event: ContentBlocking.BlockEvent
            ) {
                val host = runCatching { Uri.parse(event.uri).host ?: event.uri }.getOrDefault("tracker")
                recordBlockedHost(tabId, host)
            }
        }

        session.mediaSessionDelegate = geckoManager.createMediaSessionDelegate(
            isBackgroundMediaEnabled = { preferences.value.backgroundMediaEnabled },
            getPageTitle = { _tabs.value.firstOrNull { it.id == tabId }?.title ?: "Anomah Tor" },
            getPageHost = {
                val url = _tabs.value.firstOrNull { it.id == tabId }?.url ?: ""
                runCatching { Uri.parse(url).host ?: "Tor" }.getOrDefault("Tor")
            }
        )

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                val list = permissions?.toList().orEmpty()
                if (list.isEmpty()) {
                    callback.grant()
                    return
                }
                val host = runCatching {
                    Uri.parse(_tabs.value.firstOrNull { it.id == tabId }?.url ?: "").host ?: "This site"
                }.getOrDefault("This site")
                _pendingPermission.value = PendingSitePermission(
                    id = UUID.randomUUID().toString(),
                    host = host,
                    kind = SitePermissionKind.ANDROID_HARDWARE,
                    androidPermissions = list,
                    onResolve = { granted ->
                        if (granted) callback.grant() else callback.reject()
                    }
                )
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                val result = GeckoResult<Int>()
                val host = runCatching { Uri.parse(perm.uri).host ?: perm.uri }.getOrDefault(perm.uri)
                when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> {
                        _pendingPermission.value = PendingSitePermission(
                            id = UUID.randomUUID().toString(),
                            host = host,
                            kind = SitePermissionKind.LOCATION,
                            androidPermissions = listOf(android.Manifest.permission.ACCESS_COARSE_LOCATION),
                            onResolve = { granted ->
                                result.complete(
                                    if (granted) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                    else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                )
                            }
                        )
                    }
                    else -> {
                        result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                    }
                }
                return result
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                val host = runCatching { Uri.parse(uri).host ?: uri }.getOrDefault(uri)
                val neededPerms = buildList {
                    if (!video.isNullOrEmpty()) add(android.Manifest.permission.CAMERA)
                    if (!audio.isNullOrEmpty()) add(android.Manifest.permission.RECORD_AUDIO)
                }
                val kind = if (!video.isNullOrEmpty()) SitePermissionKind.CAMERA else SitePermissionKind.MICROPHONE
                _pendingPermission.value = PendingSitePermission(
                    id = UUID.randomUUID().toString(),
                    host = host,
                    kind = kind,
                    androidPermissions = neededPerms,
                    onResolve = { granted ->
                        if (granted) {
                            callback.grant(video?.firstOrNull(), audio?.firstOrNull())
                        } else {
                            callback.reject()
                        }
                    }
                )
            }
        }

        sessionMap[tabId] = session
        return session
    }

    private fun createPromptDelegate(tabId: String): GeckoSession.PromptDelegate {
        return object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                _pendingWebPrompt.value = PendingWebPrompt.Alert(
                    id = UUID.randomUUID().toString(),
                    title = prompt.title?.takeIf { it.isNotBlank() } ?: currentHostLabel(tabId),
                    message = prompt.message.orEmpty(),
                    onDismiss = {
                        _pendingWebPrompt.value = null
                        result.complete(prompt.dismiss())
                    }
                )
                return result
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                _pendingWebPrompt.value = PendingWebPrompt.Confirm(
                    id = UUID.randomUUID().toString(),
                    title = prompt.title?.takeIf { it.isNotBlank() } ?: currentHostLabel(tabId),
                    message = prompt.message.orEmpty(),
                    onResolve = { confirmed ->
                        _pendingWebPrompt.value = null
                        val type = if (confirmed) {
                            GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE
                        } else {
                            GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE
                        }
                        result.complete(prompt.confirm(type))
                    }
                )
                return result
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                _pendingWebPrompt.value = PendingWebPrompt.TextInput(
                    id = UUID.randomUUID().toString(),
                    title = prompt.title?.takeIf { it.isNotBlank() } ?: currentHostLabel(tabId),
                    message = prompt.message.orEmpty(),
                    defaultValue = prompt.defaultValue.orEmpty(),
                    onConfirm = { input ->
                        _pendingWebPrompt.value = null
                        result.complete(prompt.confirm(input))
                    },
                    onDismiss = {
                        _pendingWebPrompt.value = null
                        result.complete(prompt.dismiss())
                    }
                )
                return result
            }

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val opts = prompt.authOptions
                val onlyPassword = (opts.flags and GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0
                val hostLabel = runCatching { Uri.parse(opts.uri ?: "").host }
                    .getOrNull()?.takeIf { it.isNotBlank() } ?: currentHostLabel(tabId)
                _pendingWebPrompt.value = PendingWebPrompt.HttpAuth(
                    id = UUID.randomUUID().toString(),
                    title = prompt.title?.takeIf { it.isNotBlank() } ?: "Authentication Required",
                    message = prompt.message.orEmpty(),
                    hostLabel = hostLabel,
                    onlyPassword = onlyPassword,
                    initialUsername = opts.username.orEmpty(),
                    onConfirm = { user, pass ->
                        _pendingWebPrompt.value = null
                        if (onlyPassword) {
                            result.complete(prompt.confirm(pass))
                        } else {
                            result.complete(prompt.confirm(user, pass))
                        }
                    },
                    onDismiss = {
                        _pendingWebPrompt.value = null
                        result.complete(prompt.dismiss())
                    }
                )
                return result
            }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val flatItems = buildList {
                    fun collect(
                        choices: Array<out GeckoSession.PromptDelegate.ChoicePrompt.Choice>?,
                        group: String?
                    ) {
                        choices?.forEach { c ->
                            val sub = c.items
                            if (!sub.isNullOrEmpty()) {
                                collect(sub, c.label ?: group)
                            } else {
                                add(
                                    WebChoiceItem(
                                        id = c.id.orEmpty(),
                                        label = c.label.orEmpty(),
                                        selected = c.selected,
                                        disabled = c.disabled,
                                        isSeparator = c.separator,
                                        groupLabel = group
                                    )
                                )
                            }
                        }
                    }
                    collect(prompt.choices, null)
                }
                val isMultiple = prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE
                _pendingWebPrompt.value = PendingWebPrompt.Choice(
                    id = UUID.randomUUID().toString(),
                    title = prompt.title?.takeIf { it.isNotBlank() } ?: "Choose an option",
                    message = prompt.message.orEmpty(),
                    multiple = isMultiple,
                    items = flatItems,
                    onConfirm = { selectedIds ->
                        _pendingWebPrompt.value = null
                        when {
                            selectedIds.isEmpty() && isMultiple -> result.complete(prompt.confirm(emptyArray<String>()))
                            selectedIds.isEmpty() -> result.complete(prompt.dismiss())
                            isMultiple -> result.complete(prompt.confirm(selectedIds.toTypedArray()))
                            else -> result.complete(prompt.confirm(selectedIds.first()))
                        }
                    },
                    onDismiss = {
                        _pendingWebPrompt.value = null
                        result.complete(prompt.dismiss())
                    }
                )
                return result
            }

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val isMultiple = prompt.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE
                val mimes = prompt.mimeTypes?.filter { it.isNotBlank() }?.ifEmpty { listOf("*/*") }
                    ?: listOf("*/*")
                _pendingWebPrompt.value = PendingWebPrompt.FilePicker(
                    id = UUID.randomUUID().toString(),
                    title = prompt.title?.takeIf { it.isNotBlank() }
                        ?: if (isMultiple) "Upload Files" else "Upload File",
                    multiple = isMultiple,
                    mimeTypes = mimes,
                    onResolve = { uris ->
                        _pendingWebPrompt.value = null
                        when {
                            uris.isEmpty() -> result.complete(prompt.dismiss())
                            isMultiple -> result.complete(prompt.confirm(app, uris.toTypedArray()))
                            else -> result.complete(prompt.confirm(app, uris.first()))
                        }
                    }
                )
                return result
            }

            override fun onDateTimePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.DateTimePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                _pendingWebPrompt.value = PendingWebPrompt.DateTime(
                    id = UUID.randomUUID().toString(),
                    title = prompt.title?.takeIf { it.isNotBlank() } ?: "Select Date / Time",
                    inputType = prompt.type,
                    defaultValue = prompt.defaultValue.orEmpty(),
                    minValue = prompt.minValue.orEmpty(),
                    maxValue = prompt.maxValue.orEmpty(),
                    onConfirm = { formatted ->
                        _pendingWebPrompt.value = null
                        result.complete(prompt.confirm(formatted))
                    },
                    onDismiss = {
                        _pendingWebPrompt.value = null
                        result.complete(prompt.dismiss())
                    }
                )
                return result
            }

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                _pendingWebPrompt.value = PendingWebPrompt.RepostConfirm(
                    id = UUID.randomUUID().toString(),
                    title = "Resend Form Data?",
                    onResolve = { resend ->
                        _pendingWebPrompt.value = null
                        result.complete(prompt.confirm(if (resend) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
                    }
                )
                return result
            }

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                _pendingWebPrompt.value = PendingWebPrompt.BeforeUnload(
                    id = UUID.randomUUID().toString(),
                    title = "Leave Site?",
                    onResolve = { leave ->
                        _pendingWebPrompt.value = null
                        result.complete(prompt.confirm(if (leave) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
                    }
                )
                return result
            }

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                _pendingWebPrompt.value = PendingWebPrompt.Popup(
                    id = UUID.randomUUID().toString(),
                    title = "Pop-up Window Blocked",
                    targetUri = prompt.targetUri.orEmpty(),
                    onResolve = { allow ->
                        _pendingWebPrompt.value = null
                        result.complete(prompt.confirm(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
                    }
                )
                return result
            }

            override fun onSharePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.SharePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val shareBody = listOfNotNull(
                    prompt.text?.takeIf { it.isNotBlank() },
                    prompt.uri?.takeIf { it.isNotBlank() }
                ).joinToString("\n")
                if (shareBody.isBlank()) {
                    result.complete(prompt.dismiss())
                } else {
                    _pendingShareRequest.value = PendingShareRequest(
                        title = prompt.title?.takeIf { it.isNotBlank() } ?: "Share via",
                        text = shareBody,
                        onResult = { ok ->
                            val code = if (ok) {
                                GeckoSession.PromptDelegate.SharePrompt.Result.SUCCESS
                            } else {
                                GeckoSession.PromptDelegate.SharePrompt.Result.ABORT
                            }
                            result.complete(prompt.confirm(code))
                        }
                    )
                }
                return result
            }
        }
    }

    private fun currentHostLabel(tabId: String): String {
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        return tab?.securityHost?.takeIf { it.isNotBlank() }
            ?: runCatching { Uri.parse(tab?.url ?: "").host }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "This website"
    }

    private fun extractCommonName(principal: X500Principal?): String {
        val raw = principal?.name.orEmpty()
        if (raw.isBlank()) return ""
        val cnPart = raw.split(",").firstOrNull { it.trim().startsWith("CN=", ignoreCase = true) }
        return cnPart?.trim()?.substringAfter("=", "")?.trim().orEmpty().ifBlank { raw }
    }

    private fun handleTorDownload(response: WebResponse) {
        val id = UUID.randomUUID().toString()
        val rawContentType = response.headers["Content-Type"]
            ?: response.headers["content-type"]
            ?: "application/octet-stream"
        val mime = rawContentType.substringBefore(";").trim().ifBlank { "application/octet-stream" }
        val rawPathName = runCatching {
            Uri.parse(response.uri).lastPathSegment?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "download"
        val cleanName = sanitizeFileName(rawPathName)
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        val fileName = if (cleanName.contains(".")) cleanName
        else if (!ext.isNullOrBlank()) "$cleanName.$ext"
        else cleanName

        launchDownloadJob(
            id = id,
            fileName = fileName,
            url = response.uri,
            mimeType = mime,
            preOpenedResponse = response
        )
    }

    private fun launchDownloadJob(
        id: String,
        fileName: String,
        url: String,
        mimeType: String,
        preOpenedResponse: WebResponse?,
        createdAt: Long = System.currentTimeMillis()
    ) {
        activeDownloadJobs.remove(id)?.cancel()
        _statusBanner.value = "Downloading $fileName via Tor..."

        val job = viewModelScope.launch(Dispatchers.IO) {
            val contentLengthFromHeader = preOpenedResponse?.let { resp ->
                (resp.headers["Content-Length"] ?: resp.headers["content-length"])?.toLongOrNull()
            } ?: -1L

            repository.upsertDownload(
                DownloadEntity(
                    id = id,
                    fileName = fileName,
                    url = url,
                    mimeType = mimeType,
                    bytesDownloaded = 0L,
                    totalBytes = contentLengthFromHeader,
                    status = DownloadStatus.IN_PROGRESS.name,
                    savedUri = null,
                    errorMessage = null,
                    createdAt = createdAt
                )
            )

            try {
                val (savedUri, totalBytesWritten) = saveResponseViaTor(
                    id = id,
                    url = url,
                    response = preOpenedResponse,
                    fileName = fileName,
                    mimeType = mimeType,
                    initialTotalBytes = contentLengthFromHeader,
                    createdAt = createdAt
                )
                repository.upsertDownload(
                    DownloadEntity(
                        id = id,
                        fileName = fileName,
                        url = url,
                        mimeType = mimeType,
                        bytesDownloaded = totalBytesWritten,
                        totalBytes = totalBytesWritten,
                        status = DownloadStatus.COMPLETED.name,
                        savedUri = savedUri?.toString(),
                        errorMessage = null,
                        createdAt = createdAt
                    )
                )
                withContext(Dispatchers.Main) {
                    _statusBanner.value = "Saved $fileName"
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                repository.upsertDownload(
                    DownloadEntity(
                        id = id,
                        fileName = fileName,
                        url = url,
                        mimeType = mimeType,
                        bytesDownloaded = 0L,
                        totalBytes = contentLengthFromHeader,
                        status = DownloadStatus.FAILED.name,
                        savedUri = null,
                        errorMessage = e.localizedMessage ?: "Download failed",
                        createdAt = createdAt
                    )
                )
                withContext(Dispatchers.Main) {
                    _statusBanner.value = "Download failed: ${e.localizedMessage ?: "Error"}"
                }
            } finally {
                activeDownloadJobs.remove(id)
            }
        }
        activeDownloadJobs[id] = job
    }

    private suspend fun saveResponseViaTor(
        id: String,
        url: String,
        response: WebResponse?,
        fileName: String,
        mimeType: String,
        initialTotalBytes: Long,
        createdAt: Long
    ): Pair<Uri?, Long> = withContext(Dispatchers.IO) {
        var resolvedTotal = initialTotalBytes
        var connection: HttpURLConnection? = null
        val input: InputStream = response?.body ?: run {
            val socksPort = torState.value.socksPort.takeIf { it > 0 } ?: 9050
            val socksProxy = Proxy(
                Proxy.Type.SOCKS,
                InetSocketAddress("127.0.0.1", socksPort)
            )
            val conn = (URL(url).openConnection(socksProxy) as HttpURLConnection).apply {
                connectTimeout = 25_000
                readTimeout = 45_000
                instanceFollowRedirects = true
            }
            connection = conn
            if (resolvedTotal <= 0L) {
                resolvedTotal = conn.contentLengthLong
            }
            conn.inputStream
        }

        val buffer = ByteArray(16 * 1024)
        var bytesWritten = 0L
        var lastPersistMs = System.currentTimeMillis()

        try {
            input.use { stream ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AnomahTor")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = app.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Could not create MediaStore download entry")
                    try {
                        resolver.openOutputStream(uri)?.use { out ->
                            while (true) {
                                ensureActive()
                                val read = stream.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                bytesWritten += read
                                val now = System.currentTimeMillis()
                                if (now - lastPersistMs >= 300L) {
                                    lastPersistMs = now
                                    repository.upsertDownload(
                                        DownloadEntity(
                                            id = id,
                                            fileName = fileName,
                                            url = url,
                                            mimeType = mimeType,
                                            bytesDownloaded = bytesWritten,
                                            totalBytes = resolvedTotal,
                                            status = DownloadStatus.IN_PROGRESS.name,
                                            savedUri = uri.toString(),
                                            errorMessage = null,
                                            createdAt = createdAt
                                        )
                                    )
                                }
                            }
                        } ?: error("Could not open download output stream")
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        Pair(uri, bytesWritten)
                    } catch (err: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw err
                    }
                } else {
                    val dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: app.filesDir
                    if (!dir.exists()) dir.mkdirs()
                    val target = uniqueFile(dir, fileName)
                    try {
                        target.outputStream().use { out ->
                            while (true) {
                                ensureActive()
                                val read = stream.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                bytesWritten += read
                                val now = System.currentTimeMillis()
                                if (now - lastPersistMs >= 300L) {
                                    lastPersistMs = now
                                    repository.upsertDownload(
                                        DownloadEntity(
                                            id = id,
                                            fileName = fileName,
                                            url = url,
                                            mimeType = mimeType,
                                            bytesDownloaded = bytesWritten,
                                            totalBytes = resolvedTotal,
                                            status = DownloadStatus.IN_PROGRESS.name,
                                            savedUri = null,
                                            errorMessage = null,
                                            createdAt = createdAt
                                        )
                                    )
                                }
                            }
                        }
                        val contentUri = runCatching {
                            FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", target)
                        }.getOrElse { Uri.fromFile(target) }
                        Pair(contentUri, bytesWritten)
                    } catch (err: Throwable) {
                        runCatching { target.delete() }
                        throw err
                    }
                }
            }
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun uniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast(".", desiredName)
        val ext = desiredName.substringAfterLast(".", "")
        var counter = 1
        while (candidate.exists() && counter < 1000) {
            val nextName = if (ext.isNotEmpty()) "$base ($counter).$ext" else "$base ($counter)"
            candidate = File(dir, nextName)
            counter++
        }
        return candidate
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "anomah_download" }
    }

    private fun recordBlockedHost(tabId: String, rawHost: String) {
        val cleaned = rawHost.trim().ifBlank { "tracker" }
        updateTab(tabId) { tab ->
            val updatedHosts = (listOf(cleaned) + tab.recentBlockedHosts.filterNot { it == cleaned }).take(10)
            tab.copy(
                blockedTrackersCount = tab.blockedTrackersCount + 1,
                recentBlockedHosts = updatedHosts
            )
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTabState) -> BrowserTabState) {
        _tabs.update { list ->
            list.map { if (it.id == tabId) transform(it) else it }
        }
    }

    private fun isOnionHost(uri: String): Boolean {
        val host = runCatching { Uri.parse(uri).host?.lowercase().orEmpty() }.getOrDefault("")
        return host == "onion" || host.endsWith(".onion")
    }

    private fun resolveUserInputToUrl(input: String, engine: SearchEngine): String {
        val lower = input.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:")) {
            return input
        }
        val looksLikeDomain = !input.contains(" ") && (
            lower.endsWith(".onion") ||
                lower.contains(".onion/") ||
                (input.contains(".") && !input.startsWith("."))
            )
        return if (looksLikeDomain) {
            if (lower.contains(".onion")) "http://$input" else "https://$input"
        } else {
            val encoded = URLEncoder.encode(input, "UTF-8")
            engine.searchUrlTemplate.replace("%s", encoded)
        }
    }

    private fun handleSessionProcessCrash(tabId: String, bannerMessage: String) {
        val dead = sessionMap.remove(tabId)
        runCatching { dead?.close() }
        geckoManager.stopBackgroundMediaService()

        val tab = _tabs.value.firstOrNull { it.id == tabId }
        updateTab(tabId) {
            it.copy(
                isLoading = false,
                isFullscreen = false,
                progress = 0
            )
        }

        if (tabId == _activeTabId.value) {
            if (tab != null && !tab.isHome && tab.url.isNotBlank() &&
                torState.value.status == TorConnectionStatus.CONNECTED
            ) {
                val fresh = getOrCreateSessionForTab(tabId)
                _activeGeckoSession.value = fresh
                runCatching { fresh.loadUri(tab.url) }
            } else {
                _activeGeckoSession.value = null
            }
            _statusBanner.value = bannerMessage
        }
    }

    private fun mapWebRequestError(uri: String, error: WebRequestError): TabLoadError {
        val isOnion = uri.contains(".onion", ignoreCase = true)
        return when (error.code) {
            WebRequestError.ERROR_PROXY_CONNECTION_REFUSED,
            WebRequestError.ERROR_UNKNOWN_PROXY_HOST -> TabLoadError(
                uri = uri,
                title = "Tor Proxy Not Responding",
                summary = "The local Tor SOCKS5 tunnel is unavailable or restarting.",
                hint = "Tap New Tor Circuit or check Bridge Settings if your network blocks Tor."
            )
            WebRequestError.ERROR_HTTPS_ONLY -> TabLoadError(
                uri = uri,
                title = "HTTPS-Only Blocked Site",
                summary = "This website does not support encrypted HTTPS connections.",
                hint = "If you trust this destination, you can temporarily disable HTTPS-Only Mode in Privacy Settings.",
                isHttpsOnlyError = true
            )
            WebRequestError.ERROR_SECURITY_SSL,
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            WebRequestError.ERROR_BAD_HSTS_CERT -> TabLoadError(
                uri = uri,
                title = "Untrusted Security Certificate",
                summary = "Anomah Tor could not verify the HTTPS certificate for this site.",
                hint = "A malicious exit relay or misconfigured server may be interfering. Try a New Tor Circuit.",
                isSslOrCertError = true
            )
            WebRequestError.ERROR_UNKNOWN_HOST,
            WebRequestError.ERROR_CONNECTION_REFUSED,
            WebRequestError.ERROR_NET_TIMEOUT,
            WebRequestError.ERROR_NET_RESET,
            WebRequestError.ERROR_NET_INTERRUPT,
            WebRequestError.ERROR_OFFLINE -> {
                if (isOnion) {
                    TabLoadError(
                        uri = uri,
                        title = "Onion Service Unreachable",
                        summary = "Could not reach this .onion address through the current Tor circuit.",
                        hint = "Hidden services frequently go offline or take extra time to build a rendezvous circuit. Retry or request a New Circuit."
                    )
                } else {
                    TabLoadError(
                        uri = uri,
                        title = "Unable to Connect Over Tor",
                        summary = "The destination server timed out, refused the connection, or is blocking Tor exit relays.",
                        hint = "Try requesting a New Tor Circuit to switch to a fresh Exit relay, or switch Bridges."
                    )
                }
            }
            else -> TabLoadError(
                uri = uri,
                title = "Page Failed to Load",
                summary = "An error occurred while loading this page through Tor.",
                hint = "Check the address and retry, or rotate to a fresh Tor circuit."
            )
        }
    }

    override fun onCleared() {
        activeDownloadJobs.values.forEach { it.cancel() }
        activeDownloadJobs.clear()
        sessionMap.values.forEach { runCatching { it.close() } }
        sessionMap.clear()
        super.onCleared()
    }
}
