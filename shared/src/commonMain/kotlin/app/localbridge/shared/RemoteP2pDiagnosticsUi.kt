package app.localbridge.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.Lightning
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * Additive diagnostics panel for the opt-in direct P2P transport. Renders
 * nothing when the provider is unavailable, which keeps default screenshots
 * and layouts unchanged.
 */
@Composable
fun RemoteP2pDiagnosticsPanel(
    provider: RemoteP2pDiagnosticsProvider,
    onCopyLogs: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (!provider.available) return

    val feedback = LocalFeedback.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<String?>(null) }
    var steps by remember { mutableStateOf<List<String>>(emptyList()) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Test two local nodes on 127.0.0.1: mutual trust, a direct QUIC path, " +
                "an authenticated ping, and a clean close. No discovery, relay, or external network is used.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp
        )
        LobbyPrimaryButton(
            text = if (running) "Running direct P2P test…" else "Run direct P2P loopback test",
            icon = PhosphorIcons.Bold.Lightning,
            loading = running,
            enabled = !running,
            onClick = {
                if (running) return@LobbyPrimaryButton
                feedback.playHaptic(HapticEvent.MEDIUM)
                running = true
                copied = false
                summary = null
                steps = emptyList()
                scope.launch {
                    val streamed = mutableListOf<String>()
                    var finished = false
                    val result = try {
                        provider.runDirectLoopbackSelfTest { step ->
                            scope.launch {
                                if (!finished) {
                                    streamed += step
                                    steps = streamed.toList()
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        RemoteP2pSelfTestResult(
                            success = false,
                            summary = failure.message ?: "Direct P2P loopback test failed",
                            steps = streamed.toList()
                        )
                    } finally {
                        finished = true
                        running = false
                    }
                    if (result.steps.isNotEmpty()) {
                        steps = result.steps
                    } else if (streamed.isNotEmpty()) {
                        steps = streamed.toList()
                    }
                    summary = result.summary
                }
            }
        )
        summary?.let { text ->
            val isFailure = text.contains("failed", ignoreCase = true) ||
                steps.any { it.startsWith("✗") }
            Text(
                text = text,
                color = if (isFailure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                fontSize = 12.sp
            )
        }
        if (steps.isNotEmpty()) {
            OutlinedButton(
                onClick = {
                    feedback.selection()
                    onCopyLogs(steps.joinToString("\n"))
                    copied = true
                },
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape
            ) {
                Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "Logs copied to clipboard" else "Copy logs")
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        steps.forEach { step ->
                            val stepColor = when {
                                step.contains("✗") -> MaterialTheme.colorScheme.error
                                step.contains("✓") -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Text(
                                step,
                                fontSize = 11.sp,
                                fontFamily = JetBrainsMonoFamily(),
                                color = stepColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RemoteP2pDiagnosticsSection(
    provider: RemoteP2pDiagnosticsProvider,
    onCopyLogs: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (!provider.available) return

    LobbySection(
        title = "Direct P2P diagnostics (experimental)",
        accent = Color(0xFF64B5F6),
        modifier = modifier
    ) {
        LobbyGroupItem(index = 0, count = 1) {
            Column(Modifier.padding(16.dp)) {
                RemoteP2pDiagnosticsPanel(
                    provider = provider,
                    onCopyLogs = onCopyLogs
                )
            }
        }
    }
}
