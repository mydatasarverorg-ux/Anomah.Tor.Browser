package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.BridgeType
import com.example.tor.TorConnectionStatus
import com.example.tor.TorUiState
import com.example.ui.theme.StatusBootstrapping
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusDisconnected

@Composable
fun ConnectionGateCard(
    torState: TorUiState,
    bridgeType: BridgeType,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onConfigureBridgesClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBootstrapping = torState.status == TorConnectionStatus.BOOTSTRAPPING
    val isConnected = torState.status == TorConnectionStatus.CONNECTED

    val animatedProgress by animateFloatAsState(
        targetValue = (torState.bootstrapProgress / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 350),
        label = "bootstrapProgress"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = when (torState.status) {
        TorConnectionStatus.CONNECTED -> StatusConnected
        TorConnectionStatus.BOOTSTRAPPING -> StatusBootstrapping
        TorConnectionStatus.ERROR -> StatusDisconnected
        TorConnectionStatus.DISCONNECTED -> primaryColor
    }

    Surface(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 8.dp,
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .border(
                    width = 1.dp,
                    color = accentColor.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Animated Emblem + Circuit Rings
            Box(
                modifier = Modifier.size(128.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val baseRadius = size.minDimension / 2f
                    drawCircle(
                        color = accentColor.copy(alpha = if (isBootstrapping) 0.25f else 0.14f),
                        radius = baseRadius * (if (isBootstrapping) pulseRadius else 0.96f),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.22f),
                        radius = baseRadius * 0.78f,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
                Image(
                    painter = painterResource(id = R.drawable.anomah_tor_icon_1796061241260),
                    contentDescription = "Anomah Tor Emblem",
                    modifier = Modifier
                        .size(86.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Anomah Tor",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Live status pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accentColor.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = when (torState.status) {
                        TorConnectionStatus.CONNECTED -> "TOR CONNECTED • ${torState.bootstrapProgress}%"
                        TorConnectionStatus.BOOTSTRAPPING -> "BOOTSTRAPPING • ${torState.bootstrapProgress}%"
                        TorConnectionStatus.ERROR -> "CONNECTION ERROR"
                        TorConnectionStatus.DISCONNECTED -> "FAIL-CLOSED GATE ACTIVE"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = torState.errorMessage ?: torState.bootstrapSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (isBootstrapping || torState.bootstrapProgress > 0) {
                Spacer(modifier = Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    color = accentColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SOCKS5 127.0.0.1:${torState.socksPort}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${torState.bootstrapProgress}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Primary Connect / Disconnect Button
            Button(
                onClick = if (isBootstrapping || isConnected) onDisconnectClick else onConnectClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(52.dp)
                    .testTag("tor_connect_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isBootstrapping || isConnected) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    contentColor = if (isBootstrapping || isConnected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    }
                )
            ) {
                Icon(
                    imageVector = AnomahIcons.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isBootstrapping -> "Disconnect Tor"
                        isConnected -> "Disconnect"
                        torState.status == TorConnectionStatus.ERROR -> "Retry Tor Connection"
                        else -> "Connect to Tor"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Configure Bridges Button
            OutlinedButton(
                onClick = onConfigureBridgesClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("configure_bridges_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(
                    imageVector = AnomahIcons.Router,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (bridgeType == BridgeType.NONE) {
                        "Configure Bridges"
                    } else {
                        "Bridges: ${bridgeType.displayName}"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = AnomahIcons.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "No page loads until Tor circuit is 100% ready",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
