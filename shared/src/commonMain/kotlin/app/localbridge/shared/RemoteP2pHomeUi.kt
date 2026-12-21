package app.localbridge.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.adamglin.phosphoricons.bold.Play
import com.adamglin.phosphoricons.bold.Power
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.WifiHigh
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One mutually paired Ed25519 peer shown in the Home Direct P2P panel. */
data class RemoteP2pPeerUi(
    val peerId: String,
    val pairedAtUnixSecs: Long = 0L,
    val knownAddrs: List<String> = emptyList(),
    val lastStatus: String = ""
)

/** Incoming transfer offer pushed directly by a paired peer. */
data class RemoteP2pIncomingOfferUi(
    val senderPeerId: String,
    val rootHashHex: String,
    val fileName: String,
    val fileSize: Long,
    val chunkSize: Int,
    val chunkCount: Int
)

/** Verified preview parsed from a signed `lobby-file-v1:` manifest token. */
data class RemoteP2pManifestPreview(
    val token: String,
    val ownerPeerId: String,
    val fileName: String,
    val fileSize: Long,
    val totalChunks: Long
)

/** Live progress & stats for an active Direct P2P download. */
data class RemoteP2pActiveTransferUi(
    val fileName: String,
    val bytesDone: Long,
    val totalBytes: Long,
    val chunksDone: Long,
    val totalChunks: Long,
    val resumedChunks: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val etaSeconds: Long = -1L,
    val paused: Boolean = false
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDone.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
}

/** Snapshot of the experimental direct P2P node shown on Home. */
data class RemoteP2pUiState(
    val running: Boolean = false,
    val startingOrStopping: Boolean = false,
    val pingingPeerId: String? = null,
    val sendingToPeerId: String? = null,
    val internetDiscoveryEnabled: Boolean = true,
    val peerId: String = "",
    val listenAddrs: List<String> = emptyList(),
    val trustedPeers: List<RemoteP2pPeerUi> = emptyList(),
    val incomingOffers: List<RemoteP2pIncomingOfferUi> = emptyList(),
    val lastInvitation: String = "",
    val lastManifest: String = "",
    val lastSharedFileName: String = "",
    val pendingManifest: RemoteP2pManifestPreview? = null,
    val activeTransfer: RemoteP2pActiveTransferUi? = null,
    val recentlyPairedPeerId: String? = null,
    val status: String = "Offline · Tap Start node",
    val lastError: String? = null
)

/**
 * Extracts a raw `lobby-pair-v1:` or `lobby-file-v1:` token from either a
 * direct token string, a shared message, or a `lobby://` URL.
 */
fun extractRemoteP2pToken(raw: String, expectedPrefix: String): String {
    val trimmed = raw.trim()
    if (trimmed.startsWith(expectedPrefix)) return trimmed
    if (trimmed.startsWith("lobby://")) {
        val query = trimmed.substringAfter('?', "")
        for (part in query.split('&')) {
            val key = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            if (key == "token" && value.isNotBlank()) {
                val decoded = value.replace("%3A", ":", ignoreCase = true)
                    .replace("%3a", ":")
                if (decoded.startsWith(expectedPrefix)) return decoded
            }
        }
    }
    val idx = trimmed.indexOf(expectedPrefix)
    if (idx >= 0) {
        return trimmed.substring(idx).trim().substringBefore(' ').substringBefore('\n')
    }
    return trimmed
}

/**
 * Platform-neutral controller powering the Home Direct P2P mode.
 * Default / F-Droid / iOS builds bind [UnavailableRemoteP2pHomeController].
 */
interface RemoteP2pHomeController {
    val available: Boolean
    val state: RemoteP2pUiState

    fun setInternetDiscovery(enabled: Boolean)
    suspend fun toggleNode()
    suspend fun ensureRunning()
    suspend fun createInvitation(): String?
    suspend fun acceptInvitation(rawTokenOrLink: String)
    suspend fun refreshPeers()
    suspend fun pingPeer(peerId: String)
    suspend fun revokePeer(peerId: String)
    suspend fun acceptIncomingOffer(offer: RemoteP2pIncomingOfferUi)
    fun declineIncomingOffer(offer: RemoteP2pIncomingOfferUi)
    fun previewManifest(rawTokenOrLink: String)
    suspend fun downloadManifest(rawTokenOrLink: String)
    fun togglePauseActiveTransfer()
    fun cancelActiveTransfer()
    fun clearPendingManifest()
    fun clearRecentlyPaired()
    fun release()
}

/** No-op controller used whenever `-Plobby.experimental.remoteP2p=true` is not enabled. */
object UnavailableRemoteP2pHomeController : RemoteP2pHomeController {
    override val available: Boolean = false
    override val state: RemoteP2pUiState = RemoteP2pUiState()
    override fun setInternetDiscovery(enabled: Boolean) = Unit
    override suspend fun toggleNode() = Unit
    override suspend fun ensureRunning() = Unit
    override suspend fun createInvitation(): String? = null
    override suspend fun acceptInvitation(rawTokenOrLink: String) = Unit
    override suspend fun refreshPeers() = Unit
    override suspend fun pingPeer(peerId: String) = Unit
    override suspend fun revokePeer(peerId: String) = Unit
    override suspend fun acceptIncomingOffer(offer: RemoteP2pIncomingOfferUi) = Unit
    override fun declineIncomingOffer(offer: RemoteP2pIncomingOfferUi) = Unit
    override fun previewManifest(rawTokenOrLink: String) = Unit
    override suspend fun downloadManifest(rawTokenOrLink: String) = Unit
    override fun togglePauseActiveTransfer() = Unit
    override fun cancelActiveTransfer() = Unit
    override fun clearPendingManifest() = Unit
    override fun clearRecentlyPaired() = Unit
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
 * LoBBY-native Direct P2P panel rendered inside Home. Once paired, sending a
 * file matches LAN transfer: pick file → push directly → peer gets an
 * Accept/Decline popup with progress bar, speed, ETA, Pause/Resume & Cancel.
 */
@Composable
fun RemoteP2pHomePanel(
    controller: RemoteP2pHomeController,
    onPickFileToSendToPeer: (peerId: String) -> Unit,
    onPickFileToShare: () -> Unit,
    onCopyText: (label: String, value: String) -> Unit,
    onPasteClipboard: () -> String? = { null },
    onShareText: (title: String, value: String) -> Unit = { _, _ -> },
    onShowQrToken: (title: String, subtitle: String, token: String, shareText: String) -> Unit = { _, _, _, _ -> },
    onPeerPaired: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (!controller.available) return

    val state = controller.state
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current

    var inviteInput by remember { mutableStateOf("") }
    var manifestInput by remember { mutableStateOf("") }
    var showManualManifest by remember { mutableStateOf(false) }

    // Poll trusted devices + incoming push offers while live.
    LaunchedEffect(controller.available, state.running) {
        while (controller.available && state.running) {
            controller.refreshPeers()
            delay(1000)
        }
    }

    LaunchedEffect(state.recentlyPairedPeerId) {
        val paired = state.recentlyPairedPeerId
        if (!paired.isNullOrBlank()) {
            onPeerPaired(paired)
            controller.clearRecentlyPaired()
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active transfer card with real progress bar, speed, ETA, Pause/Resume & Cancel.
        state.activeTransfer?.let { active ->
            LobbySection(title = "Transferring", accent = MaterialTheme.colorScheme.tertiary) {
                LobbyGroupItem(index = 0, count = 1) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = active.fileName,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(active.fraction * 100f).toInt()}%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { active.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            color = if (active.paused) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                        val statsParts = buildList {
                            add("${formatFileSize(active.bytesDone)} / ${formatFileSize(active.totalBytes)}")
                            if (active.paused) {
                                add("Paused")
                            } else if (active.speedBytesPerSec > 0.0) {
                                add(formatSpeed(active.speedBytesPerSec))
                                if (active.etaSeconds >= 0L) add("ETA ${formatDuration(active.etaSeconds)}")
                            }
                            add("${active.chunksDone}/${active.totalChunks} chunks")
                        }
                        Text(
                            text = statsParts.joinToString(" · "),
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LobbyOutlinedButton(
                                onClick = {
                                    feedback.selection()
                                    controller.togglePauseActiveTransfer()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    if (active.paused) PhosphorIcons.Bold.Play else PhosphorIcons.Bold.Power,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(if (active.paused) "Resume" else "Pause", fontSize = 12.sp)
                            }
                            LobbyOutlinedButton(
                                onClick = {
                                    feedback.selection()
                                    controller.cancelActiveTransfer()
                                },
                                destructive = true,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Cancel", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Stop node is ALWAYS enabled so a stuck peer can never lock the UI.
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
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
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
                        loading = state.startingOrStopping,
                        enabled = true,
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

        // Paired devices — LAN-style: tap Send to push a file directly, Ping, or Revoke.
        // Revoke is ALWAYS enabled when running so a faulty peer can always be removed.
        LobbySection(
            title = "Paired devices (${state.trustedPeers.size})",
            accent = Color(0xFF25C7B2)
        ) {
            if (state.trustedPeers.isEmpty()) {
                LobbyGroupItem(index = 0, count = 1) {
                    Text(
                        text = "No paired devices yet. Invite a device below to start sending files directly.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                state.trustedPeers.forEachIndexed { index, peer ->
                    LobbyGroupItem(index = index, count = state.trustedPeers.size) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Peer ${shortId(peer.peerId)}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = JetBrainsMonoFamily(),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val subtitle = when {
                                    state.pingingPeerId == peer.peerId -> "Pinging…"
                                    state.sendingToPeerId == peer.peerId -> "Sending offer…"
                                    peer.lastStatus.isNotBlank() -> peer.lastStatus
                                    peer.knownAddrs.isNotEmpty() -> peer.knownAddrs.first()
                                    else -> "Paired · DHT discovery"
                                }
                                Text(
                                    text = subtitle,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LobbyPrimaryButton(
                                    text = "Send file",
                                    icon = PhosphorIcons.Bold.PaperPlaneTilt,
                                    compact = true,
                                    loading = state.sendingToPeerId == peer.peerId,
                                    enabled = state.running && state.sendingToPeerId == null,
                                    modifier = Modifier.weight(1.3f),
                                    onClick = {
                                        feedback.selection()
                                        onPickFileToSendToPeer(peer.peerId)
                                    }
                                )
                                LobbyOutlinedButton(
                                    onClick = {
                                        feedback.selection()
                                        scope.launch { controller.pingPeer(peer.peerId) }
                                    },
                                    enabled = state.running && state.pingingPeerId != peer.peerId,
                                    modifier = Modifier.weight(0.9f)
                                ) {
                                    Icon(
                                        PhosphorIcons.Bold.Lightning,
                                        contentDescription = "Ping",
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text("Ping", fontSize = 11.5.sp)
                                }
                                LobbyOutlinedButton(
                                    onClick = {
                                        feedback.selection()
                                        scope.launch { controller.revokePeer(peer.peerId) }
                                    },
                                    destructive = true,
                                    enabled = state.running
                                ) {
                                    Icon(
                                        PhosphorIcons.Bold.Trash,
                                        contentDescription = "Remove peer",
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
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
                            text = "Invite QR",
                            icon = PhosphorIcons.Bold.QrCode,
                            enabled = state.running && !state.startingOrStopping,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                feedback.selection()
                                scope.launch {
                                    val token = controller.createInvitation()
                                    if (!token.isNullOrBlank()) {
                                        val shareMsg = "LoBBY P2P invite (copy into Direct P2P):\n$token"
                                        onShowQrToken(
                                            "Pair with LoBBY P2P",
                                            "Waiting for peer · single-use (10 min)",
                                            token,
                                            shareMsg
                                        )
                                    }
                                }
                            }
                        )
                        if (state.lastInvitation.isNotBlank()) {
                            LobbyOutlinedButton(
                                onClick = {
                                    val shareMsg = "LoBBY P2P invite (copy into Direct P2P):\n${state.lastInvitation}"
                                    onShareText("LoBBY P2P invite", shareMsg)
                                }
                            ) {
                                Icon(
                                    PhosphorIcons.Bold.PaperPlaneTilt,
                                    contentDescription = "Share invite",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Share", fontSize = 12.sp)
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
                            enabled = state.running,
                            onClick = {
                                val raw = inviteInput.trim()
                                feedback.playHaptic(HapticEvent.MEDIUM)
                                scope.launch {
                                    controller.acceptInvitation(raw)
                                    inviteInput = ""
                                }
                            }
                        )
                    }
                }
            }
        }

        // Optional manual manifest fallback (tucked away cleanly so main flow stays simple).
        LobbySection(title = "Manual manifest (optional)", accent = Color(0xFFFF9F43)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.selection()
                                onPickFileToShare()
                            },
                            enabled = state.running,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(PhosphorIcons.Bold.File, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share code", fontSize = 12.sp)
                        }
                        LobbyOutlinedButton(
                            onClick = { showManualManifest = !showManualManifest },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (showManualManifest) "Hide paste" else "Paste code", fontSize = 12.sp)
                        }
                    }
                    if (state.lastManifest.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.lastSharedFileName.ifBlank { "Shared file" },
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconActionPill(
                                icon = PhosphorIcons.Bold.Copy,
                                label = "Copy",
                                onClick = { onCopyText("File manifest", state.lastManifest) }
                            )
                        }
                    }
                    if (showManualManifest) {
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
                                label = { Text("Paste manifest") },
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
                                        text = "${preview.fileName} · ${formatFileSize(preview.fileSize)}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    LobbyPrimaryButton(
                                        text = "Download & verify",
                                        icon = PhosphorIcons.Bold.File,
                                        enabled = state.running && state.activeTransfer == null,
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
