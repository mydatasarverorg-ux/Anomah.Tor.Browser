package com.example.browser

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.prefs.SecurityLevel
import com.example.data.prefs.UserPreferences
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import java.io.File

class GeckoEngineManager(private val context: Context) {

    @Volatile
    private var geckoRuntime: GeckoRuntime? = null

    @Volatile
    private var shieldPort: WebExtension.Port? = null

    private var lastSocksPort: Int = 9050

    @Volatile
    private var lastShieldEnabled: Boolean = true

    @Volatile
    private var lastAggressiveAdBlock: Boolean = true

    var onTrackerBlocked: ((host: String) -> Unit)? = null

    @Synchronized
    fun getOrCreateRuntime(prefs: UserPreferences, socksPort: Int): GeckoRuntime {
        val existing = geckoRuntime
        if (existing != null) {
            applyRuntimePreferences(existing, prefs)
            return existing
        }

        lastSocksPort = socksPort
        val configFile = writeGeckoConfigYaml(prefs, socksPort)

        val contentBlocking = buildContentBlockingSettings(prefs)
        val settings = GeckoRuntimeSettings.Builder()
            .configFilePath(configFile.absolutePath)
            .contentBlocking(contentBlocking)
            .javaScriptEnabled(prefs.securityLevel != SecurityLevel.SAFEST)
            .remoteDebuggingEnabled(false)
            .consoleOutput(false)
            .build()

        val runtime = GeckoRuntime.create(context.applicationContext, settings)
        geckoRuntime = runtime
        installBuiltInShieldExtension(runtime, prefs.trackingShieldEnabled, prefs.aggressiveAdBlock)
        return runtime
    }

    fun applyRuntimePreferences(runtime: GeckoRuntime, prefs: UserPreferences) {
        runtime.settings.javaScriptEnabled = prefs.securityLevel != SecurityLevel.SAFEST
        val cb = runtime.settings.contentBlocking
        cb.setEnhancedTrackingProtectionLevel(
            if (prefs.trackingShieldEnabled) ContentBlocking.EtpLevel.STRICT
            else ContentBlocking.EtpLevel.NONE
        )
        cb.setCookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
        cb.setAntiTracking(
            if (prefs.trackingShieldEnabled) {
                ContentBlocking.AntiTracking.DEFAULT or ContentBlocking.AntiTracking.STP
            } else {
                ContentBlocking.AntiTracking.NONE
            }
        )

        // Update YAML for next cold runtime start as well
        writeGeckoConfigYaml(prefs, lastSocksPort)
        updateShieldConfig(prefs.trackingShieldEnabled, prefs.aggressiveAdBlock)
    }

    fun updateShieldConfig(shieldEnabled: Boolean, aggressiveAdBlock: Boolean) {
        lastShieldEnabled = shieldEnabled
        lastAggressiveAdBlock = aggressiveAdBlock
        val port = shieldPort ?: return
        runCatching {
            port.postMessage(
                JSONObject()
                    .put("shieldEnabled", shieldEnabled)
                    .put("aggressiveAdBlock", aggressiveAdBlock)
            )
        }
    }

    fun createSession(
        prefs: UserPreferences,
        socksPort: Int,
        desktopMode: Boolean
    ): GeckoSession {
        val runtime = getOrCreateRuntime(prefs, socksPort)
        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(true)
            .useTrackingProtection(prefs.trackingShieldEnabled)
            .userAgentMode(
                if (desktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            )
            .viewportMode(
                if (desktopMode) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            )
            .build()

        val session = GeckoSession(sessionSettings)
        session.open(runtime)
        return session
    }

    fun clearAllSessionData() {
        val runtime = geckoRuntime ?: return
        runCatching {
            runtime.storageController.clearData(StorageController.ClearFlags.ALL)
        }.onFailure {
            Log.w(TAG, "clearData failed", it)
        }
    }

    fun stopBackgroundMediaService() {
        MediaPlaybackService.activeGeckoMediaSession = null
        runCatching {
            context.stopService(Intent(context, MediaPlaybackService::class.java))
        }
    }

    fun createMediaSessionDelegate(
        isBackgroundMediaEnabled: () -> Boolean,
        getPageTitle: () -> String,
        getPageHost: () -> String
    ): MediaSession.Delegate {
        return object : MediaSession.Delegate {
            private var currentTitle = "Anomah Tor Media"
            private var currentArtist = "Tor Private Session"
            private var currentlyPlaying = false
            private var serviceStarted = false

            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                MediaPlaybackService.activeGeckoMediaSession = mediaSession
                currentTitle = getPageTitle().ifBlank { "Anomah Tor Media" }
                currentArtist = getPageHost().ifBlank { "Tor Private Session" }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                if (MediaPlaybackService.activeGeckoMediaSession == mediaSession) {
                    serviceStarted = false
                    currentlyPlaying = false
                    stopBackgroundMediaService()
                }
            }

            override fun onMetadata(
                session: GeckoSession,
                mediaSession: MediaSession,
                metadata: MediaSession.Metadata
            ) {
                currentTitle = metadata.title?.takeIf { it.isNotBlank() } ?: getPageTitle()
                currentArtist = metadata.artist?.takeIf { it.isNotBlank() } ?: getPageHost()
                if (serviceStarted && isBackgroundMediaEnabled() && mediaSession.isActive) {
                    dispatchMediaServiceUpdate(currentTitle, currentArtist, currentlyPlaying)
                }
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                MediaPlaybackService.activeGeckoMediaSession = mediaSession
                currentlyPlaying = true
                if (isBackgroundMediaEnabled() && mediaSession.isActive) {
                    serviceStarted = true
                    dispatchMediaServiceUpdate(currentTitle, currentArtist, true)
                }
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                currentlyPlaying = false
                if (serviceStarted && isBackgroundMediaEnabled() && mediaSession.isActive) {
                    dispatchMediaServiceUpdate(currentTitle, currentArtist, false)
                }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                currentlyPlaying = false
                if (MediaPlaybackService.activeGeckoMediaSession == mediaSession) {
                    serviceStarted = false
                    stopBackgroundMediaService()
                }
            }

            override fun onFullscreen(
                session: GeckoSession,
                mediaSession: MediaSession,
                enabled: Boolean,
                meta: MediaSession.ElementMetadata?
            ) {
                // Handled by ContentDelegate.onFullScreen for unified viewport fullscreen
            }
        }
    }

    private fun dispatchMediaServiceUpdate(title: String, artist: String, isPlaying: Boolean) {
        val intent = Intent(context, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_UPDATE
            putExtra(MediaPlaybackService.EXTRA_TITLE, title)
            putExtra(MediaPlaybackService.EXTRA_ARTIST, artist)
            putExtra(MediaPlaybackService.EXTRA_IS_PLAYING, isPlaying)
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }.onFailure { err ->
            Log.w(TAG, "Deferred MediaPlaybackService start: ${err.message}")
        }
    }

    private fun buildContentBlockingSettings(prefs: UserPreferences): ContentBlocking.Settings {
        val etp = if (prefs.trackingShieldEnabled) {
            ContentBlocking.EtpLevel.STRICT
        } else {
            ContentBlocking.EtpLevel.NONE
        }
        val antiTracking = if (prefs.trackingShieldEnabled) {
            ContentBlocking.AntiTracking.DEFAULT or ContentBlocking.AntiTracking.STP
        } else {
            ContentBlocking.AntiTracking.NONE
        }
        return ContentBlocking.Settings.Builder()
            .enhancedTrackingProtectionLevel(etp)
            .antiTracking(antiTracking)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
            .build()
    }

    private fun installBuiltInShieldExtension(
        runtime: GeckoRuntime,
        initialEnabled: Boolean,
        initialAggressive: Boolean
    ) {
        lastShieldEnabled = initialEnabled
        lastAggressiveAdBlock = initialAggressive

        val portDelegate = object : WebExtension.PortDelegate {
            override fun onPortMessage(message: Any, port: WebExtension.Port) {
                val json = message as? JSONObject ?: return
                val type = json.optString("type")
                if (type == "tracker_blocked" || type == "ad_blocked" || type == "popup_blocked") {
                    val host = json.optString("host", "tracker")
                    onTrackerBlocked?.invoke(host)
                }
            }

            override fun onDisconnect(port: WebExtension.Port) {
                if (shieldPort == port) {
                    shieldPort = null
                }
            }
        }

        val messageDelegate = object : WebExtension.MessageDelegate {
            override fun onConnect(port: WebExtension.Port) {
                shieldPort = port
                port.setDelegate(portDelegate)
                updateShieldConfig(lastShieldEnabled, lastAggressiveAdBlock)
            }
        }

        runtime.webExtensionController
            .ensureBuiltIn(
                "resource://android/assets/anomah_shield/",
                "anomah-shield@anomahtor.local"
            )
            .accept(
                { ext ->
                    ext?.setMessageDelegate(messageDelegate, "anomahShield")
                },
                { err ->
                    Log.w(TAG, "Failed to install Anomah Shield WebExtension", err)
                }
            )
    }

    private fun writeGeckoConfigYaml(prefs: UserPreferences, socksPort: Int): File {
        val yamlFile = File(context.filesDir, "anomah-geckoview-config.yaml")
        val yaml = buildString {
            appendLine("prefs:")
            appendLine("  network.proxy.type: 1")
            appendLine("  network.proxy.socks: \"127.0.0.1\"")
            appendLine("  network.proxy.socks_port: $socksPort")
            appendLine("  network.proxy.socks_version: 5")
            appendLine("  network.proxy.socks_remote_dns: true")
            appendLine("  network.proxy.no_proxies_on: \"\"")
            appendLine("  network.dns.disablePrefetch: true")
            appendLine("  network.prefetch-next: false")
            appendLine("  network.predictor.enabled: false")
            appendLine("  privacy.resistFingerprinting: ${prefs.resistFingerprinting}")
            appendLine("  media.peerconnection.enabled: ${!prefs.webrtcLockEnabled}")
            appendLine("  dom.security.https_only_mode: ${prefs.httpsOnlyMode}")
            appendLine("  javascript.enabled: ${prefs.securityLevel != SecurityLevel.SAFEST}")
            appendLine("  javascript.options.baselinejit: ${prefs.securityLevel == SecurityLevel.STANDARD}")
            appendLine("  javascript.options.ion: ${prefs.securityLevel == SecurityLevel.STANDARD}")
            appendLine("  browser.cache.disk.enable: false")
            appendLine("  browser.cache.memory.enable: true")
        }
        yamlFile.writeText(yaml)
        return yamlFile
    }

    companion object {
        private const val TAG = "GeckoEngineManager"
    }
}
