package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.BrowserTabState
import com.example.browser.PendingContextMenu
import com.example.browser.PendingWebPrompt
import com.example.data.prefs.UserPreferences
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusOnion
import org.mozilla.geckoview.GeckoSession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebPromptHost(
    prompt: PendingWebPrompt?,
    onLaunchFilePicker: (PendingWebPrompt.FilePicker) -> Unit
) {
    if (prompt == null) return

    when (prompt) {
        is PendingWebPrompt.Alert -> {
            AlertDialog(
                onDismissRequest = prompt.onDismiss,
                title = { Text(prompt.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = { Text(prompt.message) },
                confirmButton = {
                    Button(
                        onClick = prompt.onDismiss,
                        modifier = Modifier.testTag("web_prompt_ok_button")
                    ) {
                        Text("OK")
                    }
                }
            )
        }

        is PendingWebPrompt.Confirm -> {
            AlertDialog(
                onDismissRequest = { prompt.onResolve(false) },
                title = { Text(prompt.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = { Text(prompt.message) },
                confirmButton = {
                    Button(
                        onClick = { prompt.onResolve(true) },
                        modifier = Modifier.testTag("web_prompt_confirm_button")
                    ) {
                        Text("OK")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { prompt.onResolve(false) }) {
                        Text("Cancel")
                    }
                }
            )
        }

        is PendingWebPrompt.TextInput -> {
            var value by remember(prompt.id) { mutableStateOf(prompt.defaultValue) }
            AlertDialog(
                onDismissRequest = prompt.onDismiss,
                title = { Text(prompt.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (prompt.message.isNotBlank()) {
                            Text(prompt.message)
                        }
                        OutlinedTextField(
                            value = value,
                            onValueChange = { value = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { prompt.onConfirm(value) }) {
                        Text("OK")
                    }
                },
                dismissButton = {
                    TextButton(onClick = prompt.onDismiss) {
                        Text("Cancel")
                    }
                }
            )
        }

        is PendingWebPrompt.HttpAuth -> {
            var username by remember(prompt.id) { mutableStateOf(prompt.initialUsername) }
            var password by remember(prompt.id) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = prompt.onDismiss,
                icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                title = { Text(prompt.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = prompt.message.ifBlank { "Sign in to ${prompt.hostLabel}" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!prompt.onlyPassword) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Username") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { prompt.onConfirm(username, password) }) {
                        Text("Sign In")
                    }
                },
                dismissButton = {
                    TextButton(onClick = prompt.onDismiss) {
                        Text("Cancel")
                    }
                }
            )
        }

        is PendingWebPrompt.Choice -> {
            val selectedIds = remember(prompt.id) {
                mutableStateListOf<String>().apply {
                    addAll(prompt.items.filter { it.selected && !it.disabled }.map { it.id })
                }
            }
            ModalBottomSheet(
                onDismissRequest = prompt.onDismiss,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (prompt.message.isNotBlank()) {
                        Text(
                            text = prompt.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(prompt.items) { item ->
                            if (item.isSeparator) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            } else {
                                val isChecked = selectedIds.contains(item.id)
                                Surface(
                                    onClick = {
                                        if (!item.disabled) {
                                            if (prompt.multiple) {
                                                if (isChecked) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                            } else {
                                                prompt.onConfirm(listOf(item.id))
                                            }
                                        }
                                    },
                                    enabled = !item.disabled,
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isChecked) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (prompt.multiple) {
                                            Checkbox(
                                                checked = isChecked,
                                                onCheckedChange = null,
                                                enabled = !item.disabled
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            if (!item.groupLabel.isNullOrBlank()) {
                                                Text(
                                                    text = item.groupLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(
                                                text = item.label.ifBlank { item.id },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (item.disabled) {
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (prompt.multiple) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = prompt.onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = { prompt.onConfirm(selectedIds.toList()) },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text("Apply")
                            }
                        }
                    }
                }
            }
        }

        is PendingWebPrompt.FilePicker -> {
            LaunchedEffect(prompt.id) {
                onLaunchFilePicker(prompt)
            }
        }

        is PendingWebPrompt.DateTime -> {
            DateTimeWebPromptDialog(prompt = prompt)
        }

        is PendingWebPrompt.RepostConfirm -> {
            AlertDialog(
                onDismissRequest = { prompt.onResolve(false) },
                title = { Text("Resend Form Data?") },
                text = {
                    Text("Reloading this page will re-submit the data you previously entered.")
                },
                confirmButton = {
                    Button(onClick = { prompt.onResolve(true) }) {
                        Text("Resend")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { prompt.onResolve(false) }) {
                        Text("Cancel")
                    }
                }
            )
        }

        is PendingWebPrompt.BeforeUnload -> {
            AlertDialog(
                onDismissRequest = { prompt.onResolve(false) },
                title = { Text("Leave This Site?") },
                text = {
                    Text("Changes you made on this page may not be saved.")
                },
                confirmButton = {
                    Button(onClick = { prompt.onResolve(true) }) {
                        Text("Leave")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { prompt.onResolve(false) }) {
                        Text("Stay")
                    }
                }
            )
        }

        is PendingWebPrompt.Popup -> {
            AlertDialog(
                onDismissRequest = { prompt.onResolve(false) },
                title = { Text("Allow Pop-up Window?") },
                text = {
                    Text(
                        if (prompt.targetUri.isNotBlank()) {
                            "This page wants to open a pop-up tab:\n\n${prompt.targetUri}"
                        } else {
                            "This page wants to open a pop-up window."
                        }
                    )
                },
                confirmButton = {
                    Button(onClick = { prompt.onResolve(true) }) {
                        Text("Allow")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { prompt.onResolve(false) }) {
                        Text("Block")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeWebPromptDialog(prompt: PendingWebPrompt.DateTime) {
    when (prompt.inputType) {
        GeckoSession.PromptDelegate.DateTimePrompt.Type.DATE -> {
            val initialMillis = remember(prompt.id) {
                runCatching {
                    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    sdf.parse(prompt.defaultValue)?.time
                }.getOrNull()
            }
            val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
            DatePickerDialog(
                onDismissRequest = prompt.onDismiss,
                confirmButton = {
                    Button(
                        onClick = {
                            val millis = datePickerState.selectedDateMillis
                            if (millis != null) {
                                val formatted = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                    timeZone = TimeZone.getTimeZone("UTC")
                                }.format(Date(millis))
                                prompt.onConfirm(formatted)
                            } else {
                                prompt.onDismiss()
                            }
                        }
                    ) {
                        Text("Set")
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { prompt.onConfirm("") }) {
                            Text("Clear")
                        }
                        TextButton(onClick = prompt.onDismiss) {
                            Text("Cancel")
                        }
                    }
                }
            ) {
                DatePicker(state = datePickerState)
            }
        }

        GeckoSession.PromptDelegate.DateTimePrompt.Type.TIME -> {
            val parts = prompt.defaultValue.split(":")
            val initHour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 12
            val initMin = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
            val timeState = rememberTimePickerState(
                initialHour = initHour,
                initialMinute = initMin,
                is24Hour = true
            )
            AlertDialog(
                onDismissRequest = prompt.onDismiss,
                title = { Text(prompt.title) },
                text = { TimePicker(state = timeState) },
                confirmButton = {
                    Button(
                        onClick = {
                            val formatted = String.format(Locale.US, "%02d:%02d", timeState.hour, timeState.minute)
                            prompt.onConfirm(formatted)
                        }
                    ) {
                        Text("Set")
                    }
                },
                dismissButton = {
                    TextButton(onClick = prompt.onDismiss) {
                        Text("Cancel")
                    }
                }
            )
        }

        else -> {
            val hint = when (prompt.inputType) {
                GeckoSession.PromptDelegate.DateTimePrompt.Type.MONTH -> "YYYY-MM"
                GeckoSession.PromptDelegate.DateTimePrompt.Type.WEEK -> "YYYY-Www"
                else -> "YYYY-MM-DDTHH:MM"
            }
            var text by remember(prompt.id) { mutableStateOf(prompt.defaultValue) }
            AlertDialog(
                onDismissRequest = prompt.onDismiss,
                title = { Text(prompt.title) },
                text = {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Format: $hint") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = { prompt.onConfirm(text.trim()) }) {
                        Text("Set")
                    }
                },
                dismissButton = {
                    TextButton(onClick = prompt.onDismiss) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextMenuSheet(
    menu: PendingContextMenu,
    onOpenNewTab: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String) -> Unit,
    onDownloadUrl: (String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val headerText = menu.linkUri ?: menu.srcUri ?: ""
    val labelText = menu.title ?: menu.altText ?: headerText

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp)
                .testTag("context_menu_sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = labelText.ifBlank { "Page Element" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (headerText.isNotBlank() && headerText != labelText) {
                Text(
                    text = headerText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            if (!menu.linkUri.isNullOrBlank()) {
                val link = menu.linkUri
                ContextActionRow(
                    icon = AnomahIcons.OpenInNew,
                    label = "Open Link in New Private Tab",
                    onClick = {
                        onDismiss()
                        onOpenNewTab(link)
                    }
                )
                ContextActionRow(
                    icon = AnomahIcons.ContentCopy,
                    label = "Copy Link Address",
                    onClick = {
                        onDismiss()
                        onCopyUrl(link)
                    }
                )
                ContextActionRow(
                    icon = AnomahIcons.Share,
                    label = "Share Link",
                    onClick = {
                        onDismiss()
                        onShareUrl(link)
                    }
                )
                ContextActionRow(
                    icon = AnomahIcons.Download,
                    label = "Download Link via Tor",
                    onClick = {
                        onDismiss()
                        onDownloadUrl(link, menu.title)
                    }
                )
            }

            if (!menu.srcUri.isNullOrBlank()) {
                val src = menu.srcUri
                val isImage = menu.mediaType == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
                ContextActionRow(
                    icon = AnomahIcons.Download,
                    label = if (isImage) "Save Image via Tor" else "Save Media via Tor",
                    onClick = {
                        onDismiss()
                        onDownloadUrl(src, menu.altText ?: menu.title)
                    }
                )
                ContextActionRow(
                    icon = AnomahIcons.ContentCopy,
                    label = if (isImage) "Copy Image Address" else "Copy Media Address",
                    onClick = {
                        onDismiss()
                        onCopyUrl(src)
                    }
                )
                if (menu.linkUri != src) {
                    ContextActionRow(
                        icon = AnomahIcons.OpenInNew,
                        label = if (isImage) "Open Image in New Private Tab" else "Open Media in New Tab",
                        onClick = {
                            onDismiss()
                            onOpenNewTab(src)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageInfoModalSheet(
    tab: BrowserTabState,
    preferences: UserPreferences,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String) -> Unit,
    onZoomChange: (Int) -> Unit,
    onToggleForceDark: (Boolean) -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenCircuitViewer: () -> Unit,
    onOpenShield: () -> Unit,
    onDismiss: () -> Unit
) {
    val hostTitle = tab.securityHost.ifBlank {
        runCatching { android.net.Uri.parse(tab.url).host }.getOrNull() ?: "Current Page"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp)
                .testTag("page_info_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Host + URL + Copy & Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = when {
                        tab.isOnion -> StatusOnion.copy(alpha = 0.16f)
                        tab.isSecure -> StatusConnected.copy(alpha = 0.16f)
                        else -> MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when {
                                tab.isOnion -> AnomahIcons.Hub
                                tab.isSecure -> Icons.Rounded.Lock
                                else -> AnomahIcons.LockOpen
                            },
                            contentDescription = null,
                            tint = when {
                                tab.isOnion -> StatusOnion
                                tab.isSecure -> StatusConnected
                                else -> MaterialTheme.colorScheme.error
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hostTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tab.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { onCopyUrl(tab.url) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(AnomahIcons.ContentCopy, contentDescription = "Copy URL")
                }
                IconButton(
                    onClick = { onShareUrl(tab.url) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(AnomahIcons.Share, contentDescription = "Share URL")
                }
            }

            // Connection & Certificate Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = when {
                            tab.isOnion -> "Tor Onion Service (End-to-End Encrypted)"
                            tab.isSecure -> "Connection is Secure (HTTPS over Tor)"
                            else -> "Connection is Not Encrypted (HTTP)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = when {
                            tab.isOnion -> StatusOnion
                            tab.isSecure -> StatusConnected
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                    if (tab.certIssuer.isNotBlank() || tab.certSubject.isNotBlank()) {
                        if (tab.certSubject.isNotBlank()) {
                            Text(
                                text = "Issued to: ${tab.certSubject}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (tab.certIssuer.isNotBlank()) {
                            Text(
                                text = "Issued by: ${tab.certIssuer}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (tab.certValidUntil.isNotBlank()) {
                            Text(
                                text = "Valid until: ${tab.certValidUntil}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (tab.isOnion) {
                        Text(
                            text = "Cryptographic identity verified via Tor v3 onion key.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!tab.isSecure) {
                        Text(
                            text = "Avoid entering passwords or sensitive information on unencrypted HTTP pages.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Quick Display Controls (Text Zoom + Force Dark + Desktop Mode)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AnomahIcons.FormatSize,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Text Size",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { onZoomChange((preferences.pageZoomPercent - 10).coerceAtLeast(70)) },
                            enabled = preferences.pageZoomPercent > 70,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("-")
                        }
                        Text(
                            text = "${preferences.pageZoomPercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onZoomChange(100) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        OutlinedButton(
                            onClick = { onZoomChange((preferences.pageZoomPercent + 10).coerceAtMost(175)) },
                            enabled = preferences.pageZoomPercent < 175,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase text size", modifier = Modifier.size(16.dp))
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { onToggleForceDark(!preferences.forceDarkWebsites) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AnomahIcons.DarkMode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Force Dark Websites", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Dim light websites automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.forceDarkWebsites,
                            onCheckedChange = onToggleForceDark
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { onToggleDesktopMode() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AnomahIcons.DesktopWindows,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Desktop Site",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = tab.desktopMode,
                            onCheckedChange = { onToggleDesktopMode() }
                        )
                    }
                }
            }

            // Shortcut Row to Circuit Viewer & Anomah Shield
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenCircuitViewer,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(AnomahIcons.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tor Circuit")
                }
                OutlinedButton(
                    onClick = onOpenShield,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(AnomahIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Shield (${tab.blockedTrackersCount})")
                }
            }
        }
    }
}
