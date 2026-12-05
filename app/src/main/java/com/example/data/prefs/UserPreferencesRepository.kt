package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.anomahDataStore: DataStore<Preferences> by preferencesDataStore(name = "anomah_prefs")

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val WALLPAPER_STYLE = stringPreferencesKey("wallpaper_style")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val SECURITY_LEVEL = stringPreferencesKey("security_level")
        val BRIDGE_TYPE = stringPreferencesKey("bridge_type")
        val CUSTOM_BRIDGE_LINES = stringPreferencesKey("custom_bridge_lines")
        val TRACKING_SHIELD = booleanPreferencesKey("tracking_shield")
        val HTTPS_ONLY = booleanPreferencesKey("https_only")
        val RESIST_FINGERPRINTING = booleanPreferencesKey("resist_fingerprinting")
        val WEBRTC_LOCK = booleanPreferencesKey("webrtc_lock")
        val DESKTOP_MODE_DEFAULT = booleanPreferencesKey("desktop_mode_default")
        val BACKGROUND_MEDIA = booleanPreferencesKey("background_media")
        val AUTO_CONNECT_TOR = booleanPreferencesKey("auto_connect_tor")
        val SHOW_SHORTCUTS_ON_HOME = booleanPreferencesKey("show_shortcuts_on_home")
        val AGGRESSIVE_AD_BLOCK = booleanPreferencesKey("aggressive_ad_block")
        val SCREEN_SECURITY = booleanPreferencesKey("screen_security")
        val SHIELD_DISABLED_HOSTS = stringSetPreferencesKey("shield_disabled_hosts")
        val FORCE_DARK_WEBSITES = booleanPreferencesKey("force_dark_websites")
        val PAGE_ZOOM_PERCENT = intPreferencesKey("page_zoom_percent")
        val ONION_ONLY_MODE = booleanPreferencesKey("onion_only_mode")
    }

    val preferencesFlow: Flow<UserPreferences> = context.anomahDataStore.data.map { prefs ->
        UserPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.DARK,
            wallpaperStyle = prefs[Keys.WALLPAPER_STYLE]?.let { runCatching { WallpaperStyle.valueOf(it) }.getOrNull() }
                ?: WallpaperStyle.OBSIDIAN_MESH,
            searchEngine = prefs[Keys.SEARCH_ENGINE]?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
                ?: SearchEngine.DUCKDUCKGO,
            securityLevel = prefs[Keys.SECURITY_LEVEL]?.let { runCatching { SecurityLevel.valueOf(it) }.getOrNull() }
                ?: SecurityLevel.STANDARD,
            bridgeType = prefs[Keys.BRIDGE_TYPE]?.let { runCatching { BridgeType.valueOf(it) }.getOrNull() }
                ?: BridgeType.NONE,
            customBridgeLines = prefs[Keys.CUSTOM_BRIDGE_LINES] ?: "",
            trackingShieldEnabled = prefs[Keys.TRACKING_SHIELD] ?: true,
            httpsOnlyMode = prefs[Keys.HTTPS_ONLY] ?: false,
            resistFingerprinting = prefs[Keys.RESIST_FINGERPRINTING] ?: false,
            webrtcLockEnabled = prefs[Keys.WEBRTC_LOCK] ?: true,
            desktopModeDefault = prefs[Keys.DESKTOP_MODE_DEFAULT] ?: false,
            backgroundMediaEnabled = prefs[Keys.BACKGROUND_MEDIA] ?: true,
            autoConnectTor = prefs[Keys.AUTO_CONNECT_TOR] ?: true,
            showShortcutsOnHome = prefs[Keys.SHOW_SHORTCUTS_ON_HOME] ?: true,
            aggressiveAdBlock = prefs[Keys.AGGRESSIVE_AD_BLOCK] ?: false,
            screenSecurityEnabled = prefs[Keys.SCREEN_SECURITY] ?: true,
            shieldDisabledHosts = prefs[Keys.SHIELD_DISABLED_HOSTS] ?: emptySet(),
            forceDarkWebsites = prefs[Keys.FORCE_DARK_WEBSITES] ?: false,
            pageZoomPercent = (prefs[Keys.PAGE_ZOOM_PERCENT] ?: 100).coerceIn(70, 175),
            onionOnlyMode = prefs[Keys.ONION_ONLY_MODE] ?: false
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.anomahDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setWallpaperStyle(style: WallpaperStyle) {
        context.anomahDataStore.edit { it[Keys.WALLPAPER_STYLE] = style.name }
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.anomahDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setSecurityLevel(level: SecurityLevel) {
        context.anomahDataStore.edit { it[Keys.SECURITY_LEVEL] = level.name }
    }

    suspend fun setBridgeConfig(type: BridgeType, customLines: String) {
        context.anomahDataStore.edit {
            it[Keys.BRIDGE_TYPE] = type.name
            it[Keys.CUSTOM_BRIDGE_LINES] = customLines
        }
    }

    suspend fun setTrackingShield(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.TRACKING_SHIELD] = enabled }
    }

    suspend fun setHttpsOnly(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.HTTPS_ONLY] = enabled }
    }

    suspend fun setResistFingerprinting(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.RESIST_FINGERPRINTING] = enabled }
    }

    suspend fun setWebRtcLock(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.WEBRTC_LOCK] = enabled }
    }

    suspend fun setDesktopModeDefault(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.DESKTOP_MODE_DEFAULT] = enabled }
    }

    suspend fun setBackgroundMedia(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.BACKGROUND_MEDIA] = enabled }
    }

    suspend fun setAutoConnectTor(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.AUTO_CONNECT_TOR] = enabled }
    }

    suspend fun setShowShortcutsOnHome(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.SHOW_SHORTCUTS_ON_HOME] = enabled }
    }

    suspend fun setAggressiveAdBlock(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.AGGRESSIVE_AD_BLOCK] = enabled }
    }

    suspend fun setScreenSecurity(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.SCREEN_SECURITY] = enabled }
    }

    suspend fun setForceDarkWebsites(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.FORCE_DARK_WEBSITES] = enabled }
    }

    suspend fun setPageZoomPercent(percent: Int) {
        context.anomahDataStore.edit { it[Keys.PAGE_ZOOM_PERCENT] = percent.coerceIn(70, 175) }
    }

    suspend fun setOnionOnlyMode(enabled: Boolean) {
        context.anomahDataStore.edit { it[Keys.ONION_ONLY_MODE] = enabled }
    }

    suspend fun toggleShieldDisabledHost(rawHost: String): Boolean {
        val normalized = normalizeHost(rawHost)
        if (normalized.isEmpty()) return false
        var nowWhitelisted = false
        context.anomahDataStore.edit { prefs ->
            val current = prefs[Keys.SHIELD_DISABLED_HOSTS] ?: emptySet()
            if (current.contains(normalized)) {
                prefs[Keys.SHIELD_DISABLED_HOSTS] = current - normalized
                nowWhitelisted = false
            } else {
                prefs[Keys.SHIELD_DISABLED_HOSTS] = current + normalized
                nowWhitelisted = true
            }
        }
        return nowWhitelisted
    }

    suspend fun clearShieldDisabledHosts() {
        context.anomahDataStore.edit { it[Keys.SHIELD_DISABLED_HOSTS] = emptySet() }
    }

    companion object {
        fun normalizeHost(rawHost: String): String {
            return rawHost.trim().lowercase().removePrefix("www.")
        }
    }
}
