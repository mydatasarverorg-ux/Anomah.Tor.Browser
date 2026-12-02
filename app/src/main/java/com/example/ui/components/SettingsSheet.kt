package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private enum class SettingsSubDialog {
    NONE,
    SECURITY_LEVEL,
    SEARCH_ENGINE,
    THEME_WALLPAPER
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsModalSheet(
    torState: TorUiState,
    preferences: UserPreferences,
    onToggleTorConnection: () -> Unit,
    onOpenBridges: () -> Unit,
    onOpenCircuitViewer: () -> Unit,
    onSelectSecurityLevel: (SecurityLevel) -> Unit,
    onToggleTrackingShield: (Boolean) -> Unit,
    onToggleHttpsOnly: (Boolean) -> Unit,
    onToggleResistFingerprinting: (Boolean) -> Unit,
    onToggleWebRtcLock: (Boolean) -> Unit,
    onRequestClearSessionData: () -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectWallpaperStyle: (WallpaperStyle) -> Unit,
    onToggleDesktopDefault: (Boolean) -> Unit,
    onToggleBackgroundMedia: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var subDialog by remember { mutableStateOf(SettingsSubDialog.NONE) }

    val cameraGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED
    val micGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    val locationGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Anomah Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // 1. Tor & Network
            item {
                SettingsGroupCard(title = "1. TOR & NETWORK") {
                    val torStatusValue = when (torState.status) {
                        TorConnectionStatus.CONNECTED -> "Connected (${torState.bootstrapProgress}%)"
                        TorConnectionStatus.BOOTSTRAPPING -> "Bootstrapping ${torState.bootstrapProgress}%"
                        TorConnectionStatus.ERROR -> "Error"
                        TorConnectionStatus.DISCONNECTED -> "Disconnected"
                    }
                    SettingsNavRow(
                        icon = AnomahIcons.PowerSettingsNew,
                        title = "Tor Connection Status",
                        value = torStatusValue,
                        onClick = onToggleTorConnection,
                        tag = "settings_tor_status"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsNavRow(
                        icon = AnomahIcons.Router,
                        title = "Bridges & Proxy",
                        value = preferences.bridgeType.displayName,
                        onClick = onOpenBridges,
                        tag = "settings_bridges"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsNavRow(
                        icon = AnomahIcons.Hub,
                        title = "Circuit Info",
                        value = "${torState.primaryCircuit?.nodes?.size ?: 0} hops active",
                        onClick = onOpenCircuitViewer,
                        tag = "settings_circuit_info"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsNavRow(
                        icon = AnomahIcons.Security,
                        title = "Security Level",
                        value = preferences.securityLevel.displayName,
                        onClick = { subDialog = SettingsSubDialog.SECURITY_LEVEL },
                        tag = "settings_security_level"
                    )
                }
            }

            // 2. Privacy & Shield
            item {
                SettingsGroupCard(title = "2. PRIVACY & SHIELD") {
                    SettingsSwitchRow(
                        icon = AnomahIcons.Shield,
                        title = "Tracking & Ad Shield",
                        subtitle = "Strict ETP + built-in tracker blocker",
                        checked = preferences.trackingShieldEnabled,
                        onCheckedChange = onToggleTrackingShield,
                        tag = "settings_tracking_shield"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Lock,
                        title = "HTTPS-Only Mode",
                        subtitle = "Upgrade clearnet connections automatically",
                        checked = preferences.httpsOnlyMode,
                        onCheckedChange = onToggleHttpsOnly,
                        tag = "settings_https_only"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsSwitchRow(
                        icon = AnomahIcons.Fingerprint,
                        title = "Anti-Fingerprinting (RFP)",
                        subtitle = "Uniform timezone, viewport & canvas profile",
                        checked = preferences.resistFingerprinting,
                        onCheckedChange = onToggleResistFingerprinting,
                        tag = "settings_rfp"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsSwitchRow(
                        icon = AnomahIcons.VerifiedUser,
                        title = "WebRTC IP Leak Lock",
                        subtitle = "Disables peer connections (media.peerconnection)",
                        checked = preferences.webrtcLockEnabled,
                        onCheckedChange = onToggleWebRtcLock,
                        tag = "settings_webrtc_lock"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsNavRow(
                        icon = AnomahIcons.DeleteSweep,
                        title = "Clear Session Data",
                        value = "Cookies, cache & tabs",
                        onClick = onRequestClearSessionData,
                        tag = "settings_clear_data"
                    )
                }
            }

            // 3. General & Appearance
            item {
                SettingsGroupCard(title = "3. GENERAL & APPEARANCE") {
                    SettingsNavRow(
                        icon = Icons.Rounded.Search,
                        title = "Search Engine",
                        value = preferences.searchEngine.displayName,
                        onClick = { subDialog = SettingsSubDialog.SEARCH_ENGINE },
                        tag = "settings_search_engine"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsNavRow(
                        icon = AnomahIcons.ColorLens,
                        title = "Themes & Wallpapers",
                        value = "${preferences.themeMode.displayName} • ${preferences.wallpaperStyle.displayName}",
                        onClick = { subDialog = SettingsSubDialog.THEME_WALLPAPER },
                        tag = "settings_themes"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    SettingsSwitchRow(
                        icon = AnomahIcons.DesktopWindows,
                        title = "Desktop Site Default",
                        subtitle = "Request desktop user agent on new tabs",
                        checked = preferences.desktopModeDefault,
                        onCheckedChange = onToggleDesktopDefault,
                        tag = "settings_desktop_default"
                    )
                }
            }

            // 4. Media & Permissions
            item {
                SettingsGroupCard(title = "4. MEDIA & PERMISSIONS") {
                    SettingsSwitchRow(
                        icon = AnomahIcons.MusicNote,
                        title = "Background Media Controls",
                        subtitle = "Lock-screen & notification playback controls",
                        checked = preferences.backgroundMediaEnabled,
                        onCheckedChange = onToggleBackgroundMedia,
                        tag = "settings_bg_media"
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    val permSummary = buildString {
                        append("Cam: ${if (cameraGranted) "Allowed" else "Ask"}")
                        append(" • Mic: ${if (micGranted) "Allowed" else "Ask"}")
                        append(" • Loc: ${if (locationGranted) "Allowed" else "Ask"}")
                    }
                    SettingsNavRow(
                        icon = AnomahIcons.VerifiedUser,
                        title = "Live Site Permissions",
                        value = permSummary,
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

            // 5. About
            item {
                SettingsGroupCard(title = "5. ABOUT") {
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
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Version MA002",
                            style = MaterialTheme.typography.labelSmall,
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
    }

    when (subDialog) {
        SettingsSubDialog.SECURITY_LEVEL -> {
            AlertDialog(
                onDismissRequest = { subDialog = SettingsSubDialog.NONE },
                title = { Text("Security Level") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecurityLevel.entries.forEach { level ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onSelectSecurityLevel(level)
                                        subDialog = SettingsSubDialog.NONE
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.securityLevel == level,
                                    onClick = {
                                        onSelectSecurityLevel(level)
                                        subDialog = SettingsSubDialog.NONE
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(level.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        level.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { subDialog = SettingsSubDialog.NONE }) { Text("Close") }
                }
            )
        }
        SettingsSubDialog.SEARCH_ENGINE -> {
            AlertDialog(
                onDismissRequest = { subDialog = SettingsSubDialog.NONE },
                title = { Text("Default Search Engine") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SearchEngine.entries.forEach { engine ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onSelectSearchEngine(engine)
                                        subDialog = SettingsSubDialog.NONE
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.searchEngine == engine,
                                    onClick = {
                                        onSelectSearchEngine(engine)
                                        subDialog = SettingsSubDialog.NONE
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(engine.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        engine.host,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { subDialog = SettingsSubDialog.NONE }) { Text("Close") }
                }
            )
        }
        SettingsSubDialog.THEME_WALLPAPER -> {
            AlertDialog(
                onDismissRequest = { subDialog = SettingsSubDialog.NONE },
                title = { Text("Themes & Wallpapers") },
                text = {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item {
                            Text(
                                text = "APP THEME",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(AppThemeMode.entries.size) { index ->
                            val mode = AppThemeMode.entries[index]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectThemeMode(mode) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.themeMode == mode,
                                    onClick = { onSelectThemeMode(mode) }
                                )
                                Text(mode.displayName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "NEW TAB WALLPAPER",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(WallpaperStyle.entries.size) { index ->
                            val wp = WallpaperStyle.entries[index]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectWallpaperStyle(wp) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.wallpaperStyle == wp,
                                    onClick = { onSelectWallpaperStyle(wp) }
                                )
                                Text(wp.displayName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { subDialog = SettingsSubDialog.NONE }) { Text("Done") }
                }
            )
        }
        SettingsSubDialog.NONE -> Unit
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = value,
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
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
