package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.SecurityLevel
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.WallpaperStyle
import com.example.tor.TorConnectionStatus
import com.example.tor.TorUiState
import com.example.ui.theme.StatusConnected

private enum class SettingsCategory(val title: String) {
    HOME("Settings"),
    TOR_NETWORK("Tor & Network"),
    PRIVACY_SECURITY("Privacy & Security"),
    SEARCH_BROWSING("Search & Browsing"),
    APPEARANCE_HOME("Appearance & Homepage"),
    PERMISSIONS("Site Permissions")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsModalSheet(
    torState: TorUiState,
    preferences: UserPreferences,
    onToggleTorConnection: () -> Unit,
    onToggleAutoConnectTor: (Boolean) -> Unit,
    onToggleOnionOnlyMode: (Boolean) -> Unit,
    onOpenBridges: () -> Unit,
    onOpenCircuitViewer: () -> Unit,
    onSelectSecurityLevel: (SecurityLevel) -> Unit,
    onToggleTrackingShield: (Boolean) -> Unit,
    onToggleAggressiveAdBlock: (Boolean) -> Unit,
    onToggleHttpsOnly: (Boolean) -> Unit,
    onToggleResistFingerprinting: (Boolean) -> Unit,
    onToggleWebRtcLock: (Boolean) -> Unit,
    onToggleScreenSecurity: (Boolean) -> Unit,
    onClearWhitelistedSites: () -> Unit,
    onRequestClearSessionData: () -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectWallpaperStyle: (WallpaperStyle) -> Unit,
    onToggleShowShortcutsOnHome: (Boolean) -> Unit,
    onToggleDesktopDefault: (Boolean) -> Unit,
    onToggleBackgroundMedia: (Boolean) -> Unit,
    onToggleForceDarkWebsites: (Boolean) -> Unit,
    onChangePageZoom: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeCategory by remember { mutableStateOf(SettingsCategory.HOME) }

    BackHandler(enabled = true) {
        if (activeCategory != SettingsCategory.HOME) {
            activeCategory = SettingsCategory.HOME
        } else {
            onDismiss()
        }
    }

    val cameraGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED
    val micGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    val locationGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    val torStatusValue = when (torState.status) {
        TorConnectionStatus.CONNECTED -> "Connected (${torState.bootstrapProgress}%)"
        TorConnectionStatus.BOOTSTRAPPING -> "Connecting (${torState.bootstrapProgress}%)"
        TorConnectionStatus.ERROR -> "Connection Error"
        TorConnectionStatus.DISCONNECTED -> "Disconnected"
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = activeCategory.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (activeCategory != SettingsCategory.HOME) {
                                    activeCategory = SettingsCategory.HOME
                                } else {
                                    onDismiss()
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (activeCategory) {
                        SettingsCategory.HOME -> {
                            item {
                                SettingsSectionCard(title = "CONNECTION & PRIVACY") {
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.Hub,
                                        title = "Tor & Network",
                                        subtitle = buildString {
                                            append("$torStatusValue • ${preferences.securityLevel.displayName}")
                                            if (preferences.onionOnlyMode) append(" • .onion Only")
                                        },
                                        onClick = { activeCategory = SettingsCategory.TOR_NETWORK },
                                        tag = "settings_cat_tor"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.Shield,
                                        title = "Privacy & Security",
                                        subtitle = buildString {
                                            append(if (preferences.trackingShieldEnabled) "Shield On" else "Shield Off")
                                            if (preferences.trackingShieldEnabled && preferences.aggressiveAdBlock) {
                                                append(" • Ad-Block")
                                            }
                                            append(if (preferences.httpsOnlyMode) " • HTTPS-Only" else "")
                                            append(if (preferences.webrtcLockEnabled) " • WebRTC Locked" else "")
                                        },
                                        onClick = { activeCategory = SettingsCategory.PRIVACY_SECURITY },
                                        tag = "settings_cat_privacy"
                                    )
                                }
                            }

                            item {
                                SettingsSectionCard(title = "BROWSING & LOOK") {
                                    SettingsCategoryRow(
                                        icon = Icons.Rounded.Search,
                                        title = "Search & Browsing",
                                        subtitle = "${preferences.searchEngine.displayName} • ${if (preferences.desktopModeDefault) "Desktop Default" else "Mobile Default"}",
                                        onClick = { activeCategory = SettingsCategory.SEARCH_BROWSING },
                                        tag = "settings_cat_browsing"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.ColorLens,
                                        title = "Appearance & Homepage",
                                        subtitle = "${preferences.themeMode.displayName} • ${preferences.wallpaperStyle.displayName}",
                                        onClick = { activeCategory = SettingsCategory.APPEARANCE_HOME },
                                        tag = "settings_cat_appearance"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    val permSummary = "Cam: ${if (cameraGranted) "Allowed" else "Ask"} • Mic: ${if (micGranted) "Allowed" else "Ask"}"
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.VerifiedUser,
                                        title = "Site Permissions",
                                        subtitle = permSummary,
                                        onClick = { activeCategory = SettingsCategory.PERMISSIONS },
                                        tag = "settings_cat_permissions"
                                    )
                                }
                            }

                            item {
                                SettingsSectionCard(title = "ABOUT") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = null,
                                                tint = StatusConnected,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = "Anomah Tor",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Text(
                                            text = "Version MA004",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Build by Mahi Muhtasim",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        SettingsCategory.TOR_NETWORK -> {
                            item {
                                SettingsSectionCard(title = "TOR DAEMON") {
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.PowerSettingsNew,
                                        title = if (torState.status == TorConnectionStatus.DISCONNECTED ||
                                            torState.status == TorConnectionStatus.ERROR
                                        ) {
                                            "Connect to Tor"
                                        } else {
                                            "Disconnect Tor"
                                        },
                                        subtitle = torStatusValue,
                                        onClick = onToggleTorConnection,
                                        tag = "settings_tor_status"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.PowerSettingsNew,
                                        title = "Auto-Connect on Launch",
                                        subtitle = "Start Tor automatically when opening Anomah Tor",
                                        checked = preferences.autoConnectTor,
                                        onCheckedChange = onToggleAutoConnectTor,
                                        tag = "settings_auto_connect"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.Router,
                                        title = "Bridges & Proxy",
                                        subtitle = preferences.bridgeType.displayName,
                                        onClick = onOpenBridges,
                                        tag = "settings_bridges"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.Hub,
                                        title = "Circuit Info",
                                        subtitle = "${torState.primaryCircuit?.nodes?.size ?: 0} relays in active circuit",
                                        onClick = onOpenCircuitViewer,
                                        tag = "settings_circuit_info"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.Public,
                                        title = ".onion Only Mode (Dark Web)",
                                        subtitle = "Allow only .onion sites & Onion search; block clearnet (off by default)",
                                        checked = preferences.onionOnlyMode,
                                        onCheckedChange = onToggleOnionOnlyMode,
                                        tag = "settings_onion_only_mode"
                                    )
                                }
                            }

                            item {
                                SettingsSectionCard(title = "SECURITY LEVEL") {
                                    SecurityLevel.entries.forEachIndexed { index, level ->
                                        if (index > 0) {
                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                        }
                                        SettingsRadioRow(
                                            title = level.displayName,
                                            subtitle = level.summary,
                                            selected = preferences.securityLevel == level,
                                            onClick = { onSelectSecurityLevel(level) },
                                            tag = "settings_security_${level.name.lowercase()}"
                                        )
                                    }
                                }
                            }
                        }

                        SettingsCategory.PRIVACY_SECURITY -> {
                            item {
                                SettingsSectionCard(title = "TRACKING & LEAK PROTECTION") {
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.Shield,
                                        title = "Tracking & Ad Shield",
                                        subtitle = "Blocks ads, pop-ups & trackers automatically (Strict ETP)",
                                        checked = preferences.trackingShieldEnabled,
                                        onCheckedChange = onToggleTrackingShield,
                                        tag = "settings_tracking_shield"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.Security,
                                        title = "Strict Heuristic & Telemetry Filter",
                                        subtitle = "Extra URL heuristics & analytics script blocking (off by default for speed)",
                                        checked = preferences.trackingShieldEnabled && preferences.aggressiveAdBlock,
                                        onCheckedChange = onToggleAggressiveAdBlock,
                                        tag = "settings_aggressive_adblock"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = Icons.Rounded.Lock,
                                        title = "HTTPS-Only Mode",
                                        subtitle = "Force HTTPS upgrades on clearnet sites (off by default for speed)",
                                        checked = preferences.httpsOnlyMode,
                                        onCheckedChange = onToggleHttpsOnly,
                                        tag = "settings_https_only"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.Fingerprint,
                                        title = "Anti-Fingerprinting (RFP)",
                                        subtitle = "Harden viewport, timezone & JS timers (off by default for speed)",
                                        checked = preferences.resistFingerprinting,
                                        onCheckedChange = onToggleResistFingerprinting,
                                        tag = "settings_rfp"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.VerifiedUser,
                                        title = "WebRTC IP Leak Lock",
                                        subtitle = "Disable RTCPeerConnection to prevent IP leaks",
                                        checked = preferences.webrtcLockEnabled,
                                        onCheckedChange = onToggleWebRtcLock,
                                        tag = "settings_webrtc_lock"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = Icons.Rounded.Lock,
                                        title = "Screenshot & Recents Lock",
                                        subtitle = "Hide preview in Recent Apps and block screenshots (FLAG_SECURE)",
                                        checked = preferences.screenSecurityEnabled,
                                        onCheckedChange = onToggleScreenSecurity,
                                        tag = "settings_screen_security"
                                    )
                                }
                            }

                            item {
                                SettingsSectionCard(title = "SESSION DATA & EXCEPTIONS") {
                                    if (preferences.shieldDisabledHosts.isNotEmpty()) {
                                        SettingsCategoryRow(
                                            icon = AnomahIcons.Shield,
                                            title = "Reset Whitelisted Sites (${preferences.shieldDisabledHosts.size})",
                                            subtitle = "Re-enable Anomah Shield on all paused websites",
                                            onClick = onClearWhitelistedSites,
                                            tag = "settings_clear_whitelist"
                                        )
                                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.DeleteSweep,
                                        title = "Clear Session Data",
                                        subtitle = "Close private tabs and wipe cookies, cache & storage",
                                        onClick = onRequestClearSessionData,
                                        tag = "settings_clear_data"
                                    )
                                }
                            }
                        }

                        SettingsCategory.SEARCH_BROWSING -> {
                            item {
                                SettingsSectionCard(title = "DEFAULT SEARCH ENGINE") {
                                    SearchEngine.entries.forEachIndexed { index, engine ->
                                        if (index > 0) {
                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                        }
                                        SettingsRadioRow(
                                            title = engine.displayName,
                                            subtitle = engine.host,
                                            selected = preferences.searchEngine == engine,
                                            onClick = { onSelectSearchEngine(engine) },
                                            tag = "settings_engine_${engine.name.lowercase()}"
                                        )
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = "VIEWPORT, DISPLAY & MEDIA") {
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.DarkMode,
                                        title = "Force Dark Mode for Websites",
                                        subtitle = "Automatically darken bright light-themed websites",
                                        checked = preferences.forceDarkWebsites,
                                        onCheckedChange = onToggleForceDarkWebsites,
                                        tag = "settings_force_dark_websites"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                            .testTag("settings_text_zoom"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = AnomahIcons.FormatSize,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Default Text Size", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "Adjust webpage font scale (${preferences.pageZoomPercent}%)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        androidx.compose.material3.OutlinedButton(
                                            onClick = { onChangePageZoom((preferences.pageZoomPercent - 10).coerceAtLeast(70)) },
                                            enabled = preferences.pageZoomPercent > 70,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("-")
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        androidx.compose.material3.OutlinedButton(
                                            onClick = { onChangePageZoom((preferences.pageZoomPercent + 10).coerceAtMost(175)) },
                                            enabled = preferences.pageZoomPercent < 175,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("+")
                                        }
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.DesktopWindows,
                                        title = "Desktop Site by Default",
                                        subtitle = "Open new tabs using desktop layout and user agent",
                                        checked = preferences.desktopModeDefault,
                                        onCheckedChange = onToggleDesktopDefault,
                                        tag = "settings_desktop_default"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.MusicNote,
                                        title = "Background Media Controls",
                                        subtitle = "Allow playback controls from notification shade",
                                        checked = preferences.backgroundMediaEnabled,
                                        onCheckedChange = onToggleBackgroundMedia,
                                        tag = "settings_bg_media"
                                    )
                                }
                            }
                        }

                        SettingsCategory.APPEARANCE_HOME -> {
                            item {
                                SettingsSectionCard(title = "HOMEPAGE") {
                                    SettingsSwitchRow(
                                        icon = AnomahIcons.Public,
                                        title = "Show Homepage Shortcuts",
                                        subtitle = "Display quick shortcut grid on the New Tab page",
                                        checked = preferences.showShortcutsOnHome,
                                        onCheckedChange = onToggleShowShortcutsOnHome,
                                        tag = "settings_show_shortcuts"
                                    )
                                }
                            }

                            item {
                                SettingsSectionCard(title = "APP THEME") {
                                    AppThemeMode.entries.forEachIndexed { index, mode ->
                                        if (index > 0) {
                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                        }
                                        SettingsRadioRow(
                                            title = mode.displayName,
                                            subtitle = null,
                                            selected = preferences.themeMode == mode,
                                            onClick = { onSelectThemeMode(mode) },
                                            tag = "settings_theme_${mode.name.lowercase()}"
                                        )
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = "NEW TAB BACKGROUND") {
                                    WallpaperStyle.entries.forEachIndexed { index, wp ->
                                        if (index > 0) {
                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                        }
                                        SettingsRadioRow(
                                            title = wp.displayName,
                                            subtitle = null,
                                            selected = preferences.wallpaperStyle == wp,
                                            onClick = { onSelectWallpaperStyle(wp) },
                                            tag = "settings_wallpaper_${wp.name.lowercase()}"
                                        )
                                    }
                                }
                            }
                        }

                        SettingsCategory.PERMISSIONS -> {
                            item {
                                SettingsSectionCard(title = "HARDWARE ACCESS") {
                                    SettingsInfoRow(
                                        title = "Camera",
                                        value = if (cameraGranted) "Allowed when requested by site" else "Blocked / Ask each time"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsInfoRow(
                                        title = "Microphone",
                                        value = if (micGranted) "Allowed when requested by site" else "Blocked / Ask each time"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsInfoRow(
                                        title = "Approximate Location",
                                        value = if (locationGranted) "Allowed when requested by site" else "Blocked / Ask each time"
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    SettingsCategoryRow(
                                        icon = AnomahIcons.VerifiedUser,
                                        title = "Manage in Android Settings",
                                        subtitle = "Revoke or adjust system app permissions",
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                            context.startActivity(intent)
                                        },
                                        tag = "settings_permissions"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsRadioRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsInfoRow(
    title: String,
    value: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
