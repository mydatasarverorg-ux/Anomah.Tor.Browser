package com.example.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.example.MainActivity
import com.example.R
import org.mozilla.geckoview.MediaSession

class MediaPlaybackService : Service() {

    private var mediaSessionCompat: MediaSessionCompat? = null
    private var lastTitle: String = "Anomah Tor Media"
    private var lastArtist: String = "Private Tor Session"
    private var lastIsPlaying: Boolean = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        mediaSessionCompat = MediaSessionCompat(this, "AnomahTorMedia").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    runCatching { activeGeckoMediaSession?.play() }
                }

                override fun onPause() {
                    runCatching { activeGeckoMediaSession?.pause() }
                }

                override fun onStop() {
                    runCatching { activeGeckoMediaSession?.stop() }
                    stopForegroundSafely()
                    stopSelf()
                }
            })
            isActive = true
        }
        // Satisfy Android's startForegroundService 5-second contract immediately
        if (!updateSessionAndNotification(lastTitle, lastArtist, lastIsPlaying)) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                runCatching { activeGeckoMediaSession?.play() }
                lastIsPlaying = true
                if (!updateSessionAndNotification(lastTitle, lastArtist, true)) {
                    stopSelf()
                }
            }
            ACTION_PAUSE -> {
                runCatching { activeGeckoMediaSession?.pause() }
                lastIsPlaying = false
                if (!updateSessionAndNotification(lastTitle, lastArtist, false)) {
                    stopSelf()
                }
            }
            ACTION_STOP -> {
                runCatching { activeGeckoMediaSession?.stop() }
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                lastTitle = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "Anomah Tor Media"
                lastArtist = intent.getStringExtra(EXTRA_ARTIST)?.takeIf { it.isNotBlank() } ?: "Private Tor Session"
                lastIsPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, false)
                if (!updateSessionAndNotification(lastTitle, lastArtist, lastIsPlaying)) {
                    stopSelf()
                }
            }
            else -> {
                if (!updateSessionAndNotification(lastTitle, lastArtist, lastIsPlaying)) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching {
            mediaSessionCompat?.isActive = false
            mediaSessionCompat?.release()
        }
        mediaSessionCompat = null
        super.onDestroy()
    }

    private fun updateSessionAndNotification(title: String, artist: String, isPlaying: Boolean): Boolean {
        val compat = mediaSessionCompat ?: return false

        runCatching {
            compat.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
                    .build()
            )

            val stateCode = if (isPlaying) {
                PlaybackStateCompat.STATE_PLAYING
            } else {
                PlaybackStateCompat.STATE_PAUSED
            }
            compat.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(
                        PlaybackStateCompat.ACTION_PLAY or
                            PlaybackStateCompat.ACTION_PAUSE or
                            PlaybackStateCompat.ACTION_STOP or
                            PlaybackStateCompat.ACTION_PLAY_PAUSE
                    )
                    .setState(stateCode, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f)
                    .build()
            )
        }

        val notification = buildMediaNotification(compat, title, artist, isPlaying)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.onFailure { err ->
            Log.w(TAG, "Unable to enter foreground for media playback: ${err.message}")
        }.getOrDefault(false)
    }

    private fun stopForegroundSafely() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun buildMediaNotification(
        compat: MediaSessionCompat,
        title: String,
        artist: String,
        isPlaying: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (isPlaying) ACTION_PAUSE else ACTION_PLAY
        val toggleLabel = if (isPlaying) "Pause" else "Play"
        val toggleIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val togglePending = PendingIntent.getService(
            this,
            11,
            Intent(this, MediaPlaybackService::class.java).apply { action = toggleAction },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this,
            12,
            Intent(this, MediaPlaybackService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_anomah_tor)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(openPending)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .addAction(toggleIcon, toggleLabel, togglePending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending)
            .setStyle(
                MediaStyle()
                    .setMediaSession(compat.sessionToken)
                    .setShowActionsInCompactView(0, 1)
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lock-screen and notification media controls for GeckoView tabs"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "MediaPlaybackService"
        const val CHANNEL_ID = "anomah_media_playback"
        const val NOTIFICATION_ID = 4202
        const val ACTION_UPDATE = "com.example.browser.MEDIA_UPDATE"
        const val ACTION_PLAY = "com.example.browser.MEDIA_PLAY"
        const val ACTION_PAUSE = "com.example.browser.MEDIA_PAUSE"
        const val ACTION_STOP = "com.example.browser.MEDIA_STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_ARTIST = "extra_artist"
        const val EXTRA_IS_PLAYING = "extra_is_playing"

        @Volatile
        var activeGeckoMediaSession: MediaSession? = null
    }
}
