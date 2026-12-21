package app.localbridge.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.desktop.DesktopController
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyPrimaryButton
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Check

@Composable
internal fun OutgoingPairDialog(controller: DesktopController) {
    val code = controller.pairCode ?: return
    LobbyDialog(
        onDismissRequest = controller::cancelPairing,
        title = { Text("Pair with ${code.peerName}") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Confirm that the other device shows this code:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                if (code.code.isBlank()) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("Requesting a pairing code…", fontSize = 12.sp)
                } else {
                    Text(
                        text = spacedCode(code.code),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 7.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Both devices derive this code from the signed public keys and nonce.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            TextButton(onClick = controller::cancelPairing) { Text("Cancel") }
        }
    )
}

@Composable
internal fun IncomingPairDialog(controller: DesktopController) {
    if (controller.pairCode != null) return
    val request = controller.pairingRequests.firstOrNull() ?: return
    LobbyDialog(
        onDismissRequest = { controller.decidePairing(request.nonce, false) },
        title = { Text("Pairing request") },
        text = {
            Column {
                Text(
                    text = "${request.name.removePrefix("LoBBY-")} wants to pair with this device.",
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = spacedCode(request.code),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "The same code must appear on the other device.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            LobbyPrimaryButton(
                text = "Accept",
                onClick = { controller.decidePairing(request.nonce, true) },
                compact = true
            )
        },
        dismissButton = {
            TextButton(onClick = { controller.decidePairing(request.nonce, false) }) {
                Text("Decline")
            }
        }
    )
}

@Composable
internal fun IncomingTransferDialog(controller: DesktopController) {
    if (controller.pairCode != null || controller.pairingRequests.isNotEmpty()) return
    val offer = controller.incomingOffers.firstOrNull { it.status == "pending" } ?: return
    LobbyDialog(
        onDismissRequest = { controller.decideTransfer(offer.id, false) },
        title = { Text("Incoming files") },
        text = {
            Column {
                Text(
                    text = "${offer.senderName.removePrefix("LoBBY-")} wants to send ${offer.files.size} file(s) " +
                        "(${formatFileSize(offer.totalBytes)}).",
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                offer.files.take(5).forEach { file ->
                    Text(
                        text = "· ${file.name} (${formatFileSize(file.size)})",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (offer.files.size > 5) {
                    Text("· +${offer.files.size - 5} more", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            LobbyPrimaryButton(
                text = "Accept",
                icon = PhosphorIcons.Bold.Check,
                onClick = { controller.decideTransfer(offer.id, true) },
                compact = true
            )
        },
        dismissButton = {
            TextButton(onClick = { controller.decideTransfer(offer.id, false) }) {
                Text("Decline")
            }
        }
    )
}
