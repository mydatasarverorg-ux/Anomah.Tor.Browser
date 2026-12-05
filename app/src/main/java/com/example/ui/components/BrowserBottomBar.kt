package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.browser.BrowserTabState

@Composable
fun BrowserBottomBar(
    tab: BrowserTabState,
    tabsCount: Int,
    isBookmarked: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onOpenTabs: () -> Unit,
    onNewIdentity: () -> Unit,
    onNewTab: () -> Unit,
    onToggleBookmark: () -> Unit,
    onCopyUrl: () -> Unit,
    onSharePage: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenCircuitViewer: () -> Unit,
    onOpenBridges: () -> Unit,
    onClearSessionData: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
            IconButton(
                onClick = onBack,
                enabled = !tab.isHome,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back"
                )
            }

            IconButton(
                onClick = onForward,
                enabled = !tab.isHome && tab.canGoForward,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_forward_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Forward"
                )
            }

            IconButton(
                onClick = onHome,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_home_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = "Home"
                )
            }

            // Tab Counter Button
            IconButton(
                onClick = onOpenTabs,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_tabs_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.onSurface,
                            shape = RoundedCornerShape(7.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tabsCount.coerceAtMost(99).toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Quick New Identity Button
            IconButton(
                onClick = onNewIdentity,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nav_new_identity_button")
            ) {
                Icon(
                    imageVector = AnomahIcons.AutoAwesome,
                    contentDescription = "New Tor Identity",
                    tint = MaterialTheme.colorScheme.secondary
                )
            }

            // Cleanly Grouped Overflow Menu
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("nav_overflow_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options"
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    // Group 1: Tab Actions
                    MenuSectionLabel("TAB ACTIONS")
                    DropdownMenuItem(
                        text = { Text("New Private Tab") },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onNewTab()
                        }
                    )
                    if (!tab.isHome) {
                        DropdownMenuItem(
                            text = { Text(if (isBookmarked) "Remove Bookmark" else "Bookmark Page") },
                            leadingIcon = { Icon(AnomahIcons.BookmarkAdd, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onToggleBookmark()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy URL") },
                            leadingIcon = { Icon(AnomahIcons.ContentCopy, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onCopyUrl()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share Page") },
                            leadingIcon = { Icon(AnomahIcons.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onSharePage()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Find in Page") },
                            leadingIcon = { Icon(AnomahIcons.FindInPage, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onFindInPage()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(if (tab.desktopMode) "Desktop Site: On" else "Desktop Site: Off")
                        },
                        leadingIcon = {
                            Icon(
                                AnomahIcons.DesktopWindows,
                                contentDescription = null,
                                tint = if (tab.desktopMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleDesktopMode()
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    // Group 2: Library
                    MenuSectionLabel("LIBRARY")
                    DropdownMenuItem(
                        text = { Text("Bookmarks") },
                        leadingIcon = { Icon(AnomahIcons.Bookmarks, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenBookmarks()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Downloads") },
                        leadingIcon = { Icon(AnomahIcons.Download, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenDownloads()
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    // Group 3: Privacy & Tor
                    MenuSectionLabel("PRIVACY & TOR")
                    DropdownMenuItem(
                        text = { Text("Circuit Viewer") },
                        leadingIcon = { Icon(AnomahIcons.Hub, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenCircuitViewer()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Bridges & Proxy") },
                        leadingIcon = { Icon(AnomahIcons.Router, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenBridges()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Clear Session Data") },
                        leadingIcon = { Icon(AnomahIcons.DeleteSweep, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onClearSessionData()
                        }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    // Group 4: Settings
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun MenuSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}
