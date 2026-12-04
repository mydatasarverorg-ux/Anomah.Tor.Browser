package com.example.ui

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AnomahApplication
import com.example.browser.BrowserTabState
import com.example.browser.DownloadItem
import com.example.browser.DownloadStatus
import com.example.browser.FindInPageState
import com.example.browser.PendingSitePermission
import com.example.browser.SitePermissionKind
import com.example.data.local.BookmarkEntity
import com.example.data.local.ShortcutEntity
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.BridgeType
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.SecurityLevel
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.WallpaperStyle
import com.example.tor.TorConnectionStatus
import com.example.tor.TorUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

enum class ActiveModalSheet {
    NONE,
    TABS,
    BOOKMARKS,
    CIRCUIT_VIEWER,
    SETTINGS,
    DOWNLOADS,
    BRIDGES,
    ADD_SHORTCUT,
    SHIELD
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

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    private val _pendingPermission = MutableStateFlow<PendingSitePermission?>(null)
    val pendingPermission: StateFlow<PendingSitePermission?> = _pendingPermission.asStateFlow()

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

        // Observe Tor connection becoming ready to load any queued URL
        viewModelScope.launch {
            torState.collect { state ->
                if (state.status == TorConnectionStatus.CONNECTED) {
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

        val resolvedUrl = resolveUserInputToUrl(trimmed, preferences.value.searchEngine)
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
                recentBlockedHosts = emptyList()
            )
        }
        session.loadUri(url)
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
                recentBlockedHosts = emptyList()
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
        val session = sessionMap[tab.id] ?: return
        if (tab.isLoading) {
            runCatching { session.stop() }
            updateTab(tab.id) { it.copy(isLoading = false, progress = 0) }
        } else if (!tab.isHome && tab.url.isNotBlank()) {
            if (torState.value.status != TorConnectionStatus.CONNECTED) {
                pendingUrlOnTorReady = tab.url
                connectTor()
                return
            }
            if (session.isOpen) {
                runCatching { session.reload() }
            } else {
                loadUrlInActiveTab(tab.url)
            }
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
        syncGeckoSettings()
    }

    fun setResistFingerprinting(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setResistFingerprinting(enabled)
        syncGeckoSettings()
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

    fun setShowShortcutsOnHome(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setShowShortcutsOnHome(enabled)
    }

    fun saveBridgeConfiguration(type: BridgeType, customLines: String, reconnectNow: Boolean) {
        viewModelScope.launch {
            repository.preferences.setBridgeConfig(type, customLines)
            torManager.configureBridges(type, customLines)
            if (reconnectNow) {
                torManager.disconnect()
                torManager.connect(type, customLines)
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

    private suspend fun syncGeckoSettings() {
        val latest = repository.userPreferences.first()
        val runtime = geckoManager.getOrCreateRuntime(latest, torState.value.socksPort)
        geckoManager.applyRuntimePreferences(runtime, latest)
    }

    private fun getOrCreateSessionForTab(tabId: String): GeckoSession {
        sessionMap[tabId]?.let { return it }

        val tab = _tabs.value.firstOrNull { it.id == tabId }
        val prefs = preferences.value
        val session = geckoManager.createSession(
            prefs = prefs,
            socksPort = torState.value.socksPort,
            desktopMode = tab?.desktopMode ?: prefs.desktopModeDefault
        )

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                updateTab(tabId) {
                    it.copy(
                        isHome = false,
                        url = url,
                        isOnion = url.contains(".onion", ignoreCase = true),
                        isLoading = true,
                        progress = 10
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
                updateTab(tabId) {
                    it.copy(
                        isSecure = secure || it.url.contains(".onion", ignoreCase = true),
                        securityHost = securityInfo.host ?: ""
                    )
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
                // Fail-closed: never allow network request unless Tor daemon is CONNECTED
                val uri = request.uri
                if (!uri.startsWith("about:") && torState.value.status != TorConnectionStatus.CONNECTED) {
                    pendingUrlOnTorReady = uri
                    _statusBanner.value = "Blocked request until Tor circuit is connected"
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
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

    private fun handleTorDownload(response: WebResponse) {
        val id = UUID.randomUUID().toString()
        val rawContentType = response.headers["Content-Type"]
            ?: response.headers["content-type"]
            ?: "application/octet-stream"
        val mime = rawContentType.substringBefore(";").trim()
        val rawPathName = runCatching {
            Uri.parse(response.uri).lastPathSegment?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "download"
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        val fileName = if (rawPathName.contains(".")) rawPathName
        else if (!ext.isNullOrBlank()) "$rawPathName.$ext"
        else rawPathName

        val item = DownloadItem(
            id = id,
            fileName = fileName,
            url = response.uri,
            mimeType = mime,
            status = DownloadStatus.IN_PROGRESS
        )
        _downloads.update { listOf(item) + it }
        _statusBanner.value = "Downloading $fileName via Tor..."

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val savedUri = saveResponseViaTor(response, fileName, mime)
                _downloads.update { list ->
                    list.map {
                        if (it.id == id) it.copy(status = DownloadStatus.COMPLETED, savedUri = savedUri)
                        else it
                    }
                }
                withContext(Dispatchers.Main) {
                    _statusBanner.value = "Saved $fileName"
                }
            } catch (e: Exception) {
                _downloads.update { list ->
                    list.map {
                        if (it.id == id) {
                            it.copy(status = DownloadStatus.FAILED, errorMessage = e.localizedMessage)
                        } else it
                    }
                }
                withContext(Dispatchers.Main) {
                    _statusBanner.value = "Download failed: ${e.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    private fun saveResponseViaTor(response: WebResponse, fileName: String, mimeType: String): Uri? {
        val input: InputStream = response.body ?: run {
            val socksProxy = Proxy(
                Proxy.Type.SOCKS,
                InetSocketAddress("127.0.0.1", torState.value.socksPort)
            )
            URL(response.uri).openConnection(socksProxy).getInputStream()
        }

        input.use { stream ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AnomahTor")
                }
                val resolver = app.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create MediaStore download entry")
                resolver.openOutputStream(uri)?.use { out ->
                    stream.copyTo(out)
                }
                return uri
            } else {
                val dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: app.filesDir
                val target = File(dir, fileName)
                target.outputStream().use { out -> stream.copyTo(out) }
                return Uri.fromFile(target)
            }
        }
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

    override fun onCleared() {
        sessionMap.values.forEach { runCatching { it.close() } }
        sessionMap.clear()
        super.onCleared()
    }
}
