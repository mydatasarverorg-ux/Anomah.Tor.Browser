package com.example.ui.components

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ShortcutEntity
import com.example.data.prefs.BridgeType
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.UserPreferences
import com.example.tor.TorConnectionStatus
import com.example.tor.TorUiState
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusOnion

@Composable
fun HomeNewTabScreen(
    torState: TorUiState,
    preferences: UserPreferences,
    shortcuts: List<ShortcutEntity>,
    onSearchSubmit: (String) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onOpenCircuitViewer: () -> Unit,
    onOpenShield: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAddShortcut: () -> Unit,
    onDeleteShortcut: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var engineMenuExpanded by remember { mutableStateOf(false) }
    var shortcutToDelete by remember { mutableStateOf<ShortcutEntity?>(null) }

    val hasClipboardText = remember(searchFocused) {
        if (!searchFocused) {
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

    val torReady = torState.status == TorConnectionStatus.CONNECTED
    val circuitCount = torState.primaryCircuit?.nodes?.size ?: 3

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        val isWideLayout = maxWidth >= 600.dp
        val maxContentWidth = if (isWideLayout) 640.dp else 540.dp
        val columnsCount = if (isWideLayout) 5 else 4

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isWideLayout) 32.dp else 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal Top Utility Strip (Shield Quick Pill + Settings)
            Row(
                modifier = Modifier
                    .widthIn(max = maxContentWidth)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onOpenShield,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_shield_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AnomahIcons.Shield,
                            contentDescription = "Anomah Shield",
                            tint = if (preferences.trackingShieldEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (preferences.trackingShieldEnabled) {
                                if (preferences.aggressiveAdBlock) "Shield Strict" else "Shield Active"
                            } else {
                                "Shield Off"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.55f))

            // Centered Unique Brand Mark + Wordmark (Model 1: Obsidian)
            AnomahBrandEmblem(size = if (isWideLayout) 84.dp else 78.dp)

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Anomah Tor",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Primary Pill Search Capsule
            Surface(
                modifier = Modifier
                    .widthIn(max = maxContentWidth)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)
                ),
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Inline Search Engine Picker Chip
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                .clickable { engineMenuExpanded = true }
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 11.dp, vertical = 8.dp)
                                .testTag("search_engine_picker"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = if (preferences.onionOnlyMode) {
                                    SearchEngine.DUCKDUCKGO_ONION.shortLabel
                                } else {
                                    preferences.searchEngine.shortLabel
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Choose search engine",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = engineMenuExpanded,
                            onDismissRequest = { engineMenuExpanded = false }
                        ) {
                            SearchEngine.entries.forEach { engine ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = engine.displayName,
                                            fontWeight = if (engine == preferences.searchEngine) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        engineMenuExpanded = false
                                        onSelectSearchEngine(engine)
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = if (preferences.onionOnlyMode) {
                                    "Search Onion or enter .onion URL"
                                } else {
                                    "Search or enter .onion / URL"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (query.isNotBlank()) {
                                        focusManager.clearFocus()
                                        onSearchSubmit(query)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_search_input")
                                .onFocusChanged { focusState ->
                                    searchFocused = focusState.isFocused
                                }
                        )
                    }

                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Trailing Circular Search Button
                    Surface(
                        onClick = {
                            if (query.isNotBlank()) {
                                focusManager.clearFocus()
                                onSearchSubmit(query)
                            }
                        },
                        shape = CircleShape,
                        color = if (query.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search",
                                tint = if (query.isNotBlank()) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (searchFocused && hasClipboardText) {
                Spacer(modifier = Modifier.height(10.dp))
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
                            query = pasted
                            focusManager.clearFocus()
                            onSearchSubmit(pasted)
                        }
                    },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.testTag("home_paste_and_go")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AnomahIcons.ContentPaste,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Paste & Go",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Centered Tor Connection Status Pill
            Surface(
                onClick = onOpenCircuitViewer,
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("home_circuit_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (torReady) StatusConnected else MaterialTheme.colorScheme.primary)
                    )
                    val bridgeSuffix = if (preferences.bridgeType != BridgeType.NONE) {
                        " • ${preferences.bridgeType.displayName}"
                    } else {
                        ""
                    }
                    val onionSuffix = if (preferences.onionOnlyMode) " • .onion Only" else ""
                    Text(
                        text = if (torReady) {
                            "Tor Connected • $circuitCount hops$bridgeSuffix$onionSuffix"
                        } else {
                            "Connecting ${torState.bootstrapProgress}%"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.45f))

            if (preferences.showShortcutsOnHome) {
                // Clean Shortcuts Dock Header
                Row(
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Shortcuts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = onOpenAddShortcut,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_shortcut_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(columnsCount),
                    modifier = Modifier
                        .weight(1.35f)
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(shortcuts, key = { it.id }) { shortcut ->
                        ShortcutTile(
                            shortcut = shortcut,
                            onClick = { onSearchSubmit(shortcut.url) },
                            onLongPress = { shortcutToDelete = shortcut }
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1.1f))
                Text(
                    text = "Private session active • ${preferences.securityLevel.displayName} security",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.weight(0.7f))
            }

            // Minimal Creator Signature Footer
            Text(
                text = "Build by Mahi Muhtasim • Version MA004",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
            )
        }
    }

    shortcutToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { shortcutToDelete = null },
            title = { Text("Remove Shortcut?") },
            text = { Text("Remove \"${target.title}\" from your homepage shortcuts?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteShortcut(target.id)
                        shortcutToDelete = null
                    }
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { shortcutToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutTile(
    shortcut: ShortcutEntity,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val isOnion = shortcut.url.contains(".onion", ignoreCase = true)
    val initial = shortcut.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress
            )
            .minimumInteractiveComponentSize()
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (isOnion) {
                StatusOnion.copy(alpha = 0.14f)
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isOnion) {
                    StatusOnion.copy(alpha = 0.30f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                }
            ),
            modifier = Modifier.size(52.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isOnion) StatusOnion else MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = shortcut.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (isOnion) {
            Text(
                text = ".onion",
                style = MaterialTheme.typography.labelSmall,
                color = StatusOnion,
                maxLines = 1
            )
        }
    }
}
