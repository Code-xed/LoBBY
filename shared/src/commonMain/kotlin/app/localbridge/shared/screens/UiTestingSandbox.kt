package app.localbridge.shared.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.LoopbackSelfTestSection
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.SendPhase
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.FilePreviewStack
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyExpressiveShape
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.receive.IncomingSheet
import app.localbridge.shared.receive.IncomingTransferCard
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Bell
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Flask
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.Lock
import com.adamglin.phosphoricons.bold.Play
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Sparkle
import kotlinx.coroutines.delay

/**
 * Debug-only interactive UI/UX testing lab for simulating real transfer states,
 * progress bar styles, incoming approval sheets, device badges, and feedback events.
 */
@Composable
fun UiTestingSandboxPage(
    activeProgressStyle: ProgressBarStyle,
    onBack: () -> Unit,
    onTriggerTestNotification: (String) -> Unit = {},
    onLaunchOnboarding: () -> Unit = {},
    lifecycleRunning: Boolean = false,
    lifecycleCopied: Boolean = false,
    lifecycleSteps: List<String> = emptyList(),
    onRunLifecycle: () -> Unit = {},
    onCopyLifecycleLogs: () -> Unit = {}
) {
    val feedback = LocalFeedback.current

    // Outgoing transfer simulator state
    var outProgress by remember { mutableFloatStateOf(0.42f) }
    var outRunning by remember { mutableStateOf(false) }
    var outPhase by remember { mutableStateOf(SendPhase.SENDING) }
    var outStyle by remember(activeProgressStyle) { mutableStateOf(activeProgressStyle) }

    // Incoming transfer simulator state
    var inProgress by remember { mutableFloatStateOf(0.35f) }
    var inRunning by remember { mutableStateOf(false) }
    var inTrusted by remember { mutableStateOf(true) }
    var inMultiFile by remember { mutableStateOf(true) }
    var showIncomingSheet by remember { mutableStateOf(false) }
    var inStatusText by remember { mutableStateOf("receiving") }

    // Modal testers
    var showSampleSheet by remember { mutableStateOf(false) }
    var showSampleDialog by remember { mutableStateOf(false) }
    var showPairingDialog by remember { mutableStateOf(false) }
    var notifPreviewMode by remember { mutableStateOf("multi") }

    LaunchedEffect(outRunning) {
        if (!outRunning) return@LaunchedEffect
        outPhase = SendPhase.SENDING
        while (outRunning && outProgress < 1f) {
            delay(60L)
            outProgress = (outProgress + 0.015f).coerceAtMost(1f)
            if (outProgress >= 1f) {
                outRunning = false
                outPhase = SendPhase.COMPLETED
                feedback.playHaptic(HapticEvent.SUCCESS, preview = true)
            }
        }
    }

    LaunchedEffect(inRunning) {
        if (!inRunning) return@LaunchedEffect
        inStatusText = "receiving"
        while (inRunning && inProgress < 1f) {
            delay(60L)
            inProgress = (inProgress + 0.014f).coerceAtMost(1f)
            if (inProgress >= 1f) {
                inRunning = false
                inStatusText = "completed"
                feedback.playHaptic(HapticEvent.SUCCESS, preview = true)
                feedback.playSound(SoundEvent.TRANSFER_COMPLETE, preview = true)
            }
        }
    }

    val simOutgoingFiles = remember {
        listOf(
            QueuedSendFileUi("vacation-sunset.jpg", 4_820_000L, "image/jpeg"),
            QueuedSendFileUi("ambient-mix.flac", 38_400_000L, "audio/flac"),
            QueuedSendFileUi("project-bundle.zip", 112_000_000L, "application/zip")
        )
    }

    val simIncomingFiles = remember(inMultiFile) {
        if (inMultiFile) {
            listOf(
                TransferFileInfo("IMG_4821.jpg", 6_400_000L, "image/jpeg"),
                TransferFileInfo("demo-reel.mp4", 48_000_000L, "video/mp4"),
                TransferFileInfo("notes.pdf", 2_100_000L, "application/pdf"),
                TransferFileInfo("ambient-mix.flac", 38_400_000L, "audio/flac"),
                TransferFileInfo("backup-assets.zip", 64_000_000L, "application/zip")
            )
        } else {
            listOf(TransferFileInfo("release-build.apk", 32_500_000L, "application/vnd.android.package-archive"))
        }
    }
    val simIncomingTotal = remember(simIncomingFiles) { simIncomingFiles.sumOf { it.size } }
    val simIncomingReceived = (simIncomingTotal * inProgress).toLong()
    val simPerFileBytes = remember(simIncomingFiles, inProgress) {
        simIncomingFiles.mapIndexed { idx, f ->
            val slice = ((inProgress * simIncomingFiles.size) - idx).coerceIn(0f, 1f)
            (f.size * slice).toLong()
        }
    }

    SettingsCategoryPage(
        title = "UI Testing Lab",
        subtitle = "Simulate transfers, sheets & feedback",
        eyebrow = "DEBUG SANDBOX",
        icon = PhosphorIcons.Bold.Flask,
        accent = Color(0xFFEAB308),
        tileShape = LobbyExpressiveShape.SOFT_BURST,
        onBack = onBack
    ) {
        // 0. Full send/receive lifecycle diagnostic
        LoopbackSelfTestSection(
            loopbackRunning = lifecycleRunning,
            loopbackCopied = lifecycleCopied,
            loopbackSteps = lifecycleSteps,
            onRunLoopback = onRunLifecycle,
            onCopyLoopbackLogs = onCopyLifecycleLogs,
            title = "Full send/receive lifecycle",
            description = "Runs a real isolated receiver on 127.0.0.1: pairing, embedded image preview, notification, approval, encrypted transfer, completion state, history, decline, cancel, and benchmark. Temporary files and test history are cleaned up.",
            runLabel = "Run full lifecycle test",
            runningLabel = "Running full lifecycle test…",
            accent = Color(0xFF22C55E)
        )

        // 1. Incoming Transfer & Progress Bar Simulator
        LobbySection(title = "Incoming transfer & progress bar", accent = Color(0xFF25C7B2)) {
            LobbyGroupItem(index = 0, count = 2) {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IncomingTransferCard(
                        request = IncomingTransferInfo(
                            id = "debug-sim-card",
                            senderName = "LoBBY-Pixel-9",
                            files = simIncomingFiles,
                            totalBytes = simIncomingTotal,
                            receivedBytes = simIncomingReceived,
                            speedBytesPerSecond = if (inRunning) 68_400_000.0 else 0.0,
                            etaSeconds = if (inRunning && inProgress < 1f) ((1f - inProgress) * 12f).toLong().coerceAtLeast(1L) else null,
                            status = inStatusText,
                            fileReceivedBytes = simPerFileBytes
                        ),
                        progressBarStyle = outStyle,
                        onDecideTransfer = { _, accept ->
                            if (accept) {
                                inProgress = 0f
                                inRunning = true
                            } else {
                                inRunning = false
                                inProgress = 0f
                                inStatusText = "declined"
                            }
                        },
                        onPreviewFile = { feedback.playHaptic(HapticEvent.LIGHT, preview = true) },
                        onShareFile = { feedback.playHaptic(HapticEvent.SELECTION, preview = true) },
                        onDeleteFile = { feedback.playHaptic(HapticEvent.WARNING, preview = true) }
                    )

                    Slider(
                        value = inProgress,
                        onValueChange = {
                            inRunning = false
                            inProgress = it
                            inStatusText = if (it >= 1f) "completed" else "receiving"
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LobbyPrimaryButton(
                            text = if (inRunning) "Pause" else "Simulate Rx",
                            icon = PhosphorIcons.Bold.Play,
                            onClick = {
                                if (inProgress >= 1f) inProgress = 0f
                                inRunning = !inRunning
                            },
                            modifier = Modifier.weight(1f)
                        )
                        LobbyOutlinedButton(
                            onClick = {
                                inRunning = false
                                inProgress = 0f
                                inStatusText = "pending"
                                showIncomingSheet = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Open Sheet")
                        }
                    }
                }
            }
            LobbyGroupItem(index = 1, count = 2) {
                Column {
                    SettingsToggle(
                        title = "Multi-file incoming payload",
                        subtitle = "Switches between 3 mixed files and 1 APK",
                        icon = PhosphorIcons.Bold.Sparkle,
                        accent = Color(0xFF25C7B2),
                        checked = inMultiFile,
                        onCheckedChange = { inMultiFile = it }
                    )
                    SettingsToggle(
                        title = "Trusted sender badge",
                        subtitle = "Shows paired shield & trusted status in sheet",
                        icon = PhosphorIcons.Bold.ShieldCheck,
                        accent = Color(0xFF25C7B2),
                        checked = inTrusted,
                        onCheckedChange = { inTrusted = it }
                    )
                }
            }
        }

        // 2. Outgoing Transfer & Progress Bar Styles Simulator
        LobbySection(title = "Outgoing transfer & progress styles", accent = MaterialTheme.colorScheme.primary) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DeviceAvatarV2(
                            name = "MacBook-Pro",
                            trusted = true,
                            platform = DevicePlatform.MACOS,
                            size = 52.dp,
                            state = when (outPhase) {
                                SendPhase.PREPARING, SendPhase.CONNECTING, SendPhase.PAIRING -> AvatarState.Connecting
                                SendPhase.AWAITING_ACCEPTANCE -> AvatarState.Waiting
                                SendPhase.SENDING, SendPhase.FINALIZING -> AvatarState.Transferring(outProgress)
                                SendPhase.COMPLETED -> AvatarState.Done
                                SendPhase.FAILED, SendPhase.DECLINED, SendPhase.CANCELLED -> AvatarState.Error
                            }
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${outPhase.label} · ${(outProgress * 100).toInt()}%", fontWeight = FontWeight.Bold)
                            Text("Style: ${outStyle.title} · 84.2 MB/s · ETA 2s", fontFamily = JetBrainsMonoFamily(), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilePreviewStack(files = simOutgoingFiles)
                    }

                    ExpressiveProgressBar(
                        progress = outProgress,
                        style = outStyle,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Slider(
                        value = outProgress,
                        onValueChange = {
                            outRunning = false
                            outProgress = it
                            outPhase = if (it >= 1f) SendPhase.COMPLETED else SendPhase.SENDING
                        }
                    )

                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ProgressBarStyle.values().forEach { style ->
                            LobbyFilterChip(
                                selected = outStyle == style,
                                onClick = { outStyle = style },
                                label = style.title
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SendPhase.values().forEach { phase ->
                            LobbyFilterChip(
                                selected = outPhase == phase,
                                onClick = {
                                    outRunning = false
                                    outPhase = phase
                                    if (phase == SendPhase.COMPLETED) outProgress = 1f
                                },
                                label = phase.label
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LobbyPrimaryButton(
                            text = if (outRunning) "Pause" else "Simulate Tx",
                            icon = PhosphorIcons.Bold.Play,
                            onClick = {
                                if (outProgress >= 1f) outProgress = 0f
                                outRunning = !outRunning
                            },
                            modifier = Modifier.weight(1f)
                        )
                        LobbyOutlinedButton(
                            onClick = {
                                outRunning = false
                                outProgress = 0f
                                outPhase = SendPhase.PREPARING
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset")
                        }
                    }
                }
            }
        }

        // 3. Device Platforms & Avatar States Gallery
        LobbySection(title = "Device platform badges & avatar states", accent = Color(0xFF7C8CFF)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Platforms", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        DevicePlatform.values().forEach { plat ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                DeviceAvatarV2(
                                    name = "LoBBY-${plat.label}",
                                    trusted = plat == DevicePlatform.ANDROID || plat == DevicePlatform.LINUX,
                                    platform = plat,
                                    size = 50.dp
                                )
                                Text(plat.label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text("Avatar States", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        listOf(
                            "Idle" to AvatarState.Idle,
                            "Selected" to AvatarState.Selected,
                            "Connect" to AvatarState.Connecting,
                            "Wait" to AvatarState.Waiting,
                            "65%" to AvatarState.Transferring(0.65f),
                            "Done" to AvatarState.Done,
                            "Error" to AvatarState.Error
                        ).forEach { (label, st) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                DeviceAvatarV2(
                                    name = "Peer-$label",
                                    trusted = true,
                                    platform = DevicePlatform.IOS,
                                    size = 50.dp,
                                    state = st
                                )
                                Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text("Revamped Sigils & Avatar Presets", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ProfileAvatarPreset.values().forEachIndexed { idx, preset ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                DeviceAvatarV2(
                                    name = "Node-${idx + 1}-${preset.label}",
                                    trusted = idx % 2 == 0,
                                    platform = DevicePlatform.ANDROID,
                                    size = 50.dp,
                                    avatarId = preset.id
                                )
                                Text(preset.label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // 4. Incoming Notification Preview (Silent Popup)
        LobbySection(title = "Incoming transfer notification preview", accent = Color(0xFF9C6BFF)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("single" to "Single File", "multi" to "Multi-File", "media" to "Media Preview").forEach { (id, label) ->
                            LobbyFilterChip(
                                selected = notifPreviewMode == id,
                                onClick = { notifPreviewMode = id },
                                label = label
                            )
                        }
                    }

                    // Live Android heads-up notification card mockup
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = PhosphorIcons.Bold.Bell,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    "LoBBY · Silent Popup · now",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        when (notifPreviewMode) {
                                            "media" -> "LoBBY transfer complete"
                                            else -> "Incoming LoBBY transfer"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        when (notifPreviewMode) {
                                            "single" -> "Pixel 9: release-build.apk · 32.5 MB"
                                            "media" -> "Received vacation-sunset.jpg (preview)"
                                            else -> "Pixel 9: 3 file(s) · 56.5 MB"
                                        },
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (notifPreviewMode == "media") PhosphorIcons.Bold.Image else PhosphorIcons.Bold.File,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            if (notifPreviewMode == "multi") {
                                Text(
                                    "• IMG_4821.jpg · 6.4 MB\n• demo-reel.mp4 · 48.0 MB\n• notes.pdf · 2.1 MB",
                                    fontSize = 11.sp,
                                    fontFamily = JetBrainsMonoFamily(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    LobbyPrimaryButton(
                        text = "Send Real Silent Notification",
                        icon = PhosphorIcons.Bold.Bell,
                        onClick = {
                            feedback.selection()
                            onTriggerTestNotification(notifPreviewMode)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 4. Haptics, Sounds & Modal Surface Tester
        LobbySection(title = "Feedback, sheets & dialogs", accent = Color(0xFFFF6B6B)) {
            LobbyGroupItem(index = 0, count = 1) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Haptics (preview)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HapticEvent.values().forEach { ev ->
                            LobbyFilterChip(
                                selected = false,
                                onClick = { feedback.playHaptic(ev, preview = true) },
                                label = ev.name
                            )
                        }
                    }
                    Text("Sounds (preview)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SoundEvent.values().forEach { ev ->
                            LobbyFilterChip(
                                selected = false,
                                onClick = { feedback.playSound(ev, preview = true) },
                                label = ev.name
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LobbyOutlinedButton(onClick = { showSampleSheet = true }, modifier = Modifier.weight(1f)) {
                            Text("Test Sheet")
                        }
                        LobbyOutlinedButton(onClick = { showSampleDialog = true }, modifier = Modifier.weight(1f)) {
                            Text("Test Dialog")
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LobbyOutlinedButton(onClick = { showPairingDialog = true }, modifier = Modifier.weight(1f)) {
                            Text("Pairing Dialog")
                        }
                        LobbyOutlinedButton(onClick = onLaunchOnboarding, modifier = Modifier.weight(1f)) {
                            Text("Onboarding")
                        }
                    }
                }
            }
        }
    }

    if (showIncomingSheet) {
        IncomingSheet(
            request = IncomingTransferInfo(
                id = "debug-sim-rx",
                senderName = "LoBBY-Pixel-9",
                files = simIncomingFiles,
                totalBytes = simIncomingTotal,
                receivedBytes = 0L,
                speedBytesPerSecond = 0.0,
                etaSeconds = null,
                status = "pending",
                fileReceivedBytes = List(simIncomingFiles.size) { 0L }
            ),
            senderTrusted = inTrusted,
            onAccept = {
                showIncomingSheet = false
                inProgress = 0f
                inRunning = true
            },
            onDecline = {
                showIncomingSheet = false
                inRunning = false
                inProgress = 0f
                inStatusText = "declined"
            },
            onDismiss = { showIncomingSheet = false }
        )
    }

    if (showSampleSheet) {
        LobbySheet(onDismissRequest = { showSampleSheet = false }) {
            SheetHeader(
                title = "Sample Modal Sheet",
                icon = PhosphorIcons.Bold.Flask,
                subtitle = "Tests active theme glass blur, specular border, and scrim."
            )
            LobbyPrimaryButton(text = "Close", onClick = { showSampleSheet = false }, modifier = Modifier.fillMaxWidth())
        }
    }

    if (showSampleDialog) {
        LobbyDialog(
            onDismissRequest = { showSampleDialog = false },
            title = { Text("Sample Theme Dialog") },
            text = { Text("Verify dialog corner radius, scrim alpha, and button contrast across themes.") },
            confirmButton = {
                LobbyPrimaryButton(text = "Looks good", onClick = { showSampleDialog = false })
            },
            dismissButton = {
                LobbyOutlinedButton(onClick = { showSampleDialog = false }) { Text("Close") }
            }
        )
    }

    if (showPairingDialog) {
        LobbyDialog(
            onDismissRequest = { showPairingDialog = false },
            title = { Text("Pair with LoBBY-Pixel-9") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Confirm the 6-digit verification code matches on both devices:")
                    Text(
                        "482 917",
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = JetBrainsMonoFamily(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                LobbyPrimaryButton(text = "Trust Peer", icon = PhosphorIcons.Bold.Lock, onClick = { showPairingDialog = false })
            },
            dismissButton = {
                LobbyOutlinedButton(onClick = { showPairingDialog = false }) { Text("Cancel") }
            }
        )
    }
}
