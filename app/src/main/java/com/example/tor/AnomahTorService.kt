package com.example.tor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.AnomahApplication
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class AnomahTorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundCompat(
            buildNotification(
                TorUiState(
                    status = TorConnectionStatus.BOOTSTRAPPING,
                    bootstrapProgress = 0,
                    bootstrapSummary = "Initializing Tor daemon..."
                )
            )
        )
        val torManager = (application as AnomahApplication).torManager
        serviceScope.launch {
            torManager.torState
                .distinctUntilChanged { old, new ->
                    old.status == new.status &&
                        old.bootstrapProgress == new.bootstrapProgress &&
                        old.bootstrapSummary == new.bootstrapSummary &&
                        old.socksPort == new.socksPort &&
                        (old.primaryCircuit?.nodes?.size ?: 0) == (new.primaryCircuit?.nodes?.size ?: 0)
                }
                .collectLatest { state ->
                    if (state.status == TorConnectionStatus.DISCONNECTED) {
                        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                        stopSelf()
                    } else {
                        runCatching {
                            val manager = getSystemService(NotificationManager::class.java)
                            manager?.notify(NOTIFICATION_ID, buildNotification(state))
                        }
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val torManager = (application as AnomahApplication).torManager
        when (intent?.action) {
            ACTION_NEW_IDENTITY -> {
                serviceScope.launch {
                    (application as AnomahApplication).requestNewIdentity()
                }
            }
            ACTION_DISCONNECT -> {
                torManager.disconnect()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tor Connection Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live Tor Onion Routing status and quick New Identity control"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(state: TorUiState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val newIdIntent = Intent(this, AnomahTorService::class.java).apply {
            action = ACTION_NEW_IDENTITY
        }
        val newIdPending = PendingIntent.getService(
            this,
            1,
            newIdIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, AnomahTorService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            2,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (state.status) {
            TorConnectionStatus.CONNECTED -> "Anomah Tor • Connected"
            TorConnectionStatus.BOOTSTRAPPING -> "Anomah Tor • Bootstrapping ${state.bootstrapProgress}%"
            TorConnectionStatus.ERROR -> "Anomah Tor • Connection Error"
            TorConnectionStatus.DISCONNECTED -> "Anomah Tor • Disconnected"
        }
        val subtitle = when (state.status) {
            TorConnectionStatus.CONNECTED -> "SOCKS5 127.0.0.1:${state.socksPort} • ${state.primaryCircuit?.nodes?.size ?: 3}-hop circuit"
            else -> state.bootstrapSummary
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_anomah_tor)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "New Identity", newIdPending)
            .addAction(0, "Disconnect", disconnectPending)

        if (state.status == TorConnectionStatus.BOOTSTRAPPING) {
            builder.setProgress(100, state.bootstrapProgress, state.bootstrapProgress == 0)
        } else {
            builder.setProgress(0, 0, false)
        }

        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "anomah_tor_status"
        const val NOTIFICATION_ID = 4101
        const val ACTION_NEW_IDENTITY = "com.example.tor.ACTION_NEW_IDENTITY"
        const val ACTION_DISCONNECT = "com.example.tor.ACTION_DISCONNECT"
    }
}
