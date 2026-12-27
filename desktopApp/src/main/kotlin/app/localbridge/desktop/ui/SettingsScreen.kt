package app.localbridge.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.core.DesktopPlatform
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.RemoteP2pDiagnosticsPanel
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.components.AppearanceSummaryRow
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.components.PalettePickerRow
import app.localbridge.shared.components.PaletteSwatchTile
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.components.ThemeModePickerRow
import app.localbridge.shared.components.ThemePickerRow
import app.localbridge.shared.components.ThemePreviewTile
import app.localbridge.shared.components.paletteSwatchColors
import app.localbridge.shared.design.LobbyPaletteCollections
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.withPalette
import app.localbridge.shared.updater.AppUpdaterController
import app.localbridge.shared.updater.AppUpdaterPlatform
import app.localbridge.shared.updater.UpdateChannelPickerDialog
import app.localbridge.shared.updater.updateChannelDescription
import app.localbridge.shared.updater.updateChannelLabel
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.File as FileIcon
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Tray
import java.io.File
import java.net.URI
import java.util.Locale
import javax.swing.JFileChooser

@Composable
internal fun SettingsScreen(
    controller: DesktopController,
    updaterController: AppUpdaterController? = null
) {
    var name by remember(controller.settings.deviceName) { mutableStateOf(controller.settings.deviceName) }
    var folder by remember(controller.settings.downloadDir) { mutableStateOf(controller.settings.downloadDir) }
    var trusted by remember(controller.settings.autoAcceptTrusted) { mutableStateOf(controller.settings.autoAcceptTrusted) }
    var acceptAll by remember(controller.settings.autoAcceptAll) { mutableStateOf(controller.settings.autoAcceptAll) }
    var avatarId by remember(controller.settings.avatarId) { mutableStateOf(controller.settings.avatarId) }
    var avatarColorId by remember(controller.settings.avatarColorId) { mutableStateOf(controller.settings.avatarColorId) }
    var autoOff by remember(controller.settings.autoOffMinutes) { mutableStateOf(controller.settings.autoOffMinutes) }
    var transferProfile by remember(controller.settings.transferProfile) { mutableStateOf(controller.settings.transferProfile) }
    var customFiles by remember(controller.settings.customMaxParallelFiles) { mutableStateOf(controller.settings.customMaxParallelFiles.toString()) }
    var customPerFile by remember(controller.settings.customConnectionsPerFile) { mutableStateOf(controller.settings.customConnectionsPerFile.toString()) }
    var customConnections by remember(controller.settings.customMaxConnections) { mutableStateOf(controller.settings.customMaxConnections.toString()) }
    var customChunk by remember(controller.settings.customChunkSizeMiB) { mutableStateOf(controller.settings.customChunkSizeMiB.toString()) }
    var customBuffer by remember(controller.settings.customBufferKiB) { mutableStateOf(controller.settings.customBufferKiB.toString()) }
    var automaticBenchmark by remember(controller.settings.automaticBenchmark) { mutableStateOf(controller.settings.automaticBenchmark) }
    var webdavEnabled by remember(controller.settings.webdavEnabled) { mutableStateOf(controller.settings.webdavEnabled) }
    var webdavDir by remember(controller.settings.webdavDir) { mutableStateOf(controller.settings.webdavDir) }
    var webdavAuth by remember(controller.settings.webdavRequireAuth) { mutableStateOf(controller.settings.webdavRequireAuth) }
    var webdavUser by remember(controller.settings.webdavUser) { mutableStateOf(controller.settings.webdavUser) }
    var webdavPassword by remember(controller.settings.webdavPassword) { mutableStateOf(controller.settings.webdavPassword) }
    var webdavHttps by remember(controller.settings.webdavHttps) { mutableStateOf(controller.settings.webdavHttps) }
    var keystorePath by remember(controller.settings.webdavKeystorePath) { mutableStateOf(controller.settings.webdavKeystorePath) }
    var keystorePassword by remember(controller.settings.webdavKeystorePassword) { mutableStateOf(controller.settings.webdavKeystorePassword) }
    var themeMode by remember(controller.settings.themeMode) { mutableStateOf(controller.settings.themeMode) }
    var themeId by remember(controller.settings.themeId) { mutableStateOf(controller.settings.themeId) }
    var paletteId by remember(controller.settings.paletteId) { mutableStateOf(controller.settings.paletteId) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showPalettePicker by remember { mutableStateOf(false) }
    var showThemeModePicker by remember { mutableStateOf(false) }
    var renamingPeer by remember { mutableStateOf<TrustedPeerInfo?>(null) }
    var renameValue by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(
            title = "Settings",
            subtitle = "Receiver identity, destination folder and trust policy"
        )
        SettingsCard("My profile") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeviceAvatarV2(
                    name = name,
                    trusted = false,
                    size = 64.dp,
                    avatarId = avatarId,
                    avatarColorId = avatarColorId
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = name.removePrefix("LoBBY-"),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Name and avatar are advertised over mDNS and carried through pairing.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LobbyTextField(
                value = name,
                onValueChange = { name = it.take(80) },
                label = { Text("Device name") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Text("Avatar", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            ProfileAvatarPreset.values().toList().chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { preset ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { avatarId = preset.id }
                                .padding(vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .border(
                                        width = 2.dp,
                                        color = if (avatarId == preset.id) MaterialTheme.colorScheme.primary
                                        else Color.Transparent,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(3.dp)
                            ) {
                                DeviceAvatarV2(
                                    name = name,
                                    trusted = false,
                                    size = 44.dp,
                                    avatarId = preset.id,
                                    avatarColorId = avatarColorId
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = preset.label,
                                fontSize = 10.sp,
                                color = if (avatarId == preset.id) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Avatar colour", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            ProfileAvatarColorPreset.values().toList().chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { preset ->
                        LobbyFilterChip(
                            selected = avatarColorId == preset.id,
                            onClick = { avatarColorId = preset.id },
                            label = preset.label,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        SettingsCard("This device") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Receiver",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (controller.receiverRunning) "on :${controller.serverPort}" else "offline",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (controller.receiverRunning) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (controller.receiverRunning) {
                    LobbyOutlinedButton(onClick = controller::stopReceiver) {
                        Text("Stop receiving", fontSize = 12.sp)
                    }
                } else {
                    LobbyPrimaryButton(
                        text = "Start receiving",
                        onClick = controller::startReceiver,
                        compact = true
                    )
                }
            }
            if (controller.serverUrl != null && controller.settings.webdavEnabled) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = controller.serverUrl.orEmpty(),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "Fingerprint ${controller.identity().deviceId}",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text("Turn off after inactivity", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 5, 15, 30, 60).forEach { minutes ->
                    LobbyFilterChip(
                        selected = autoOff == minutes,
                        onClick = { autoOff = minutes },
                        label = if (minutes == 0) "Off" else "${minutes}m",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                text = "Any native, browser or WebDAV request resets the timer. Active transfers postpone shutdown.",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 14.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (controller.autoOffDeferred) {
                Text(
                    text = "Auto-off paused: a transfer or upload is still active.",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        SettingsCard("Download folder") {
            Text(
                text = folder,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            LobbyOutlinedButton(
                onClick = {
                    val chooser = JFileChooser(File(folder).takeIf { it.isDirectory }).apply {
                        dialogTitle = "Choose the LoBBY download folder"
                        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                        isAcceptAllFileFilterUsed = false
                    }
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        folder = chooser.selectedFile.absolutePath
                    }
                }
            ) {
                Icon(PhosphorIcons.Bold.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(7.dp))
                Text("Choose folder", fontSize = 12.sp)
            }
        }
        SettingsCard("Browser & WebDAV") {
            SettingsToggle(
                title = "Enable browser access",
                subtitle = "Browse, download, upload and delete files from any browser or WebDAV client on this network.",
                checked = webdavEnabled,
                onCheckedChange = { webdavEnabled = it }
            )
            if (webdavEnabled) {
                Spacer(Modifier.height(12.dp))
                Text("Shared folder", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = webdavDir,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                LobbyOutlinedButton(
                    onClick = {
                        val chooser = JFileChooser(File(webdavDir).takeIf { it.isDirectory }).apply {
                            dialogTitle = "Choose the folder shared over WebDAV"
                            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                            isAcceptAllFileFilterUsed = false
                        }
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            webdavDir = chooser.selectedFile.absolutePath
                        }
                    }
                ) {
                    Icon(PhosphorIcons.Bold.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Choose folder", fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SettingsToggle(
                    title = "Require a username and password",
                    subtitle = "Basic authentication for browser and WebDAV clients.",
                    checked = webdavAuth,
                    onCheckedChange = { webdavAuth = it }
                )
                if (webdavAuth) {
                    Spacer(Modifier.height(8.dp))
                    LobbyTextField(
                        value = webdavUser,
                        onValueChange = { webdavUser = it.take(64) },
                        label = { Text("Username") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LobbyTextField(
                        value = webdavPassword,
                        onValueChange = { webdavPassword = it.take(128) },
                        label = { Text("Password") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Stored locally in the LoBBY settings file.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SettingsToggle(
                    title = "Use HTTPS",
                    subtitle = "Serve the browser and WebDAV endpoints over TLS using a PKCS#12 keystore.",
                    checked = webdavHttps,
                    onCheckedChange = { webdavHttps = it }
                )
                if (webdavHttps) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (keystorePath.isBlank()) "No keystore selected" else keystorePath,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    LobbyOutlinedButton(
                        onClick = {
                            val chooser = JFileChooser(File(keystorePath).takeIf { it.isFile }?.parentFile).apply {
                                dialogTitle = "Choose a PKCS#12 keystore"
                                fileSelectionMode = JFileChooser.FILES_ONLY
                            }
                            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                keystorePath = chooser.selectedFile.absolutePath
                            }
                        }
                    ) {
                        Icon(PhosphorIcons.Bold.FileIcon, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Choose keystore", fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    LobbyTextField(
                        value = keystorePassword,
                        onValueChange = { keystorePassword = it.take(128) },
                        label = { Text("Keystore password") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "The browser will warn about a self-signed certificate unless the certificate is trusted.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                controller.webdavTlsError?.let { error ->
                    Text(
                        text = "HTTPS listener: ${error.take(180)}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                val shareUrl = controller.serverUrl
                if (shareUrl != null && controller.settings.webdavEnabled) {
                    Spacer(Modifier.height(14.dp))
                    Text("Open from another device", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = shareUrl,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { controller.copyText(shareUrl, "WebDAV URL copied") }) {
                            Text("Copy", fontSize = 11.sp)
                        }
                        TextButton(
                            onClick = {
                                runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(shareUrl)) }
                            }
                        ) {
                            Text("Open", fontSize = 11.sp)
                        }
                    }
                    val qr = remember(shareUrl) { qrBitmap(shareUrl) }
                    if (qr != null) {
                        Spacer(Modifier.height(8.dp))
                        Image(
                            bitmap = qr,
                            contentDescription = "WebDAV URL QR code",
                            modifier = Modifier.size(150.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                } else {
                    Text(
                        text = "Apply changes to start the browser listener.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        SettingsCard("Transfer performance") {
            Text(
                text = "Choose a profile or tune workers and chunks manually. Higher values can saturate Wi-Fi and disk queues.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(10.dp))
            TransferProfile.values().forEach { profile ->
                val selected = transferProfile == profile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { transferProfile = profile }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .border(
                                width = 2.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .then(Modifier)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxSize()
                                ) {}
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        val tuning = app.localbridge.shared.TransferTuning.preset(profile)
                        Text(
                            text = if (profile == TransferProfile.CUSTOM) "Manual ceilings"
                            else "${tuning.maxParallelFiles} files · ${tuning.connectionsPerFile} connections each · ${tuning.chunkSizeMiB} MiB chunks",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (transferProfile == TransferProfile.CUSTOM) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferNumberField("Parallel files", customFiles, Modifier.weight(1f)) {
                        customFiles = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                    TransferNumberField("Connections/file", customPerFile, Modifier.weight(1f)) {
                        customPerFile = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                    TransferNumberField("Total connections", customConnections, Modifier.weight(1f)) {
                        customConnections = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferNumberField("Chunk MiB", customChunk, Modifier.weight(1f)) {
                        customChunk = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                    TransferNumberField("Buffer KiB", customBuffer, Modifier.weight(1f)) {
                        customBuffer = it.filter { ch -> ch.isDigit() }.take(4)
                    }
                }
            }
            HorizontalDivider(
                Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
            SettingsToggle(
                title = "Use saved benchmark profiles",
                subtitle = "Reuse measured settings per paired device when sending.",
                checked = automaticBenchmark,
                onCheckedChange = { automaticBenchmark = it }
            )
            Spacer(Modifier.height(12.dp))
            Text("Benchmark target", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            SelectableRow(
                title = "This device (Loopback throughput)",
                subtitle = "127.0.0.1 · Local speed benchmark",
                selected = controller.benchmarkLoopback,
                enabled = !controller.benchmarkRunning,
                onClick = controller::selectBenchmarkLoopback
            )
            val selectedBenchmarkDevice = controller.benchmarkDevice
            if (!controller.benchmarkLoopback && selectedBenchmarkDevice != null &&
                controller.discovered.none { it.baseUrl == selectedBenchmarkDevice.baseUrl }
            ) {
                SelectableRow(
                    title = selectedBenchmarkDevice.name.removePrefix("LOBBY-"),
                    subtitle = "${selectedBenchmarkDevice.host}:${selectedBenchmarkDevice.port} · " +
                        if (controller.isTrusted(selectedBenchmarkDevice)) "Paired" else "Pair in Send first",
                    selected = true,
                    enabled = !controller.benchmarkRunning,
                    onClick = { controller.selectBenchmarkDevice(selectedBenchmarkDevice) }
                )
            }
            controller.discovered.forEach { peer ->
                val trustedPeer = controller.isTrusted(peer)
                SelectableRow(
                    title = peer.name.removePrefix("LOBBY-"),
                    subtitle = "${peer.host}:${peer.port} · " +
                        if (trustedPeer) "Paired" else "Pair in Send first",
                    selected = !controller.benchmarkLoopback &&
                        selectedBenchmarkDevice?.baseUrl == peer.baseUrl,
                    enabled = !controller.benchmarkRunning,
                    onClick = { controller.selectBenchmarkDevice(peer) }
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("Benchmark payload", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 4, 8, 16).forEach { sizeMiB ->
                    LobbyFilterChip(
                        selected = controller.benchmarkFile == null &&
                            controller.benchmarkPayloadMiB == sizeMiB,
                        onClick = { controller.selectBenchmarkSizeMiB(sizeMiB) },
                        label = "$sizeMiB MiB",
                        modifier = Modifier.weight(1f),
                        enabled = !controller.benchmarkRunning
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = controller.benchmarkFile?.name ?: "Use a custom file",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = controller.benchmarkFile?.let { file ->
                            val capped = minOf(file.length(), 16L * 1024L * 1024L)
                            "${formatFileSize(capped)} · Capped at 16 MiB sample"
                        } ?: "Pick a real file to benchmark storage and transfer together",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                LobbyOutlinedButton(
                    onClick = { chooseBenchmarkFile()?.let(controller::selectBenchmarkFile) },
                    enabled = !controller.benchmarkRunning
                ) {
                    Text(if (controller.benchmarkFile == null) "Choose" else "Replace", fontSize = 11.sp)
                }
                if (controller.benchmarkFile != null) {
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = controller::clearBenchmarkFile,
                        enabled = !controller.benchmarkRunning
                    ) {
                        Text("Reset", fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Throughput test", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            val benchmarkTargetReady = controller.benchmarkLoopback ||
                (selectedBenchmarkDevice != null && controller.isTrusted(selectedBenchmarkDevice))
            LobbyPrimaryButton(
                text = when {
                    controller.benchmarkRunning -> "Benchmarking…"
                    controller.benchmarkLoopback -> "Run loopback benchmark"
                    else -> "Run network + storage benchmark"
                },
                icon = PhosphorIcons.Bold.Lightning,
                loading = controller.benchmarkRunning,
                enabled = !controller.benchmarkRunning && benchmarkTargetReady,
                compact = true,
                fullWidth = true,
                onClick = controller::runBenchmark
            )
            if (controller.benchmarkRunning) {
                Spacer(Modifier.height(6.dp))
                LobbyOutlinedButton(
                    onClick = controller::cancelBenchmark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel benchmark", fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = controller.benchmarkStatus,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            controller.benchmarkPeer?.let { result ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Best measured median: %.1f MB/s · %d connection(s) · %d parallel file(s)".format(
                        Locale.ROOT,
                        result.bestMedianMBps,
                        result.optimalConnections,
                        result.optimalParallelFiles
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            val recentBenchmarks = controller.recentBenchmarks.take(5)
            if (recentBenchmarks.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Recent results", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                recentBenchmarks.forEach { result ->
                    Text(
                        text = "${result.peerId.take(12)} · ${result.direction} · %.1f MB/s · %d workers".format(
                            Locale.ROOT,
                            result.bestMedianMBps,
                            result.optimalConnections
                        ),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        SettingsCard("Appearance") {
            val selectedTheme = LobbyThemeRegistry.resolveDefinition(themeId)
            val selectedPalette = LobbyPaletteCollections.byId(paletteId)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppearanceSummaryRow(
                    label = "Theme",
                    value = selectedTheme.name,
                    onClick = { showThemePicker = true },
                    trailing = {
                        ThemePreviewTile(
                            theme = selectedTheme.withPalette(paletteId),
                            size = 36.dp
                        )
                    }
                )
                AppearanceSummaryRow(
                    label = "Color palette",
                    value = selectedPalette?.name ?: "Theme default",
                    onClick = { showPalettePicker = true },
                    trailing = {
                        PaletteSwatchTile(
                            colors = paletteSwatchColors(selectedPalette, selectedTheme),
                            size = 36.dp
                        )
                    }
                )
                AppearanceSummaryRow(
                    label = "Theme mode",
                    value = themeMode.title,
                    onClick = { showThemeModePicker = true }
                )
            }
        }
        SettingsCard("Approval") {
            SettingsToggle(
                title = "Auto-accept paired devices",
                subtitle = "Skip the confirmation prompt for devices you explicitly paired.",
                checked = trusted,
                onCheckedChange = { trusted = it }
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            SettingsToggle(
                title = "Auto-accept everyone",
                subtitle = "Receive any signed transfer without asking. Useful for a trusted home network only.",
                checked = acceptAll,
                onCheckedChange = { acceptAll = it }
            )
        }
        LobbyPrimaryButton(
            text = "Apply changes",
            icon = PhosphorIcons.Bold.Check,
            onClick = {
                val selectedTheme = LobbyThemeRegistry.resolveDefinition(themeId)
                val candidate = controller.settings.copy(
                    deviceName = name,
                    downloadDir = folder,
                    autoAcceptTrusted = trusted,
                    autoAcceptAll = acceptAll,
                    avatarId = avatarId,
                    avatarColorId = avatarColorId,
                    autoOffMinutes = autoOff,
                    transferProfile = transferProfile,
                    customMaxParallelFiles = customFiles.toIntOrNull() ?: 3,
                    customConnectionsPerFile = customPerFile.toIntOrNull() ?: 2,
                    customMaxConnections = customConnections.toIntOrNull() ?: 6,
                    customChunkSizeMiB = customChunk.toIntOrNull() ?: 8,
                    customBufferKiB = customBuffer.toIntOrNull() ?: 256,
                    automaticBenchmark = automaticBenchmark,
                    webdavEnabled = webdavEnabled,
                    webdavDir = webdavDir,
                    webdavRequireAuth = webdavAuth,
                    webdavUser = webdavUser,
                    webdavPassword = webdavPassword,
                    webdavHttps = webdavHttps,
                    webdavKeystorePath = keystorePath,
                    webdavKeystorePassword = keystorePassword,
                    themeMode = themeMode,
                    themePack = if (selectedTheme.family.isGlassFamily) LobbyThemePack.IOS_GLASS else LobbyThemePack.OBSIDIAN,
                    themeId = selectedTheme.id,
                    paletteId = LobbyPaletteCollections.normalizeId(paletteId)
                )
                val applied = controller.applySettings(candidate)
                if (applied) {
                    name = controller.settings.deviceName
                    folder = controller.settings.downloadDir
                    avatarId = controller.settings.avatarId
                    avatarColorId = controller.settings.avatarColorId
                    autoOff = controller.settings.autoOffMinutes
                    transferProfile = controller.settings.transferProfile
                    customFiles = controller.settings.customMaxParallelFiles.toString()
                    customPerFile = controller.settings.customConnectionsPerFile.toString()
                    customConnections = controller.settings.customMaxConnections.toString()
                    customChunk = controller.settings.customChunkSizeMiB.toString()
                    customBuffer = controller.settings.customBufferKiB.toString()
                    automaticBenchmark = controller.settings.automaticBenchmark
                    webdavEnabled = controller.settings.webdavEnabled
                    webdavDir = controller.settings.webdavDir
                    webdavAuth = controller.settings.webdavRequireAuth
                    webdavUser = controller.settings.webdavUser
                    webdavPassword = controller.settings.webdavPassword
                    webdavHttps = controller.settings.webdavHttps
                    keystorePath = controller.settings.webdavKeystorePath
                    keystorePassword = controller.settings.webdavKeystorePassword
                    themeMode = controller.settings.themeMode
                    themeId = controller.settings.themeId
                    paletteId = controller.settings.paletteId
                }
            }
        )
        SettingsCard("Paired devices") {
            if (controller.trustedPeers.isEmpty()) {
                Text(
                    text = "No paired devices yet. Pair from the Devices screen to verify both identities.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                controller.trustedPeers.forEachIndexed { index, peer ->
                    if (index > 0) {
                        HorizontalDivider(
                            Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DeviceAvatarV2(
                            name = peer.name,
                            trusted = true,
                            size = 36.dp,
                            avatarId = peer.avatarId,
                            avatarColorId = peer.avatarColorId
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(peer.name.removePrefix("LoBBY-"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                peer.deviceId,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = {
                            renamingPeer = peer
                            renameValue = peer.name
                        }) {
                            Text("Rename", fontSize = 12.sp)
                        }
                        TextButton(onClick = { controller.forgetPeer(peer) }) {
                            Text("Forget", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        SettingsCard("About") {
            Text(
                text = "LoBBY for ${DesktopPlatform.displayName} speaks the same native protocol as the Android app: " +
                    "ECDSA P-256 identities, ephemeral ECDH session keys, HKDF-SHA256 derivation and " +
                    "AES-256-GCM authenticated chunks. Transfers stay on the local network.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )
        }
        if (updaterController != null && AppUpdaterPlatform.isSupported) {
            val updaterState by updaterController.uiState.collectAsState()
            var showUpdateChannel by remember { mutableStateOf(false) }
            SettingsCard("Updates") {
                if (!AppUpdaterPlatform.hasSingleUpdateChannel) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showUpdateChannel = true }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Update channel",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = updateChannelDescription(updaterState.updateChannel),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = updateChannelLabel(updaterState.updateChannel),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = PhosphorIcons.Bold.CaretRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !updaterState.isChecking) {
                            updaterController.checkForUpdates(
                                force = true,
                                showNoUpdateFeedback = true
                            )
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.Tray,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Check for updates",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (updaterState.isChecking) {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Text(
                            text = if (updaterState.isChecking) {
                                "Checking GitHub for a newer release…"
                            } else {
                                "Look for a newer LOBBY release on GitHub"
                            },
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (showUpdateChannel) {
                UpdateChannelPickerDialog(
                    current = updaterState.updateChannel,
                    onSelect = { selected ->
                        updaterController.setUpdateChannel(selected)
                        showUpdateChannel = false
                    },
                    onDismiss = { showUpdateChannel = false }
                )
            }
        }
        val remoteP2pDiagnostics = controller.remoteP2pDiagnostics
        if (remoteP2pDiagnostics.available) {
            SettingsCard("Direct P2P (experimental)") {
                RemoteP2pDiagnosticsPanel(
                    provider = remoteP2pDiagnostics,
                    onCopyLogs = { logs -> controller.copyText(logs, "Direct P2P logs copied") }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (showThemePicker) {
        LobbyDialog(
            onDismissRequest = { showThemePicker = false },
            title = { Text("Theme") },
            text = {
                Column(
                    modifier = Modifier
                        .widthIn(min = 280.dp, max = 420.dp)
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LobbyThemeRegistry.builtInThemes.forEach { def ->
                        ThemePickerRow(
                            theme = def,
                            paletteId = paletteId,
                            selected = themeId == def.id,
                            onClick = {
                                themeId = def.id
                                showThemePicker = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemePicker = false }) { Text("Done") }
            }
        )
    }
    if (showPalettePicker) {
        val selectedTheme = LobbyThemeRegistry.resolveDefinition(themeId)
        val normalizedPaletteId = LobbyPaletteCollections.normalizeId(paletteId)
        LobbyDialog(
            onDismissRequest = { showPalettePicker = false },
            title = { Text("Color palette") },
            text = {
                Column(
                    modifier = Modifier
                        .widthIn(min = 280.dp, max = 420.dp)
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PalettePickerRow(
                        palette = null,
                        theme = selectedTheme,
                        selected = normalizedPaletteId == LobbyPaletteCollections.ID_THEME_DEFAULT,
                        onClick = {
                            paletteId = LobbyPaletteCollections.ID_THEME_DEFAULT
                            showPalettePicker = false
                        }
                    )
                    LobbyPaletteCollections.all.forEach { palette ->
                        PalettePickerRow(
                            palette = palette,
                            theme = selectedTheme,
                            selected = normalizedPaletteId == palette.id,
                            onClick = {
                                paletteId = palette.id
                                showPalettePicker = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPalettePicker = false }) { Text("Done") }
            }
        )
    }
    if (showThemeModePicker) {
        LobbyDialog(
            onDismissRequest = { showThemeModePicker = false },
            title = { Text("Theme mode") },
            text = {
                Column(
                    modifier = Modifier
                        .widthIn(min = 280.dp, max = 420.dp)
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ThemeMode.values().forEach { mode ->
                        ThemeModePickerRow(
                            mode = mode,
                            selected = themeMode == mode,
                            onClick = {
                                themeMode = mode
                                showThemeModePicker = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeModePicker = false }) { Text("Done") }
            }
        )
    }
    val editing = renamingPeer
    if (editing != null) {
        LobbyDialog(
            onDismissRequest = { renamingPeer = null },
            title = { Text("Rename ${editing.name.removePrefix("LoBBY-")}") },
            text = {
                LobbyTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it.take(80) },
                    label = { Text("Display name on this desktop") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (controller.renamePeer(editing, renameValue)) renamingPeer = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingPeer = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.62f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.42f))
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(
                text = title.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = colors.primary
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SelectableRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .border(
                    width = 2.dp,
                    color = if (selected) colors.primary else colors.outlineVariant,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = colors.primary,
                    modifier = Modifier.size(9.dp)
                ) {}
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.55f)
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = colors.onSurfaceVariant
            )
        }
    }
}
