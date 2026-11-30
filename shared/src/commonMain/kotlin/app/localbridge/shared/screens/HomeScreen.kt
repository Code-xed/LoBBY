package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.BouncyCard
import app.localbridge.shared.DeviceAvatar
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ExpressiveBeacon
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.ManropeFamily
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.ReactiveIconPill
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.StatusPill
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.formatDuration
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.formatSpeed
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.fill.Stop

/**
 * Shared Home screen extracted from MainActivity for incremental CMP redesign.
 */
@Composable
fun HomeScreen(
    running: Boolean,
    status: String,
    url: String?,
    pairingRequests: List<PairingRequestUi>,
    incomingTransfers: List<IncomingTransferUi>,
    nearbyDevices: List<DiscoveredDevice>,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    progressBarStyle: ProgressBarStyle,
    historyEntries: List<TransferHistoryEntry>,
    hasUnseenHistory: Boolean,
    onDecidePairing: (nonce: String, accept: Boolean) -> Unit,
    onDecideTransfer: (id: String, accept: Boolean) -> Unit,
    onOpenUrl: (String) -> Unit,
    onShowQr: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onToggleServer: () -> Unit,
    onOpenSend: () -> Unit,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onOpenHistory: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                "LoBBY",
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.2).sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text("Fast local-network sharing", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        StatusPill(active = running, activeText = "LIVE", idleText = "IDLE")
    }

    AnimatedVisibility(
        visible = pairingRequests.isNotEmpty(),
        enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
    ) {
        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "PAIRING REQUESTS",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                pairingRequests.forEach { request ->
                    Text(request.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Verification code: ${request.code} · Compare this code with the sender before accepting.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onDecidePairing(request.nonce, true) },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape
                        ) { Text("Accept & trust") }
                        OutlinedButton(
                            onClick = { onDecidePairing(request.nonce, false) },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape
                        ) { Text("Decline") }
                    }
                    if (request != pairingRequests.last()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }
    }

    AnimatedVisibility(
        visible = incomingTransfers.isNotEmpty(),
        enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
    ) {
        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "INCOMING TRANSFERS",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                incomingTransfers.forEach { request ->
                    Text(request.senderName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text(
                        request.files.joinToString(" · ") { it.name },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        maxLines = 3
                    )
                    Text(
                        "${request.files.size} file(s) · ${formatFileSize(request.totalBytes)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    if (request.status == "pending") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onDecideTransfer(request.id, true) },
                                modifier = Modifier.weight(1f),
                                shape = CircleShape
                            ) { Text("Accept") }
                            OutlinedButton(
                                onClick = { onDecideTransfer(request.id, false) },
                                modifier = Modifier.weight(1f),
                                shape = CircleShape
                            ) { Text("Decline") }
                        }
                    } else {
                        val receivedFraction =
                            if (request.totalBytes > 0L) (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f) else 0f
                        Text(
                            "${request.status.replaceFirstChar { it.uppercase() }} · ${formatFileSize(request.receivedBytes)} / ${formatFileSize(request.totalBytes)}",
                            color = MaterialTheme.colorScheme.primary,
                            fontFamily = JetBrainsMonoFamily(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        ExpressiveProgressBar(progress = receivedFraction, style = progressBarStyle)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                formatSpeed(request.speedBytesPerSecond),
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                request.etaSeconds?.let { "${formatDuration(it)} left" } ?: "Calculating ETA…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        request.files.forEachIndexed { fileIndex, file ->
                            val fileReceived = request.fileReceivedBytes.getOrNull(fileIndex) ?: 0L
                            val fileFraction = if (file.size > 0L) {
                                (fileReceived.toFloat() / file.size).coerceIn(0f, 1f)
                            } else if (request.status == "receiving") 0f else 1f
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        file.name,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = ManropeFamily(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${(fileFraction * 100).toInt()}% · ${formatFileSize(fileReceived)} / ${formatFileSize(file.size)}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                ExpressiveProgressBar(progress = fileFraction, style = progressBarStyle)
                            }
                        }
                    }
                    if (request != incomingTransfers.last()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }
    }

    BouncyCard(
        shape = RoundedCornerShape(28.dp),
        containerColor = if (running) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("THIS DEVICE")
                    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                }
                Text(
                    if (running) "Ready to catch files" else "Turn on LoBBY to receive",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (running) "Discoverable on your local network for nearby LoBBY devices and browsers."
                    else "Make this device discoverable on your local network.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
                AnimatedVisibility(
                    visible = url != null,
                    enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
                ) {
                    if (url != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                url,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp))
                                    .clickable { onOpenUrl(url) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Normal,
                                textDecoration = TextDecoration.Underline
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onShowQr, modifier = Modifier.weight(1f), shape = CircleShape) {
                                    Icon(PhosphorIcons.Bold.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("QR code")
                                }
                                OutlinedButton(onClick = { onCopyUrl(url) }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                    Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy link")
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReactiveIconPill(
                        label = if (running) "Turn off" else "Turn on",
                        icon = if (running) PhosphorIcons.Fill.Stop else PhosphorIcons.Fill.Play,
                        onClick = onToggleServer,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onOpenSend,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(PhosphorIcons.Bold.PaperPlaneTilt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Send files", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("NEARBY DEVICES")
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        ExpressiveBeacon(active = true)
                        Text(
                            "Scanning",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (nearbyDevices.isEmpty()) {
                    Text(
                        "No nearby LoBBY devices yet. Turn on LoBBY on another device on the same Wi-Fi or hotspot.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                } else {
                    nearbyDevices.forEachIndexed { index, device ->
                        val isTrusted = isTrustedDevice(device)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                                .clickable { onSelectDevice(device) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DeviceAvatar(name = device.name, trusted = isTrusted)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    device.name.removePrefix("LoBBY-"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "${if (isTrusted) "Trusted · " else ""}${device.host}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 12.sp
                                )
                            }
                            Text("Send →", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        if (index != nearbyDevices.lastIndex) {
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
        }
    }

    BouncyCard(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    PhosphorIcons.Bold.Tray,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                if (hasUnseenHistory) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("RECEIVED & HISTORY")
                Text(
                    if (historyEntries.isEmpty()) "No received files yet" else "${historyEntries.size} transfer(s) in history",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)) {
                Text(
                    "View →",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }
}
