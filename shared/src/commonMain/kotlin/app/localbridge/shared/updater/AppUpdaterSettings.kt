package app.localbridge.shared.updater

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsRow
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Flask
import com.adamglin.phosphoricons.bold.Sparkle
import com.adamglin.phosphoricons.bold.Tray

fun updateChannelLabel(channel: UpdateChannel): String = when (channel) {
    UpdateChannel.STABLE -> "Stable"
    UpdateChannel.BETA -> "Beta"
    UpdateChannel.ALL_RELEASES -> "All releases"
}

fun updateChannelDescription(channel: UpdateChannel): String = when (channel) {
    UpdateChannel.STABLE -> "Everyday releases, fully tested."
    UpdateChannel.BETA -> "Early builds that may still have rough edges."
    UpdateChannel.ALL_RELEASES -> "Every published release, including previews."
}

@Composable
fun UpdateChannelPickerDialog(
    current: UpdateChannel,
    onSelect: (UpdateChannel) -> Unit,
    onDismiss: () -> Unit
) {
    LobbyDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update channel") },
        text = {
            Column(
                modifier = Modifier
                    .selectableGroup()
                    .verticalScroll(rememberScrollState())
            ) {
                UpdateChannel.entries
                    .filter { it != UpdateChannel.ALL_RELEASES }
                    .forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = option == current,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(option) }
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(selected = option == current, onClick = null)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = updateChannelLabel(option),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = updateChannelDescription(option),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun AppUpdaterSettingsSection(controller: AppUpdaterController) {
    if (!AppUpdaterPlatform.isSupported) return

    val state by controller.uiState.collectAsState()
    var showChannelDialog by remember { mutableStateOf(false) }
    val showChannel = !AppUpdaterPlatform.hasSingleUpdateChannel
    val showDebugPreview = AppUpdaterPlatform.isDebugBuild
    val itemCount = (if (showChannel) 1 else 0) + 1 + (if (showDebugPreview) 1 else 0)
    var index = 0

    LobbySection(title = "Updates", accent = Color(0xFF5B7CFA)) {
        if (showChannel) {
            LobbyGroupItem(index = index++, count = itemCount) {
                SettingsRow(
                    title = "Update channel",
                    subtitle = updateChannelDescription(state.updateChannel),
                    icon = PhosphorIcons.Bold.Sparkle,
                    accent = Color(0xFF5B7CFA),
                    trailingMeta = updateChannelLabel(state.updateChannel),
                    onClick = { showChannelDialog = true }
                )
            }
        }
        LobbyGroupItem(index = index++, count = itemCount) {
            SettingsRow(
                title = "Check for updates",
                subtitle = if (state.isChecking) {
                    "Checking GitHub for a newer release…"
                } else {
                    "Look for a newer LOBBY release on GitHub"
                },
                icon = PhosphorIcons.Bold.Tray,
                accent = Color(0xFF25C7B2),
                onClick = {
                    controller.checkForUpdates(force = true, showNoUpdateFeedback = true)
                }
            )
        }
        if (showDebugPreview) {
            LobbyGroupItem(index = index, count = itemCount) {
                SettingsRow(
                    title = "Test update banner",
                    subtitle = "Preview the update banner and simulated download progress.",
                    icon = PhosphorIcons.Bold.Flask,
                    accent = Color(0xFFFF9F43),
                    onClick = controller::showDebugTestUpdate
                )
            }
        }
    }

    if (showChannelDialog) {
        UpdateChannelPickerDialog(
            current = state.updateChannel,
            onSelect = { selected ->
                controller.setUpdateChannel(selected)
                showChannelDialog = false
            },
            onDismiss = { showChannelDialog = false }
        )
    }
}
