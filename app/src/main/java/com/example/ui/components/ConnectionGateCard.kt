package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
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
        animationSpec = tween(durationMillis = 300),
        label = "bootstrapProgress"
    )

    val accentColor = when (torState.status) {
        TorConnectionStatus.CONNECTED -> StatusConnected
        TorConnectionStatus.BOOTSTRAPPING -> StatusBootstrapping
        TorConnectionStatus.ERROR -> StatusDisconnected
        TorConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.anomah_tor_icon_1796061241260),
                contentDescription = "Anomah Tor",
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp)),
                contentScale = ContentScale.Crop
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Anomah Tor",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accentColor.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when (torState.status) {
                        TorConnectionStatus.CONNECTED -> "Connected (${torState.bootstrapProgress}%)"
                        TorConnectionStatus.BOOTSTRAPPING -> "Connecting to Tor • ${torState.bootstrapProgress}%"
                        TorConnectionStatus.ERROR -> "Connection Failed"
                        TorConnectionStatus.DISCONNECTED -> "Disconnected"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = torState.errorMessage ?: torState.bootstrapSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (isBootstrapping || torState.bootstrapProgress > 0) {
                Spacer(modifier = Modifier.height(18.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = accentColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Button(
                onClick = if (isBootstrapping || isConnected) onDisconnectClick else onConnectClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(50.dp)
                    .testTag("tor_connect_button"),
                shape = RoundedCornerShape(14.dp),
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
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isBootstrapping -> "Cancel Connection"
                        isConnected -> "Disconnect"
                        torState.status == TorConnectionStatus.ERROR -> "Retry Connection"
                        else -> "Connect"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(
                onClick = onConfigureBridgesClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("configure_bridges_button")
            ) {
                Icon(
                    imageVector = AnomahIcons.Router,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (bridgeType == BridgeType.NONE) {
                        "Bridge Settings"
                    } else {
                        "Bridge: ${bridgeType.displayName}"
                    }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Pages won't load until your Tor circuit is ready.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
        }
    }
}
