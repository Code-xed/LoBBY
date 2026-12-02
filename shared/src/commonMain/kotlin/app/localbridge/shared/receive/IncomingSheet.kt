package app.localbridge.shared.receive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.deviceSigilPrimaryColor
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.LocalSheetClose
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.screens.IncomingTransferUi
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.VideoCamera

/**
 * Foreground incoming transfer approval sheet (S6).
 * Dismissing the sheet without choosing leaves the request pending on Home.
 */
@Composable
fun IncomingSheet(
    request: IncomingTransferUi,
    senderTrusted: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onDismiss: () -> Unit
) {
    LobbySheet(onDismissRequest = onDismiss) {
        val closeSheet = LocalSheetClose.current
        val feedback = LocalFeedback.current
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DeviceAvatarV2(
                name = request.senderName,
                trusted = senderTrusted,
                size = 56.dp,
                state = AvatarState.Waiting,
                showIncomingRipple = true,
                ringColorOverride = deviceSigilPrimaryColor(request.senderName)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${request.senderName} wants to send ${request.files.size} file(s)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        formatFileSize(request.totalBytes),
                        fontFamily = JetBrainsMonoFamily(),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (senderTrusted) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            if (senderTrusted) "Trusted" else "Not paired",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (senderTrusted) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        val previewFiles = request.files.take(4)
        val remaining = (request.files.size - previewFiles.size).coerceAtLeast(0)
        LobbySection {
            previewFiles.forEachIndexed { index, file ->
                val icon = when {
                    file.mimeType.startsWith("audio/") -> PhosphorIcons.Bold.MusicNote
                    file.mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
                    file.mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
                    else -> PhosphorIcons.Bold.File
                }
                LobbyGroupItem(
                    index = index,
                    count = previewFiles.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(file.name, modifier = Modifier.weight(1f), maxLines = 1, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                        Text(
                            formatFileSize(file.size),
                            fontFamily = JetBrainsMonoFamily(),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        if (remaining > 0) {
            Text(
                "+$remaining more file(s)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = {
                    feedback.playHaptic(HapticEvent.WARNING)
                    closeSheet()
                    onDecline()
                },
                modifier = Modifier.weight(1f),
                shape = CircleShape
            ) { Text("Decline") }
            Spacer(Modifier.width(2.dp))
            Button(
                onClick = {
                    feedback.playHaptic(HapticEvent.SUCCESS)
                    feedback.playSound(SoundEvent.RECEIVE_START)
                    closeSheet()
                    onAccept()
                },
                modifier = Modifier.weight(1f),
                shape = CircleShape
            ) { Text("Accept", fontWeight = FontWeight.Bold) }
        }
    }
}
