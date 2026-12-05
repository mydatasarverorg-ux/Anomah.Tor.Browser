package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.DownloadItem
import com.example.browser.PendingWebPrompt
import com.example.browser.SitePermissionKind
import com.example.tor.TorConnectionStatus
import com.example.ui.components.AddShortcutDialog
import com.example.ui.components.BookmarksModalSheet
import com.example.ui.components.BridgesConfigDialog
import com.example.ui.components.BrowserBottomBar
import com.example.ui.components.CircuitViewerModalSheet
import com.example.ui.components.ConnectionGateCard
import com.example.ui.components.ContextMenuSheet
import com.example.ui.components.DownloadsModalSheet
import com.example.ui.components.FindInPageBar
import com.example.ui.components.GeckoWebViewContainer
import com.example.ui.components.HomeNewTabScreen
import com.example.ui.components.OmniboxTopBar
import com.example.ui.components.PageInfoModalSheet
import com.example.ui.components.SettingsModalSheet
import com.example.ui.components.ShieldPanelModalSheet
import com.example.ui.components.TabLoadErrorOverlay
import com.example.ui.components.TabsModalSheet
import com.example.ui.components.WallpaperBackground
import com.example.ui.components.WebPromptHost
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
    val pendingExternalLink by viewModel.pendingExternalLink.collectAsStateWithLifecycle()
    val pendingContextMenu by viewModel.pendingContextMenu.collectAsStateWithLifecycle()
    val pendingWebPrompt by viewModel.pendingWebPrompt.collectAsStateWithLifecycle()
    val pendingShareRequest by viewModel.pendingShareRequest.collectAsStateWithLifecycle()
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

    // Zero-permission SAF launchers for <input type="file">
    var activeFilePrompt by remember { mutableStateOf<PendingWebPrompt.FilePicker?>(null) }
    val singleFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            activeFilePrompt?.onResolve(if (uri != null) listOf(uri) else emptyList())
            activeFilePrompt = null
        }
    )
    val multiFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            activeFilePrompt?.onResolve(uris)
            activeFilePrompt = null
        }
    )

    LaunchedEffect(pendingShareRequest) {
        val req = pendingShareRequest ?: return@LaunchedEffect
        val ok = sharePlainText(context, req.title, req.text)
        viewModel.completeShareRequest(ok)
    }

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

    // Apply FLAG_SECURE to blank Recent Apps previews & prevent unauthorized screenshots
    DisposableEffect(prefs.screenSecurityEnabled) {
        val activity = generateSequence(view.context) { ctx ->
            (ctx as? ContextWrapper)?.baseContext
        }.filterIsInstance<Activity>().firstOrNull()
        val window = activity?.window
        if (window != null) {
            if (prefs.screenSecurityEnabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose { }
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
                            onBadgeClick = { viewModel.openSheet(ActiveModalSheet.PAGE_INFO) }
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
                        onCopyUrl = {
                            if (activeTab.url.isNotBlank()) {
                                copyTextToClipboard(context, "URL", activeTab.url)
                                viewModel.showStatusMessage("URL copied to clipboard")
                            }
                        },
                        onSharePage = {
                            if (activeTab.url.isNotBlank()) {
                                sharePlainText(context, activeTab.title, activeTab.url)
                            }
                        },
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
                    // Real Mozilla GeckoView Web Surface + Pull-to-Refresh + Custom Error Page Overlay
                    Box(modifier = Modifier.fillMaxSize()) {
                        GeckoWebViewContainer(
                            session = activeSession,
                            isAtTop = activeTab.isScrollAtTop,
                            isLoading = activeTab.isLoading,
                            onRefresh = viewModel::refreshActivePage,
                            modifier = Modifier.fillMaxSize()
                        )
                        activeTab.loadError?.let { err ->
                            TabLoadErrorOverlay(
                                error = err,
                                onRetry = viewModel::retryActiveTabError,
                                onNewCircuit = { viewModel.setShowNewIdentityConfirm(true) },
                                onOpenBridges = { viewModel.openSheet(ActiveModalSheet.BRIDGES) },
                                onOpenPrivacySettings = { viewModel.openSheet(ActiveModalSheet.SETTINGS) },
                                onGoHome = viewModel::goHome
                            )
                        }
                    }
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
                onOpenDownload = { item ->
                    openDownloadItem(context, item, viewModel::showStatusMessage)
                },
                onShareDownload = { item ->
                    shareDownloadItem(context, item, viewModel::showStatusMessage)
                },
                onCancelDownload = viewModel::cancelDownload,
                onRetryDownload = viewModel::retryDownload,
                onDeleteDownload = viewModel::deleteDownload,
                onClearFinishedDownloads = viewModel::clearFinishedDownloads,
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
                onToggleOnionOnlyMode = viewModel::setOnionOnlyMode,
                onOpenBridges = { viewModel.openSheet(ActiveModalSheet.BRIDGES) },
                onOpenCircuitViewer = { viewModel.openSheet(ActiveModalSheet.CIRCUIT_VIEWER) },
                onSelectSecurityLevel = viewModel::setSecurityLevel,
                onToggleTrackingShield = viewModel::setTrackingShield,
                onToggleAggressiveAdBlock = viewModel::setAggressiveAdBlock,
                onToggleHttpsOnly = viewModel::setHttpsOnly,
                onToggleResistFingerprinting = viewModel::setResistFingerprinting,
                onToggleWebRtcLock = viewModel::setWebRtcLock,
                onToggleScreenSecurity = viewModel::setScreenSecurity,
                onClearWhitelistedSites = viewModel::clearWhitelistedSites,
                onRequestClearSessionData = { viewModel.setShowClearDataConfirm(true) },
                onSelectSearchEngine = viewModel::setSearchEngine,
                onSelectThemeMode = viewModel::setThemeMode,
                onSelectWallpaperStyle = viewModel::setWallpaperStyle,
                onToggleShowShortcutsOnHome = viewModel::setShowShortcutsOnHome,
                onToggleDesktopDefault = viewModel::setDesktopModeDefault,
                onToggleBackgroundMedia = viewModel::setBackgroundMedia,
                onToggleForceDarkWebsites = viewModel::setForceDarkWebsites,
                onChangePageZoom = viewModel::setPageZoomPercent,
                onDismiss = viewModel::closeSheet
            )
            ActiveModalSheet.SHIELD -> {
                val host = activeTab.securityHost.takeIf { it.isNotBlank() }
                    ?: runCatching { Uri.parse(activeTab.url).host.orEmpty() }.getOrDefault("")
                val isSiteWhitelisted = !activeTab.isHome && host.isNotBlank() && viewModel.isHostWhitelisted(host)
                ShieldPanelModalSheet(
                    tab = activeTab,
                    shieldEnabled = prefs.trackingShieldEnabled,
                    aggressiveAdBlock = prefs.aggressiveAdBlock,
                    isSiteWhitelisted = isSiteWhitelisted,
                    onToggleShield = viewModel::setTrackingShield,
                    onToggleAggressiveAdBlock = viewModel::setAggressiveAdBlock,
                    onToggleSiteShield = viewModel::toggleShieldForCurrentSite,
                    onOpenPrivacySettings = { viewModel.openSheet(ActiveModalSheet.SETTINGS) },
                    onDismiss = viewModel::closeSheet
                )
            }
            ActiveModalSheet.PAGE_INFO -> PageInfoModalSheet(
                tab = activeTab,
                preferences = prefs,
                onCopyUrl = { url ->
                    copyTextToClipboard(context, "URL", url)
                    viewModel.showStatusMessage("URL copied to clipboard")
                },
                onShareUrl = { url ->
                    sharePlainText(context, activeTab.title, url)
                },
                onZoomChange = viewModel::setPageZoomPercent,
                onToggleForceDark = viewModel::setForceDarkWebsites,
                onToggleDesktopMode = viewModel::toggleActiveTabDesktopMode,
                onOpenCircuitViewer = { viewModel.openSheet(ActiveModalSheet.CIRCUIT_VIEWER) },
                onOpenShield = { viewModel.openSheet(ActiveModalSheet.SHIELD) },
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

        // Link & Image Long-Press Context Menu
        pendingContextMenu?.let { menu ->
            ContextMenuSheet(
                menu = menu,
                onOpenNewTab = { url -> viewModel.createNewTab(openHome = false, initialUrl = url) },
                onCopyUrl = { url ->
                    copyTextToClipboard(context, "URL", url)
                    viewModel.showStatusMessage("Address copied to clipboard")
                },
                onShareUrl = { url ->
                    sharePlainText(context, menu.title ?: "Link", url)
                },
                onDownloadUrl = { url, title ->
                    viewModel.downloadUrlViaTor(url, title)
                },
                onDismiss = viewModel::dismissContextMenu
            )
        }

        // Website Dialogs, JS Alerts, HTTP Auth, Choice Menus, Date/Time & File Upload
        WebPromptHost(
            prompt = pendingWebPrompt,
            onLaunchFilePicker = { prompt ->
                activeFilePrompt = prompt
                val mimes = prompt.mimeTypes.toTypedArray()
                runCatching {
                    if (prompt.multiple) {
                        multiFileLauncher.launch(mimes)
                    } else {
                        singleFileLauncher.launch(mimes)
                    }
                }.onFailure {
                    activeFilePrompt = null
                    prompt.onResolve(emptyList())
                }
            }
        )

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

        // External App / IP Leak Guard Dialog
        pendingExternalLink?.let { ext ->
            AlertDialog(
                onDismissRequest = viewModel::dismissExternalLink,
                title = { Text("Open External App?") },
                text = {
                    Text(
                        "This ${ext.schemeLabel} link opens another Android app outside Anomah Tor. " +
                            "External apps bypass the Tor network and can expose your real IP address.\n\n${ext.uri}"
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val opened = runCatching {
                                val launchIntent = if (ext.uri.startsWith("intent:", ignoreCase = true)) {
                                    Intent.parseUri(ext.uri, Intent.URI_INTENT_SCHEME).apply {
                                        addCategory(Intent.CATEGORY_BROWSABLE)
                                        component = null
                                        selector = null
                                    }
                                } else {
                                    Intent(Intent.ACTION_VIEW, Uri.parse(ext.uri)).apply {
                                        addCategory(Intent.CATEGORY_BROWSABLE)
                                    }
                                }
                                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(launchIntent)
                                true
                            }.getOrDefault(false)
                            if (opened) {
                                viewModel.notifyExternalLinkHandled("Opened outside Tor")
                            } else {
                                viewModel.notifyExternalLinkHandled("No installed app can open ${ext.schemeLabel}")
                            }
                        }
                    ) {
                        Text("Open Anyway")
                    }
                },
                dismissButton = {
                    androidx.compose.foundation.layout.Row {
                        TextButton(
                            onClick = {
                                copyTextToClipboard(context, "Link", ext.uri)
                                viewModel.notifyExternalLinkHandled("Link copied safely")
                            }
                        ) {
                            Text("Copy")
                        }
                        TextButton(onClick = viewModel::dismissExternalLink) {
                            Text("Cancel")
                        }
                    }
                }
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

private fun sharePlainText(context: Context, title: String, text: String): Boolean {
    return runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (title.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, title)
            }
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, title.ifBlank { "Share via" }).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
}

private fun openDownloadItem(
    context: Context,
    item: DownloadItem,
    onMessage: (String) -> Unit
) {
    val uri = item.savedUri ?: run {
        onMessage("Downloaded file location unavailable")
        return
    }
    val opened = runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!opened) {
        onMessage("No app available to open ${item.fileName}")
    }
}

private fun shareDownloadItem(
    context: Context,
    item: DownloadItem,
    onMessage: (String) -> Unit
) {
    val uri = item.savedUri ?: run {
        onMessage("Downloaded file location unavailable")
        return
    }
    val shared = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${item.fileName}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
    if (!shared) {
        onMessage("Unable to share ${item.fileName}")
    }
}
