package com.example.data.prefs

enum class AppThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    CYBERPUNK("Cyberpunk"),
    FOREST("Forest"),
    SUNSET("Sunset")
}

enum class WallpaperStyle(val displayName: String) {
    OBSIDIAN_MESH("Obsidian Mesh"),
    AURORA_VIOLET("Aurora Violet"),
    CYBER_GRID("Cyber Grid"),
    EMERALD_MIST("Emerald Mist"),
    SOLAR_DUSK("Solar Dusk"),
    MINIMAL_SLATE("Minimal Slate")
}

enum class SearchEngine(
    val displayName: String,
    val shortLabel: String,
    val searchUrlTemplate: String,
    val host: String
) {
    DUCKDUCKGO(
        displayName = "DuckDuckGo",
        shortLabel = "DuckDuckGo",
        searchUrlTemplate = "https://duckduckgo.com/?q=%s",
        host = "duckduckgo.com"
    ),
    DUCKDUCKGO_ONION(
        displayName = "DuckDuckGo Onion (.onion)",
        shortLabel = "DDG .onion",
        searchUrlTemplate = "https://duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion/?q=%s",
        host = "duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion"
    ),
    STARTPAGE(
        displayName = "Startpage",
        shortLabel = "Startpage",
        searchUrlTemplate = "https://www.startpage.com/sp/search?query=%s",
        host = "startpage.com"
    ),
    SEARXNG(
        displayName = "SearXNG",
        shortLabel = "SearXNG",
        searchUrlTemplate = "https://searx.be/search?q=%s",
        host = "searx.be"
    ),
    BRAVE(
        displayName = "Brave Search",
        shortLabel = "Brave",
        searchUrlTemplate = "https://search.brave.com/search?q=%s",
        host = "search.brave.com"
    ),
    GOOGLE(
        displayName = "Google",
        shortLabel = "Google",
        searchUrlTemplate = "https://www.google.com/search?q=%s",
        host = "google.com"
    )
}

enum class SecurityLevel(val displayName: String, val summary: String) {
    STANDARD("Standard", "All web features enabled with Tor & Tracking Shield"),
    SAFER("Safer", "Disables JIT & non-HTTPS JS optimizations on untrusted sites"),
    SAFEST("Safest", "Disables JavaScript & remote fonts for maximum anonymity")
}

enum class BridgeType(val displayName: String, val description: String) {
    NONE("Direct Tor (No Bridge)", "Connect directly to public Tor guard relays"),
    OBFS4("obfs4 (Built-in)", "Disguises Tor traffic as random encrypted bytes"),
    SNOWFLAKE("Snowflake", "Routes traffic through ephemeral WebRTC volunteer proxies"),
    CUSTOM("Custom Bridges", "Use user-provided obfs4 / webtunnel bridge lines")
}

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val wallpaperStyle: WallpaperStyle = WallpaperStyle.OBSIDIAN_MESH,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val securityLevel: SecurityLevel = SecurityLevel.STANDARD,
    val bridgeType: BridgeType = BridgeType.NONE,
    val customBridgeLines: String = "",
    val trackingShieldEnabled: Boolean = true,
    val httpsOnlyMode: Boolean = false,
    val resistFingerprinting: Boolean = false,
    val webrtcLockEnabled: Boolean = true,
    val desktopModeDefault: Boolean = false,
    val backgroundMediaEnabled: Boolean = true,
    val autoConnectTor: Boolean = true,
    val showShortcutsOnHome: Boolean = true,
    val aggressiveAdBlock: Boolean = false,
    val screenSecurityEnabled: Boolean = true,
    val shieldDisabledHosts: Set<String> = emptySet(),
    val forceDarkWebsites: Boolean = false,
    val pageZoomPercent: Int = 100,
    val onionOnlyMode: Boolean = false
)
