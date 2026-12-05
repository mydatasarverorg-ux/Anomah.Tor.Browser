package com.example.ui.components

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.BrowserTabState
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusOnion

@Composable
fun OmniboxTopBar(
    tab: BrowserTabState,
    shieldEnabled: Boolean,
    torConnected: Boolean,
    onSubmitUrlOrSearch: (String) -> Unit,
    onReloadOrStop: () -> Unit,
    onShieldClick: () -> Unit,
    onBadgeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    var textValue by remember(tab.id, tab.url, tab.isHome) {
        mutableStateOf(if (tab.isHome) "" else tab.url)
    }

    val hasClipboardText = remember(isFocused) {
        if (!isFocused) {
            false
        } else {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val desc = cm?.primaryClipDescription
                cm?.hasPrimaryClip() == true && (
                    desc?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                        desc?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true
                    )
            }.getOrDefault(false)
        }
    }

    LaunchedEffect(tab.url, tab.isHome, isFocused) {
        if (!isFocused) {
            textValue = if (tab.isHome) "" else tab.url
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 4.dp
    ) {
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Main Omnibox Pill
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // .onion / HTTPS padlock badge -> opens Page Info card
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onBadgeClick)
                                .padding(4.dp)
                                .testTag("omnibox_security_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                tab.isOnion -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(StatusOnion.copy(alpha = 0.18f))
                                            .padding(horizontal = 7.dp, vertical = 3.dp)
                                    ) {
                                        Icon(
                                            imageVector = AnomahIcons.Hub,
                                            contentDescription = "Onion Service Page Info",
                                            tint = StatusOnion,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = ".onion",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StatusOnion
                                        )
                                    }
                                }
                                tab.isHome -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = if (torConnected) "Tor Protected" else "Tor Disconnected",
                                        tint = if (torConnected) StatusConnected else MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                tab.isSecure -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = "HTTPS Encrypted Page Info",
                                        tint = StatusConnected,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                else -> {
                                    Icon(
                                        imageVector = AnomahIcons.LockOpen,
                                        contentDescription = "Unencrypted HTTP Page Info",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Editable URL / Search Field
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (textValue.isEmpty() && !isFocused) {
                                Text(
                                    text = "Search or enter .onion / URL",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = textValue,
                                onValueChange = { textValue = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        focusManager.clearFocus()
                                        if (textValue.isNotBlank()) {
                                            onSubmitUrlOrSearch(textValue)
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("omnibox_url_input")
                                    .onFocusChanged { focusState ->
                                        isFocused = focusState.isFocused
                                    }
                            )
                        }

                        if (isFocused && textValue.isNotEmpty()) {
                            IconButton(
                                onClick = { textValue = "" },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear URL",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Shield Badge
                Surface(
                    onClick = onShieldClick,
                    shape = RoundedCornerShape(16.dp),
                    color = if (shieldEnabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("omnibox_shield_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = AnomahIcons.Shield,
                            contentDescription = "Anomah Shield",
                            tint = if (shieldEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(18.dp)
                        )
                        if (tab.blockedTrackersCount > 0) {
                            Text(
                                text = tab.blockedTrackersCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // Reload / Stop Button
                if (!tab.isHome) {
                    IconButton(
                        onClick = onReloadOrStop,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("omnibox_reload_button")
                    ) {
                        Icon(
                            imageVector = if (tab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            contentDescription = if (tab.isLoading) "Stop loading" else "Reload page",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isFocused && hasClipboardText) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 8.dp)
                ) {
                    Surface(
                        onClick = {
                            val pasted = runCatching {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(context)
                                    ?.toString()
                                    ?.trim()
                            }.getOrNull()
                            if (!pasted.isNullOrBlank()) {
                                textValue = pasted
                                focusManager.clearFocus()
                                onSubmitUrlOrSearch(pasted)
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        modifier = Modifier.testTag("omnibox_paste_and_go")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AnomahIcons.ContentPaste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Paste & Go",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = tab.isLoading && !tab.isHome) {
                LinearProgressIndicator(
                    progress = { (tab.progress / 100f).coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = if (tab.isOnion) StatusOnion else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
            )
        }
    }
}
