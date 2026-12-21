package app.localbridge.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Globe
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.Power
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.WifiHigh
import kotlinx.coroutines.launch

/** One mutually paired Ed25519 peer shown in the Home Direct P2P panel. */
data class RemoteP2pPeerUi(
    val peerId: String,
    val pairedAtUnixSecs: Long = 0L,
    val knownAddrs: List<String> = emptyList(),
    val lastStatus: String = ""
)

/** Verified preview parsed from a signed `lobby-file-v1:` manifest token. */
data class RemoteP2pManifestPreview(
    val token: String,
    val ownerPeerId: String,
    val fileName: String,
    val fileSize: Long,
    val totalChunks: Long
)

/** Snapshot of the experimental direct P2P node shown on Home. */
data class RemoteP2pUiState(
    val running: Boolean = false,
    val busy: Boolean = false,
    val internetDiscoveryEnabled: Boolean = true,
    val peerId: String = "",
    val listenAddrs: List<String> = emptyList(),
    val trustedPeers: List<RemoteP2pPeerUi> = emptyList(),
    val lastInvitation: String = "",
    val lastManifest: String = "",
    val lastSharedFileName: String = "",
    val pendingManifest: RemoteP2pManifestPreview? = null,
    val status: String = "Offline · Tap Start node",
    val lastError: String? = null
)

/**
 * Platform-neutral controller powering the Home Direct P2P mode.
 * Default / F-Droid / iOS builds bind [UnavailableRemoteP2pHomeController].
 */
interface RemoteP2pHomeController {
    val available: Boolean
    val state: RemoteP2pUiState

    fun setInternetDiscovery(enabled: Boolean)
    suspend fun toggleNode()
    suspend fun createInvitation(): String?
    suspend fun acceptInvitation(token: String)
    suspend fun pingPeer(peerId: String)
    suspend fun revokePeer(peerId: String)
    fun previewManifest(token: String)
    suspend fun downloadManifest(token: String)
    fun clearPendingManifest()
    fun release()
}

/** No-op controller used whenever `-Plobby.experimental.remoteP2p=true` is not enabled. */
object UnavailableRemoteP2pHomeController : RemoteP2pHomeController {
    override val available: Boolean = false
    override val state: RemoteP2pUiState = RemoteP2pUiState()
    override fun setInternetDiscovery(enabled: Boolean) = Unit
    override suspend fun toggleNode() = Unit
    override suspend fun createInvitation(): String? = null
    override suspend fun acceptInvitation(token: String) = Unit
    override suspend fun pingPeer(peerId: String) = Unit
    override suspend fun revokePeer(peerId: String) = Unit
    override fun previewManifest(token: String) = Unit
    override suspend fun downloadManifest(token: String) = Unit
    override fun clearPendingManifest() = Unit
    override fun release() = Unit
}

/** Compact 3-way switcher shown on Home only in opt-in Remote P2P builds. */
@Composable
fun RemoteP2pModeBar(
    selected: DiscoveryTransportMode,
    onSelect: (DiscoveryTransportMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val containerBase = MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(
        shape = CircleShape,
        color = if (spec.isGlass) Color.Transparent else containerBase,
        modifier = modifier
            .fillMaxWidth()
            .let {
                if (spec.isGlass) {
                    it.lobbyGlassSurface(CircleShape, spec, containerBase, fillAlpha = 0.86f, strokeWidthDp = 0.85f)
                } else {
                    it
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeSegment(
                label = "LAN Wi-Fi",
                icon = PhosphorIcons.Bold.WifiHigh,
                selected = selected == DiscoveryTransportMode.LAN_MDNS,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(DiscoveryTransportMode.LAN_MDNS) }
            )
            ModeSegment(
                label = "Wi-Fi Direct",
                icon = PhosphorIcons.Bold.Broadcast,
                selected = selected == DiscoveryTransportMode.WIFI_DIRECT,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(DiscoveryTransportMode.WIFI_DIRECT) }
            )
            ModeSegment(
                label = "Direct P2P",
                icon = PhosphorIcons.Bold.Globe,
                selected = selected == DiscoveryTransportMode.REMOTE_P2P,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(DiscoveryTransportMode.REMOTE_P2P) }
            )
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier.lobbyPressable(shape = CircleShape, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = fg,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * LoBBY-native Direct P2P panel rendered inside Home when
 * [DiscoveryTransportMode.REMOTE_P2P] is selected. Zero manual Peer ID or
 * IP:port boxes are required — invitations carry routable direct addresses and
 * manifests carry the sender identity, real filename, and size.
 */
@Composable
fun RemoteP2pHomePanel(
    controller: RemoteP2pHomeController,
    onPickFileToShare: () -> Unit,
    onCopyText: (label: String, value: String) -> Unit,
    onPasteClipboard: () -> String? = { null },
    onShareText: (title: String, value: String) -> Unit = { _, _ -> },
    onShowQrToken: (title: String, subtitle: String, token: String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    if (!controller.available) return

    val state = controller.state
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current

    var inviteInput by remember { mutableStateOf("") }
    var manifestInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LobbySection(title = "Direct P2P", accent = MaterialTheme.colorScheme.primary) {
            LobbyGroupItem(index = 0, count = 2) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = state.status,
                                color = if (state.lastError != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (state.peerId.isNotBlank()) {
                                    "ID ${shortId(state.peerId)} · Direct QUIC, no relay"
                                } else {
                                    "Direct QUIC only · No relay fallback"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                        if (state.peerId.isNotBlank()) {
                            IconActionPill(
                                icon = PhosphorIcons.Bold.Copy,
                                label = "ID",
                                onClick = { onCopyText("Peer ID", state.peerId) }
                            )
                        }
                    }
                    LobbyPrimaryButton(
                        text = if (state.running) "Stop node" else "Start node",
                        icon = PhosphorIcons.Bold.Power,
                        loading = state.busy,
                        enabled = !state.busy,
                        onClick = {
                            feedback.playHaptic(HapticEvent.MEDIUM)
                            scope.launch { controller.toggleNode() }
                        }
                    )
                }
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsToggle(
                    title = "Internet discovery (DHT & UPnP)",
                    subtitle = "Auto-resolve paired peers across networks",
                    checked = state.internetDiscoveryEnabled,
                    onCheckedChange = { enabled -> controller.setInternetDiscovery(enabled) },
                    icon = PhosphorIcons.Bold.Globe,
                    accent = Color(0xFF64B5F6)
                )
            }
        }

        LobbySection(title = "Pair a device", accent = Color(0xFF64B5F6)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LobbyPrimaryButton(
                            text = "Show invite QR",
                            icon = PhosphorIcons.Bold.QrCode,
                            enabled = state.running && !state.busy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                feedback.selection()
                                scope.launch {
                                    val token = controller.createInvitation()
                                    if (!token.isNullOrBlank()) {
                                        onShowQrToken(
                                            "Pair with LoBBY P2P",
                                            "Single-use invite · expires in 10 min",
                                            token
                                        )
                                    }
                                }
                            }
                        )
                        if (state.lastInvitation.isNotBlank()) {
                            LobbyOutlinedButton(
                                onClick = {
                                    onShareText("LoBBY P2P invite", state.lastInvitation)
                                }
                            ) {
                                Icon(
                                    PhosphorIcons.Bold.PaperPlaneTilt,
                                    contentDescription = "Share invite",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LobbyTextField(
                            value = inviteInput,
                            onValueChange = { inviteInput = it },
                            label = { Text("Paste invite code") },
                            placeholder = { Text("lobby-pair-v1:…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconActionPill(
                            icon = PhosphorIcons.Bold.Copy,
                            label = "Paste",
                            onClick = {
                                onPasteClipboard()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                    inviteInput = it
                                }
                            }
                        )
                    }

                    if (inviteInput.isNotBlank()) {
                        LobbyPrimaryButton(
                            text = "Pair now",
                            icon = PhosphorIcons.Bold.ShieldCheck,
                            enabled = state.running && !state.busy,
                            onClick = {
                                val token = inviteInput.trim()
                                feedback.playHaptic(HapticEvent.MEDIUM)
                                scope.launch {
                                    controller.acceptInvitation(token)
                                    inviteInput = ""
                                }
                            }
                        )
                    }
                }
            }
        }

        LobbySection(
            title = "Paired devices (${state.trustedPeers.size})",
            accent = Color(0xFF25C7B2)
        ) {
            if (state.trustedPeers.isEmpty()) {
                LobbyGroupItem(index = 0, count = 1) {
                    Text(
                        text = "No paired devices yet. Share an invite QR or paste one above.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                state.trustedPeers.forEachIndexed { index, peer ->
                    LobbyGroupItem(index = index, count = state.trustedPeers.size) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Peer ${shortId(peer.peerId)}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = JetBrainsMonoFamily(),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val subtitle = when {
                                    peer.lastStatus.isNotBlank() -> peer.lastStatus
                                    peer.knownAddrs.isNotEmpty() -> peer.knownAddrs.first()
                                    else -> "Via DHT discovery"
                                }
                                Text(
                                    text = subtitle,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LobbyOutlinedButton(
                                onClick = {
                                    feedback.selection()
                                    scope.launch { controller.pingPeer(peer.peerId) }
                                },
                                enabled = state.running && !state.busy
                            ) {
                                Icon(
                                    PhosphorIcons.Bold.Lightning,
                                    contentDescription = "Ping",
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Ping", fontSize = 11.5.sp)
                            }
                            LobbyOutlinedButton(
                                onClick = {
                                    feedback.selection()
                                    scope.launch { controller.revokePeer(peer.peerId) }
                                },
                                destructive = true,
                                enabled = state.running && !state.busy
                            ) {
                                Icon(
                                    PhosphorIcons.Bold.Trash,
                                    contentDescription = "Revoke",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        LobbySection(title = "Send & receive", accent = Color(0xFFFF9F43)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LobbyPrimaryButton(
                        text = "Pick file to share",
                        icon = PhosphorIcons.Bold.File,
                        enabled = state.running && !state.busy,
                        onClick = {
                            feedback.selection()
                            onPickFileToShare()
                        }
                    )
                    if (state.lastManifest.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Ready to send: ${state.lastSharedFileName.ifBlank { "Shared file" }}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LobbyOutlinedButton(
                                        onClick = {
                                            onShowQrToken(
                                                state.lastSharedFileName.ifBlank { "Shared file" },
                                                "Scan or share with a paired device",
                                                state.lastManifest
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(PhosphorIcons.Bold.QrCode, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("QR", fontSize = 12.sp)
                                    }
                                    LobbyOutlinedButton(
                                        onClick = { onShareText("LoBBY P2P file", state.lastManifest) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(PhosphorIcons.Bold.PaperPlaneTilt, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Share", fontSize = 12.sp)
                                    }
                                    LobbyOutlinedButton(
                                        onClick = { onCopyText("File manifest", state.lastManifest) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LobbyTextField(
                            value = manifestInput,
                            onValueChange = { updated ->
                                manifestInput = updated
                                controller.previewManifest(updated)
                            },
                            label = { Text("Paste file manifest") },
                            placeholder = { Text("lobby-file-v1:…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconActionPill(
                            icon = PhosphorIcons.Bold.Copy,
                            label = "Paste",
                            onClick = {
                                onPasteClipboard()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                    manifestInput = it
                                    controller.previewManifest(it)
                                }
                            }
                        )
                    }

                    state.pendingManifest?.let { preview ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = preview.fileName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatFileSize(preview.fileSize)} · from ${shortId(preview.ownerPeerId)} · ${preview.totalChunks} chunks",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                )
                                LobbyPrimaryButton(
                                    text = "Download & verify",
                                    icon = PhosphorIcons.Bold.File,
                                    enabled = state.running && !state.busy,
                                    onClick = {
                                        val token = preview.token
                                        feedback.playHaptic(HapticEvent.MEDIUM)
                                        scope.launch {
                                            controller.downloadManifest(token)
                                            manifestInput = ""
                                            controller.clearPendingManifest()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.lobbyPressable(shape = CircleShape, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

private fun shortId(peerId: String): String =
    if (peerId.length <= 12) peerId else "${peerId.take(6)}…${peerId.takeLast(4)}"
