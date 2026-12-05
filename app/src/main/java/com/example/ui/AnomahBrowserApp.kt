package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.SitePermissionKind
import com.example.tor.TorConnectionStatus
import com.example.ui.components.AddShortcutDialog
import com.example.ui.components.BookmarksModalSheet
import com.example.ui.components.BridgesConfigDialog
import com.example.ui.components.BrowserBottomBar
import com.example.ui.components.CircuitViewerModalSheet
import com.example.ui.components.ConnectionGateCard
import com.example.ui.components.DownloadsModalSheet
import com.example.ui.components.FindInPageBar
import com.example.ui.components.GeckoWebViewContainer
import com.example.ui.components.HomeNewTabScreen
import com.example.ui.components.OmniboxTopBar
import com.example.ui.components.SettingsModalSheet
import com.example.ui.components.ShieldPanelModalSheet
import com.example.ui.components.TabsModalSheet
import com.example.ui.components.WallpaperBackground
import com.example.ui.theme.AnomahTorTheme

@Composable
fun AnomahBrowserApp(viewModel: BrowserViewModel) {
    val context = LocalContext.current
    val torState by viewModel.torState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeGeckoSession.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val activeSheet by viewModel.activeSheet.collectAsStateWithLifecycle()
    val findInPage by viewModel.findInPage.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val pendingPermission by viewModel.pendingPermission.collectAsStateWithLifecycle()
    val showNewIdConfirm by viewModel.showNewIdentityConfirm.collectAsStateWithLifecycle()
    val showClearDataConfirm by viewModel.showClearDataConfirm.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    // Request POST_NOTIFICATIONS gracefully on Android 13+ for foreground Tor & Media notifications
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Runtime permission bridge for GeckoSession.PermissionDelegate (Camera, Mic, Location)
    val sitePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { results ->
            val allGranted = results.values.all { it }
            viewModel.resolvePendingPermission(allGranted)
        }
    )

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    // Immersive system bars during HTML5 fullscreen video playback
    val view = LocalView.current
    DisposableEffect(activeTab.isFullscreen) {
        val activity = generateSequence(view.context) { ctx ->
            (ctx as? ContextWrapper)?.baseContext
        }.filterIsInstance<Activity>().firstOrNull()
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (activeTab.isFullscreen) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (activeTab.isFullscreen && window != null) {
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // BackHandler for Fullscreen, Find-in-Page, Sheets, and GeckoSession navigation stack
    BackHandler(
        enabled = activeSheet != ActiveModalSheet.NONE ||
            activeTab.isFullscreen ||
            findInPage.isVisible ||
            !activeTab.isHome
    ) {
        when {
            activeSheet != ActiveModalSheet.NONE -> viewModel.closeSheet()
            activeTab.isFullscreen -> viewModel.exitFullscreen()
            findInPage.isVisible -> viewModel.hideFindInPage()
            !activeTab.isHome -> viewModel.goBack()
        }
    }

    val isBookmarked = bookmarks.any { it.url == activeTab.url }
    val torConnected = torState.status == TorConnectionStatus.CONNECTED

    AnomahTorTheme(themeMode = prefs.themeMode) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (!activeTab.isFullscreen && torConnected && !activeTab.isHome) {
                    Column {
                        OmniboxTopBar(
                            tab = activeTab,
                            shieldEnabled = prefs.trackingShieldEnabled,
                            torConnected = torConnected,
                            onSubmitUrlOrSearch = viewModel::openUrlOrSearch,
                            onReloadOrStop = viewModel::reloadOrStop,
                            onShieldClick = { viewModel.openSheet(ActiveModalSheet.SHIELD) },
                            onBadgeClick = { viewModel.openSheet(ActiveModalSheet.CIRCUIT_VIEWER) }
                        )
                        AnimatedVisibility(visible = findInPage.isVisible) {
                            FindInPageBar(
                                state = findInPage,
                                onQueryChange = viewModel::updateFindQuery,
                                onFindPrev = { viewModel.findNext(forward = false) },
                                onFindNext = { viewModel.findNext(forward = true) },
                                onClose = viewModel::hideFindInPage
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (!activeTab.isFullscreen) {
                    BrowserBottomBar(
                        tab = activeTab,
                        tabsCount = tabs.size,
                        isBookmarked = isBookmarked,
                        onBack = { viewModel.goBack() },
                        onForward = { viewModel.goForward() },
                        onHome = viewModel::goHome,
                        onOpenTabs = { viewModel.openSheet(ActiveModalSheet.TABS) },
                        onNewIdentity = { viewModel.setShowNewIdentityConfirm(true) },
                        onNewTab = { viewModel.createNewTab() },
                        onToggleBookmark = viewModel::toggleBookmarkCurrentPage,
                        onFindInPage = viewModel::showFindInPage,
                        onToggleDesktopMode = viewModel::toggleActiveTabDesktopMode,
                        onOpenBookmarks = { viewModel.openSheet(ActiveModalSheet.BOOKMARKS) },
                        onOpenDownloads = { viewModel.openSheet(ActiveModalSheet.DOWNLOADS) },
                        onOpenCircuitViewer = { viewModel.openSheet(ActiveModalSheet.CIRCUIT_VIEWER) },
                        onOpenBridges = { viewModel.openSheet(ActiveModalSheet.BRIDGES) },
                        onClearSessionData = { viewModel.setShowClearDataConfirm(true) },
                        onOpenSettings = { viewModel.openSheet(ActiveModalSheet.SETTINGS) }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (!torConnected) {
                    // Fail-Closed Connection / Bootstrap Gate
                    WallpaperBackground(wallpaperStyle = prefs.wallpaperStyle) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.statusBars),
                            contentAlignment = Alignment.Center
                        ) {
                            ConnectionGateCard(
                                torState = torState,
                                bridgeType = prefs.bridgeType,
                                onConnectClick = viewModel::connectTor,
                                onDisconnectClick = viewModel::disconnectTor,
                                onConfigureBridgesClick = { viewModel.openSheet(ActiveModalSheet.BRIDGES) }
                            )
                        }
                    }
                } else if (activeTab.isHome) {
                    // Home / New Tab Page (Model 1: Obsidian Minimal)
                    WallpaperBackground(wallpaperStyle = prefs.wallpaperStyle) {
                        HomeNewTabScreen(
                            torState = torState,
                            preferences = prefs,
                            shortcuts = shortcuts,
                            onSearchSubmit = viewModel::openUrlOrSearch,
                            onSelectSearchEngine = viewModel::setSearchEngine,
                            onOpenCircuitViewer = { viewModel.openSheet(ActiveModalSheet.CIRCUIT_VIEWER) },
                            onOpenShield = { viewModel.openSheet(ActiveModalSheet.SHIELD) },
                            onOpenSettings = { viewModel.openSheet(ActiveModalSheet.SETTINGS) },
                            onOpenAddShortcut = { viewModel.openSheet(ActiveModalSheet.ADD_SHORTCUT) },
                            onDeleteShortcut = viewModel::deleteShortcut
                        )
                    }
                } else {
                    // Real Mozilla GeckoView Web Surface
                    GeckoWebViewContainer(
                        session = activeSession,
                        modifier = Modifier.fillMaxWidth().fillMaxSize()
                    )
                }
            }
        }

        // Modal Bottom Sheets & Dialogs
        when (activeSheet) {
            ActiveModalSheet.TABS -> TabsModalSheet(
                tabs = tabs,
                activeTabId = activeTab.id,
                onSelectTab = viewModel::selectTab,
                onCloseTab = viewModel::closeTab,
                onNewTab = { viewModel.createNewTab() },
                onCloseAllTabs = viewModel::closeAllTabs,
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.BOOKMARKS -> BookmarksModalSheet(
                bookmarks = bookmarks,
                onOpenUrl = viewModel::openUrlOrSearch,
                onDeleteBookmark = viewModel::deleteBookmark,
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.DOWNLOADS -> DownloadsModalSheet(
                downloads = downloads,
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.CIRCUIT_VIEWER -> CircuitViewerModalSheet(
                torState = torState,
                onRefreshCircuits = viewModel::refreshCircuits,
                onNewIdentity = {
                    viewModel.closeSheet()
                    viewModel.setShowNewIdentityConfirm(true)
                },
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.SETTINGS -> SettingsModalSheet(
                torState = torState,
                preferences = prefs,
                onToggleTorConnection = {
                    if (torState.status == TorConnectionStatus.DISCONNECTED ||
                        torState.status == TorConnectionStatus.ERROR
                    ) {
                        viewModel.connectTor()
                    } else {
                        viewModel.disconnectTor()
                    }
                },
                onToggleAutoConnectTor = viewModel::setAutoConnectTor,
                onOpenBridges = { viewModel.openSheet(ActiveModalSheet.BRIDGES) },
                onOpenCircuitViewer = { viewModel.openSheet(ActiveModalSheet.CIRCUIT_VIEWER) },
                onSelectSecurityLevel = viewModel::setSecurityLevel,
                onToggleTrackingShield = viewModel::setTrackingShield,
                onToggleAggressiveAdBlock = viewModel::setAggressiveAdBlock,
                onToggleHttpsOnly = viewModel::setHttpsOnly,
                onToggleResistFingerprinting = viewModel::setResistFingerprinting,
                onToggleWebRtcLock = viewModel::setWebRtcLock,
                onRequestClearSessionData = { viewModel.setShowClearDataConfirm(true) },
                onSelectSearchEngine = viewModel::setSearchEngine,
                onSelectThemeMode = viewModel::setThemeMode,
                onSelectWallpaperStyle = viewModel::setWallpaperStyle,
                onToggleShowShortcutsOnHome = viewModel::setShowShortcutsOnHome,
                onToggleDesktopDefault = viewModel::setDesktopModeDefault,
                onToggleBackgroundMedia = viewModel::setBackgroundMedia,
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.SHIELD -> ShieldPanelModalSheet(
                tab = activeTab,
                shieldEnabled = prefs.trackingShieldEnabled,
                aggressiveAdBlock = prefs.aggressiveAdBlock,
                onToggleShield = viewModel::setTrackingShield,
                onToggleAggressiveAdBlock = viewModel::setAggressiveAdBlock,
                onOpenPrivacySettings = { viewModel.openSheet(ActiveModalSheet.SETTINGS) },
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.BRIDGES -> BridgesConfigDialog(
                currentType = prefs.bridgeType,
                currentCustomLines = prefs.customBridgeLines,
                onSave = viewModel::saveBridgeConfiguration,
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.ADD_SHORTCUT -> AddShortcutDialog(
                onAdd = viewModel::addShortcut,
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.NONE -> Unit
        }

        // New Identity Confirmation Dialog
        if (showNewIdConfirm) {
            AlertDialog(
                onDismissRequest = { viewModel.setShowNewIdentityConfirm(false) },
                title = { Text("New Tor Identity?") },
                text = {
                    Text(
                        "Anomah Tor will close all active private tabs, clear cookies and cache, and rotate to a fresh Tor circuit (SIGNAL NEWNYM)."
                    )
                },
                confirmButton = {
                    Button(onClick = viewModel::requestNewIdentityConfirmed) {
                        Text("Rotate Identity")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.setShowNewIdentityConfirm(false) }) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Clear Session Data Confirmation Dialog
        if (showClearDataConfirm) {
            AlertDialog(
                onDismissRequest = { viewModel.setShowClearDataConfirm(false) },
                title = { Text("Clear Session Data?") },
                text = {
                    Text(
                        "This closes all open private tabs and wipes cookies, cache, and site storage. Local bookmarks and shortcuts are kept."
                    )
                },
                confirmButton = {
                    Button(onClick = viewModel::clearSessionDataConfirmed) {
                        Text("Clear Data")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.setShowClearDataConfirm(false) }) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Site Permission Bridge Dialog (Camera / Microphone / Location)
        pendingPermission?.let { perm ->
            val kindLabel = when (perm.kind) {
                SitePermissionKind.CAMERA -> "Camera"
                SitePermissionKind.MICROPHONE -> "Microphone"
                SitePermissionKind.LOCATION -> "Approximate Location"
                SitePermissionKind.ANDROID_HARDWARE -> "Device Hardware"
            }
            AlertDialog(
                onDismissRequest = { viewModel.resolvePendingPermission(false) },
                title = { Text("Allow $kindLabel Access?") },
                text = {
                    Text("${perm.host} is requesting access to $kindLabel. Granting site permissions can expose hardware identifiers.")
                },
                confirmButton = {
                    Button(onClick = {
                        val missing = perm.androidPermissions.filter {
                            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                        }
                        if (missing.isEmpty()) {
                            viewModel.resolvePendingPermission(true)
                        } else {
                            sitePermLauncher.launch(missing.toTypedArray())
                        }
                    }) {
                        Text("Allow")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.resolvePendingPermission(false) }) {
                        Text("Deny")
                    }
                }
            )
        }
    }
}
