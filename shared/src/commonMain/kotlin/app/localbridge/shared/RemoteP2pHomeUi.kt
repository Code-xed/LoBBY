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
import androidx.compose.foundation.text.selection.SelectionContainer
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
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Globe
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Power
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.WifiHigh
import kotlinx.coroutines.launch

/** One mutually paired Ed25519 peer shown in the Home Direct P2P panel. */
data class RemoteP2pPeerUi(
    val peerId: String,
    val pairedAtUnixSecs: Long = 0L,
    val lastStatus: String = ""
)

/** Snapshot of the experimental direct P2P node shown on Home. */
data class RemoteP2pUiState(
    val running: Boolean = false,
    val busy: Boolean = false,
    val peerId: String = "",
    val listenAddrs: List<String> = emptyList(),
    val trustedPeers: List<RemoteP2pPeerUi> = emptyList(),
    val lastInvitation: String = "",
    val lastManifest: String = "",
    val status: String = "Direct P2P offline · Tap Start node",
    val lastError: String? = null
)

/**
 * Platform-neutral controller powering the Home Direct P2P mode.
 * Default / F-Droid / iOS builds bind [UnavailableRemoteP2pHomeController].
 */
interface RemoteP2pHomeController {
    val available: Boolean
    val state: RemoteP2pUiState

    suspend fun toggleNode()
    suspend fun createInvitation()
    suspend fun acceptInvitation(token: String)
    suspend fun pingPeer(peerId: String, directAddrs: List<String>)
    suspend fun revokePeer(peerId: String)
    suspend fun downloadFromManifest(token: String, peerId: String, directAddrs: List<String>)
    fun release()
}

/** No-op controller used whenever `-Plobby.experimental.remoteP2p=true` is not enabled. */
object UnavailableRemoteP2pHomeController : RemoteP2pHomeController {
    override val available: Boolean = false
    override val state: RemoteP2pUiState = RemoteP2pUiState()
    override suspend fun toggleNode() = Unit
    override suspend fun createInvitation() = Unit
    override suspend fun acceptInvitation(token: String) = Unit
    override suspend fun pingPeer(peerId: String, directAddrs: List<String>) = Unit
    override suspend fun revokePeer(peerId: String) = Unit
    override suspend fun downloadFromManifest(
        token: String,
        peerId: String,
        directAddrs: List<String>
    ) = Unit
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
 * Interactive Direct P2P panel rendered inside Home when the user selects
 * [DiscoveryTransportMode.REMOTE_P2P]. All security and no-relay enforcement
 * stay in the Rust core.
 */
@Composable
fun RemoteP2pHomePanel(
    controller: RemoteP2pHomeController,
    onPickFileToShare: () -> Unit,
    onCopyText: (label: String, value: String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!controller.available) return

    val state = controller.state
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current

    var inviteInput by remember { mutableStateOf("") }
    var targetPeerInput by remember { mutableStateOf("") }
    var directAddrInput by remember { mutableStateOf("") }
    var manifestInput by remember { mutableStateOf("") }

    val parsedAddrs: List<String> = directAddrInput
        .split(',', ' ', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LobbySection(title = "Direct P2P node", accent = MaterialTheme.colorScheme.primary) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = state.status,
                        color = if (state.lastError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Direct QUIC only · Ed25519 trust gate · No relay fallback",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp
                    )
                    LobbyPrimaryButton(
                        text = if (state.running) "Stop P2P node" else "Start P2P node",
                        icon = PhosphorIcons.Bold.Power,
                        loading = state.busy,
                        enabled = !state.busy,
                        onClick = {
                            feedback.playHaptic(HapticEvent.MEDIUM)
                            scope.launch { controller.toggleNode() }
                        }
                    )
                    if (state.peerId.isNotBlank()) {
                        CopyableTokenBox(
                            title = "Your Peer ID",
                            value = state.peerId,
                            onCopy = { onCopyText("Peer ID", state.peerId) }
                        )
                    }
                    if (state.listenAddrs.isNotEmpty()) {
                        val joined = state.listenAddrs.joinToString("\n")
                        CopyableTokenBox(
                            title = "Direct listen addresses",
                            value = joined,
                            onCopy = { onCopyText("Direct addresses", joined) }
                        )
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
                    LobbyOutlinedButton(
                        onClick = {
                            feedback.selection()
                            scope.launch { controller.createInvitation() }
                        },
                        enabled = state.running && !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(PhosphorIcons.Bold.ShieldCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create single-use invitation")
                    }
                    if (state.lastInvitation.isNotBlank()) {
                        CopyableTokenBox(
                            title = "Invitation token (expires in 10 min)",
                            value = state.lastInvitation,
                            onCopy = { onCopyText("Invitation token", state.lastInvitation) }
                        )
                    }
                    LobbyTextField(
                        value = inviteInput,
                        onValueChange = { inviteInput = it },
                        label = { Text("Paste invitation token") },
                        placeholder = { Text("lobby-pair-v1:…") },
                        singleLine = false,
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LobbyPrimaryButton(
                        text = "Accept & trust peer",
                        icon = PhosphorIcons.Bold.ShieldCheck,
                        enabled = state.running && !state.busy && inviteInput.isNotBlank(),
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

        LobbySection(
            title = "Trusted peers (${state.trustedPeers.size})",
            accent = Color(0xFF25C7B2)
        ) {
            if (state.trustedPeers.isEmpty()) {
                LobbyGroupItem(index = 0, count = 1) {
                    Text(
                        text = "No paired remote peers yet. Exchange an invitation token above.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                state.trustedPeers.forEachIndexed { index, peer ->
                    LobbyGroupItem(index = index, count = state.trustedPeers.size) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = peer.peerId,
                                fontSize = 11.sp,
                                fontFamily = JetBrainsMonoFamily(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (peer.lastStatus.isNotBlank()) {
                                Text(
                                    text = peer.lastStatus,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LobbyOutlinedButton(
                                    onClick = {
                                        targetPeerInput = peer.peerId
                                        feedback.selection()
                                        scope.launch {
                                            controller.pingPeer(peer.peerId, parsedAddrs)
                                        }
                                    },
                                    enabled = state.running && !state.busy && parsedAddrs.isNotEmpty(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(PhosphorIcons.Bold.Lightning, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ping", fontSize = 12.sp)
                                }
                                LobbyOutlinedButton(
                                    onClick = {
                                        feedback.selection()
                                        scope.launch { controller.revokePeer(peer.peerId) }
                                    },
                                    destructive = true,
                                    enabled = state.running && !state.busy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(PhosphorIcons.Bold.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Revoke", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        LobbySection(title = "Direct file transfer", accent = Color(0xFFFF9F43)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LobbyOutlinedButton(
                        onClick = {
                            feedback.selection()
                            onPickFileToShare()
                        },
                        enabled = state.running && !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(PhosphorIcons.Bold.File, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick & share a file")
                    }
                    if (state.lastManifest.isNotBlank()) {
                        CopyableTokenBox(
                            title = "Signed manifest token",
                            value = state.lastManifest,
                            onCopy = { onCopyText("File manifest", state.lastManifest) }
                        )
                    }
                    LobbyTextField(
                        value = targetPeerInput,
                        onValueChange = { targetPeerInput = it },
                        label = { Text("Sender Peer ID") },
                        placeholder = { Text("Select a trusted peer or paste ID") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    LobbyTextField(
                        value = directAddrInput,
                        onValueChange = { directAddrInput = it },
                        label = { Text("Peer direct IP:port") },
                        placeholder = { Text("e.g. 192.168.1.42:49152") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    LobbyTextField(
                        value = manifestInput,
                        onValueChange = { manifestInput = it },
                        label = { Text("Manifest token to download") },
                        placeholder = { Text("lobby-file-v1:…") },
                        singleLine = false,
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LobbyPrimaryButton(
                        text = "Download & verify file",
                        icon = PhosphorIcons.Bold.File,
                        enabled = state.running && !state.busy &&
                            targetPeerInput.isNotBlank() &&
                            parsedAddrs.isNotEmpty() &&
                            manifestInput.isNotBlank(),
                        onClick = {
                            feedback.playHaptic(HapticEvent.MEDIUM)
                            scope.launch {
                                controller.downloadFromManifest(
                                    token = manifestInput.trim(),
                                    peerId = targetPeerInput.trim(),
                                    directAddrs = parsedAddrs
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CopyableTokenBox(
    title: String,
    value: String,
    onCopy: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.lobbyPressable(shape = CircleShape, onClick = onCopy)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            PhosphorIcons.Bold.Copy,
                            contentDescription = "Copy",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Copy",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            SelectionContainer {
                Text(
                    text = value,
                    fontSize = 10.5.sp,
                    fontFamily = JetBrainsMonoFamily(),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
