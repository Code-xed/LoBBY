package app.localbridge.shared

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.LaunchedEffect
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
    val lastStatus: String = "",
    val displayName: String = "",
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
    val platform: DevicePlatform = DevicePlatform.UNKNOWN
) {
    /** User-friendly label preferring the exchanged/renamed display name. */
    val effectiveName: String
        get() = displayName.trim().ifBlank { "P2P-${shortId(peerId)}" }

    /** Adapts this paired Direct P2P peer into LoBBY's unified recipient model. */
    fun toDiscoveredDevice(): DiscoveredDevice = DiscoveredDevice(
        name = effectiveName,
        host = "remotep2p://$peerId",
        port = knownAddrs.firstOrNull()?.substringAfterLast(':')?.toIntOrNull() ?: 0,
        deviceId = peerId,
        platform = if (platform == DevicePlatform.UNKNOWN) DevicePlatform.ANDROID else platform,
        avatarId = avatarId,
        avatarColorId = avatarColorId
    )
}

/** Incoming transfer offer pushed directly by a paired peer. */
data class RemoteP2pIncomingOfferUi(
    val senderPeerId: String,
    val rootHashHex: String,
    val fileName: String,
    val fileSize: Long,
    val chunkSize: Int,
    val chunkCount: Int
) {
    val unifiedTransferId: String
        get() = "remotep2p-offer:$senderPeerId:$rootHashHex"
}

/** Outgoing offer tracked on the sender with live status from the receiver. */
data class RemoteP2pOutgoingOfferUi(
    val peerId: String,
    val rootHashHex: String,
    val fileName: String,
    val fileSize: Long,
    val status: String = "waiting"
)

/** Partial download discovered in `LobbyShare/P2P/` ready to resume or discard. */
data class RemoteP2pResumableDownloadUi(
    val id: String,
    val fileName: String,
    val partialBytes: Long,
    val totalBytes: Long,
    val senderPeerId: String = "",
    val canResumeDirectly: Boolean = false
)

/** Active entry in the node's outgoing `ShareRegistry`. */
data class RemoteP2pSharedFileUi(
    val rootHashHex: String,
    val fileName: String,
    val fileSize: Long
)

/** Single probe attempt inside a direct NAT traversal diagnostic report. */
data class RemoteP2pRouteAttemptUi(
    val addr: String,
    val addressClass: String,
    val round: Int,
    val succeeded: Boolean,
    val durationMs: Long,
    val error: String? = null
)

/** Structured direct NAT traversal diagnostic result for a paired peer. */
data class RemoteP2pRouteReportUi(
    val peerId: String,
    val selectedAddr: String,
    val selectedClass: String,
    val roundsAttempted: Int,
    val attempts: List<RemoteP2pRouteAttemptUi> = emptyList(),
    val error: String? = null
)

/** Verified preview parsed from a signed `lobby-file-v1:` manifest token. */
data class RemoteP2pManifestPreview(
    val token: String,
    val ownerPeerId: String,
    val fileName: String,
    val fileSize: Long,
    val totalChunks: Long
)

/** Per-file progress entry inside a single unified Direct P2P batch transfer. */
data class RemoteP2pActiveBatchFileUi(
    val fileName: String,
    val totalBytes: Long,
    val bytesDone: Long = 0L,
    val rootHashHex: String = "",
    val done: Boolean = false
)

/** Live progress & stats for an active Direct P2P download (single file or batch). */
data class RemoteP2pActiveTransferUi(
    val fileName: String,
    val bytesDone: Long,
    val totalBytes: Long,
    val chunksDone: Long,
    val totalChunks: Long,
    val resumedChunks: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val etaSeconds: Long = -1L,
    val paused: Boolean = false,
    val senderPeerId: String = "",
    val rootHashHex: String = "",
    val batchId: String = "",
    val batchFiles: List<RemoteP2pActiveBatchFileUi> = emptyList()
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
    val diagnosingPeerId: String? = null,
    val internetDiscoveryEnabled: Boolean = true,
    val peerId: String = "",
    val listenAddrs: List<String> = emptyList(),
    val trustedPeers: List<RemoteP2pPeerUi> = emptyList(),
    val incomingOffers: List<RemoteP2pIncomingOfferUi> = emptyList(),
    val outgoingOffers: List<RemoteP2pOutgoingOfferUi> = emptyList(),
    val resumableDownloads: List<RemoteP2pResumableDownloadUi> = emptyList(),
    val sharedFiles: List<RemoteP2pSharedFileUi> = emptyList(),
    val lastRouteReport: RemoteP2pRouteReportUi? = null,
    val lastInvitation: String = "",
    val lastManifest: String = "",
    val lastSharedFileName: String = "",
    val pendingManifest: RemoteP2pManifestPreview? = null,
    val activeTransfer: RemoteP2pActiveTransferUi? = null,
    val recentlyPairedPeerId: String? = null,
    val status: String = "Offline · Tap Start node",
    val lastError: String? = null
)

/** Public redirect page base used so WhatsApp and messengers auto-link invites. */
const val REMOTE_P2P_PUBLIC_LINK_BASE = "https://code-xed.github.io/LoBBY"

/** Builds a clickable HTTPS link that redirects to `lobby://pair?token=...`. */
fun buildRemoteP2pPairUrl(token: String): String =
    "$REMOTE_P2P_PUBLIC_LINK_BASE/pair/#token=${encodeQueryToken(token)}"

/** Builds a clickable HTTPS link that redirects to `lobby://file?token=...`. */
fun buildRemoteP2pFileUrl(token: String): String =
    "$REMOTE_P2P_PUBLIC_LINK_BASE/file/#token=${encodeQueryToken(token)}"

private fun encodeQueryToken(token: String): String =
    token.replace(":", "%3A")

/**
 * Extracts a raw `lobby-pair-v1:` or `lobby-file-v1:` token from either a
 * direct token string, a shared message, a `lobby://` link, or a clickable
 * `https://code-xed.github.io/LoBBY/pair/#token=...` (or `?token=...`) URL.
 */
fun extractRemoteP2pToken(raw: String, expectedPrefix: String): String {
    val trimmed = raw.trim()
    if (trimmed.startsWith(expectedPrefix)) return trimmed
    if (trimmed.startsWith("lobby://") || trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
        val paramBlocks = listOf(
            trimmed.substringAfter('#', ""),
            trimmed.substringAfter('?', "").substringBefore('#')
        )
        for (block in paramBlocks) {
            for (part in block.split('&')) {
                val key = part.substringBefore('=')
                val value = part.substringAfter('=', "")
                if (key == "token" && value.isNotBlank()) {
                    val decoded = value.replace("%3A", ":", ignoreCase = true)
                        .replace("%3a", ":")
                    if (decoded.startsWith(expectedPrefix)) return decoded
                }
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
 * Android debug builds and opted-in desktop/release builds bind the native
 * controller; default release, desktop, and iOS builds bind the no-op stub.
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
    suspend fun acceptAllOffersFrom(senderPeerId: String) = Unit
    fun declineAllOffersFrom(senderPeerId: String) = Unit
    fun previewManifest(rawTokenOrLink: String)
    suspend fun downloadManifest(rawTokenOrLink: String)
    suspend fun downloadFromSwarm(
        manifestToken: String,
        peerIds: List<String>,
        seedAfterDownload: Boolean
    ) = Unit
    suspend fun resumePartialDownload(item: RemoteP2pResumableDownloadUi) = Unit
    fun discardPartialDownload(item: RemoteP2pResumableDownloadUi) = Unit
    suspend fun unshareFile(rootHashHex: String) = Unit
    suspend fun clearSharedFilesCache() = Unit
    suspend fun diagnosePeer(peerId: String) = Unit
    fun clearRouteReport() = Unit
    fun renamePeer(peerId: String, displayName: String) = Unit
    fun updatePeerAddresses(peerId: String, addrs: List<String>) = Unit
    fun syncLocalProfile(
        displayName: String,
        avatarId: String,
        avatarColorId: String,
        platform: String
    ) = Unit
    fun togglePauseActiveTransfer()
    fun cancelActiveTransfer()
    fun clearPendingManifest()
    fun clearRecentlyPaired()
    fun release()
}

/** No-op controller used when native Direct P2P is not packaged (default release/desktop/iOS). */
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
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.WORMY_LINE,
    onCopyText: (label: String, value: String) -> Unit,
    onPasteClipboard: () -> String? = { null },
    onShareText: (title: String, value: String) -> Unit = { _, _ -> },
    onShowQrToken: (title: String, subtitle: String, token: String, shareText: String) -> Unit = { _, _, _, _ -> },
    onPeerPaired: (String) -> Unit = {},
    showActiveTransferCard: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (!controller.available) return

    val state = controller.state
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current

    var inviteInput by remember { mutableStateOf("") }
    var manifestInput by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }
    var showManualManifest by remember { mutableStateOf(false) }
    var showSwarmPanel by remember { mutableStateOf(false) }
    var swarmManifestInput by remember { mutableStateOf("") }
    var swarmSeedAfter by remember { mutableStateOf(false) }
    var selectedSwarmPeerIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSharedFiles by remember { mutableStateOf(false) }
    var showResumables by remember { mutableStateOf(false) }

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
        if (showActiveTransferCard) state.activeTransfer?.let { active ->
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
                        ExpressiveProgressBar(
                            progress = active.fraction,
                            style = progressBarStyle,
                            colorOverride = if (active.paused) MaterialTheme.colorScheme.secondary else null,
                            modifier = Modifier.fillMaxWidth()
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

        // Essential P2P controls: status, quick ID copy, and quick paired-device removal.
        LobbySection(title = "Direct P2P options", accent = MaterialTheme.colorScheme.primary) {
            val optionsCount = 1 + state.trustedPeers.size
            LobbyGroupItem(index = 0, count = optionsCount) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = state.lastError ?: state.status,
                            color = if (state.lastError != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (state.peerId.isNotBlank()) {
                                "ID ${shortId(state.peerId)} · Direct QUIC, no relay"
                            } else {
                                "Direct QUIC only · No relay fallback"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                    if (state.peerId.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        IconActionPill(
                            icon = PhosphorIcons.Bold.Copy,
                            label = "Copy ID",
                            onClick = { onCopyText("Peer ID", state.peerId) }
                        )
                    }
                }
            }
            state.trustedPeers.forEachIndexed { idx, peer ->
                LobbyGroupItem(index = idx + 1, count = optionsCount) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = peer.effectiveName,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = peer.lastStatus.ifBlank { "Paired · ${shortId(peer.peerId)}" },
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        IconActionPill(
                            icon = PhosphorIcons.Bold.Trash,
                            label = "Remove",
                            destructive = true,
                            onClick = {
                                feedback.selection()
                                scope.launch { controller.revokePeer(peer.peerId) }
                            }
                        )
                    }
                }
            }
        }

        // Remote-first pairing: Share link directly (no forced QR modal), Copy, or optional QR.
        LobbySection(title = "Pair a device", accent = Color(0xFF64B5F6)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LobbyPrimaryButton(
                            text = "Share invite link",
                            icon = PhosphorIcons.Bold.PaperPlaneTilt,
                            enabled = state.running && !state.startingOrStopping,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                feedback.selection()
                                scope.launch {
                                    val token = controller.createInvitation()
                                    if (!token.isNullOrBlank()) {
                                        val link = buildRemoteP2pPairUrl(token)
                                        val shareMsg = "Join me on LoBBY Direct P2P:\n$link\n\nCode:\n$token"
                                        onShareText("LoBBY P2P invite", shareMsg)
                                    }
                                }
                            }
                        )
                        IconActionPill(
                            icon = PhosphorIcons.Bold.Copy,
                            label = "Copy",
                            onClick = {
                                if (!state.running && state.lastInvitation.isBlank()) return@IconActionPill
                                feedback.selection()
                                scope.launch {
                                    val token = state.lastInvitation.ifBlank {
                                        controller.createInvitation().orEmpty()
                                    }
                                    if (token.isNotBlank()) {
                                        onCopyText("Invite link", buildRemoteP2pPairUrl(token))
                                    }
                                }
                            }
                        )
                        IconActionPill(
                            icon = PhosphorIcons.Bold.QrCode,
                            label = "QR",
                            onClick = {
                                if (!state.running) return@IconActionPill
                                feedback.selection()
                                scope.launch {
                                    val token = state.lastInvitation.ifBlank {
                                        controller.createInvitation().orEmpty()
                                    }
                                    if (token.isNotBlank()) {
                                        val link = buildRemoteP2pPairUrl(token)
                                        val shareMsg = "Join me on LoBBY Direct P2P:\n$link\n\nCode:\n$token"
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
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LobbyTextField(
                            value = inviteInput,
                            onValueChange = { inviteInput = it },
                            label = { Text("Paste invite link or code") },
                            placeholder = { Text("https://… or lobby-pair-v1:…") },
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

        // Route diagnostics report stays visible when user explicitly ran Diagnose.
        state.lastRouteReport?.let { report ->
            LobbySection(title = "Direct route diagnostics", accent = Color(0xFF64B5F6)) {
                LobbyGroupItem(index = 0, count = 1) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (report.error != null) {
                                "No direct route: ${report.error}"
                            } else {
                                "Connected via ${report.selectedAddr} (${report.selectedClass}, ${report.roundsAttempted} round${if (report.roundsAttempted == 1) "" else "s"})"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (report.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        report.attempts.take(6).forEach { attempt ->
                            val statusWord = if (attempt.succeeded) "OK" else (attempt.error ?: "fail")
                            Text(
                                text = "R${attempt.round} · ${attempt.addr} [${attempt.addressClass}] · ${attempt.durationMs} ms · $statusWord",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LobbyOutlinedButton(
                            onClick = { controller.clearRouteReport() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Dismiss report", fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }

        // Everything secondary is tucked inside one collapsed-by-default Advanced section.
        val advancedBadgeCount = state.resumableDownloads.size + state.sharedFiles.size + state.outgoingOffers.size
        LobbySection(title = "Advanced P2P (optional)", accent = Color(0xFFFF9F43)) {
            LobbyGroupItem(
                index = 0,
                count = 1,
                onClick = { showAdvanced = !showAdvanced }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (showAdvanced) "Hide advanced P2P settings" else "Show advanced P2P settings",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = buildString {
                                append("DHT/UPnP · Offers · Resume · Shared · Manifest · Swarm")
                                if (advancedBadgeCount > 0) append(" ($advancedBadgeCount)")
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (showAdvanced) "Hide" else "Show",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        AnimatedVisibility(visible = showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LobbySection(title = "Network discovery", accent = Color(0xFF64B5F6)) {
                    LobbyGroupItem(index = 0, count = 1) {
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

                if (state.outgoingOffers.isNotEmpty()) {
                    LobbySection(title = "Sent offers", accent = MaterialTheme.colorScheme.secondary) {
                        val shown = state.outgoingOffers.take(4)
                        shown.forEachIndexed { index, offer ->
                            LobbyGroupItem(index = index, count = shown.size) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = offer.fileName,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatFileSize(offer.fileSize)} · Peer ${shortId(offer.peerId)}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = when (offer.status) {
                                            "completed" -> "Completed"
                                            "accepted" -> "Accepted"
                                            "declined" -> "Declined"
                                            "cancelled" -> "Cancelled"
                                            else -> "Waiting"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when (offer.status) {
                                            "completed" -> MaterialTheme.colorScheme.primary
                                            "declined", "cancelled" -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.resumableDownloads.isNotEmpty()) {
                    LobbySection(title = "Incomplete P2P downloads (${state.resumableDownloads.size})", accent = Color(0xFFFF9F43)) {
                        LobbyGroupItem(index = 0, count = 1) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LobbyOutlinedButton(
                                    onClick = { showResumables = !showResumables },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (showResumables) "Hide incomplete downloads" else "Manage incomplete downloads", fontSize = 12.sp)
                                }
                                if (showResumables) {
                                    state.resumableDownloads.forEach { item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.fileName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (item.totalBytes > 0L) {
                                                        "${formatFileSize(item.partialBytes)} / ${formatFileSize(item.totalBytes)}"
                                                    } else {
                                                        "${formatFileSize(item.partialBytes)} partial"
                                                    },
                                                    fontSize = 10.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (item.canResumeDirectly) {
                                                    IconActionPill(
                                                        icon = PhosphorIcons.Bold.Play,
                                                        label = "Resume",
                                                        onClick = {
                                                            scope.launch { controller.resumePartialDownload(item) }
                                                        }
                                                    )
                                                }
                                                IconActionPill(
                                                    icon = PhosphorIcons.Bold.Trash,
                                                    label = "Discard",
                                                    destructive = true,
                                                    onClick = { controller.discardPartialDownload(item) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.sharedFiles.isNotEmpty()) {
                    LobbySection(title = "Shared P2P files (${state.sharedFiles.size})", accent = MaterialTheme.colorScheme.primary) {
                        LobbyGroupItem(index = 0, count = 1) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LobbyOutlinedButton(
                                    onClick = { showSharedFiles = !showSharedFiles },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (showSharedFiles) "Hide shared files" else "Manage shared files", fontSize = 12.sp)
                                }
                                if (showSharedFiles) {
                                    state.sharedFiles.forEach { file ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = file.fileName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = formatFileSize(file.fileSize),
                                                    fontSize = 10.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconActionPill(
                                                icon = PhosphorIcons.Bold.Trash,
                                                label = "Unshare",
                                                destructive = true,
                                                onClick = {
                                                    scope.launch { controller.unshareFile(file.rootHashHex) }
                                                }
                                            )
                                        }
                                    }
                                    LobbyOutlinedButton(
                                        onClick = { scope.launch { controller.clearSharedFilesCache() } },
                                        destructive = true,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Unshare all & clear cache", fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                LobbySection(title = "Manual transfer tools", accent = Color(0xFFFF9F43)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LobbyOutlinedButton(
                                onClick = { showManualManifest = !showManualManifest },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (showManualManifest) "Hide manifest paste" else "Download from manifest code", fontSize = 12.sp)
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

                            if (state.trustedPeers.isNotEmpty()) {
                                LobbyOutlinedButton(
                                    onClick = { showSwarmPanel = !showSwarmPanel },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (showSwarmPanel) "Hide swarm download" else "Swarm download (multi-source)", fontSize = 12.sp)
                                }
                                if (showSwarmPanel) {
                                    LobbyTextField(
                                        value = swarmManifestInput,
                                        onValueChange = { swarmManifestInput = it },
                                        label = { Text("Manifest token") },
                                        placeholder = { Text("lobby-file-v1:…") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    state.trustedPeers.forEach { peer ->
                                        val picked = peer.peerId in selectedSwarmPeerIds
                                        SettingsToggle(
                                            title = peer.effectiveName,
                                            subtitle = if (picked) "Included as swarm source" else "Tap to include",
                                            checked = picked,
                                            onCheckedChange = { enable ->
                                                selectedSwarmPeerIds = if (enable) {
                                                    selectedSwarmPeerIds + peer.peerId
                                                } else {
                                                    selectedSwarmPeerIds - peer.peerId
                                                }
                                            },
                                            icon = PhosphorIcons.Bold.Globe,
                                            accent = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    SettingsToggle(
                                        title = "Seed after download",
                                        subtitle = "Allow other paired peers to fetch chunks",
                                        checked = swarmSeedAfter,
                                        onCheckedChange = { swarmSeedAfter = it },
                                        icon = PhosphorIcons.Bold.Lightning,
                                        accent = Color(0xFF64B5F6)
                                    )
                                    LobbyPrimaryButton(
                                        text = "Start swarm download",
                                        icon = PhosphorIcons.Bold.File,
                                        enabled = state.running && state.activeTransfer == null &&
                                            swarmManifestInput.isNotBlank() && selectedSwarmPeerIds.isNotEmpty(),
                                        onClick = {
                                            val token = swarmManifestInput.trim()
                                            val sources = selectedSwarmPeerIds.toList()
                                            scope.launch {
                                                controller.downloadFromSwarm(token, sources, swarmSeedAfter)
                                                swarmManifestInput = ""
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
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val fg = if (destructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = Modifier.lobbyPressable(shape = CircleShape, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1
            )
        }
    }
}

private fun shortId(peerId: String): String =
    if (peerId.length <= 12) peerId else "${peerId.take(6)}…${peerId.takeLast(4)}"
