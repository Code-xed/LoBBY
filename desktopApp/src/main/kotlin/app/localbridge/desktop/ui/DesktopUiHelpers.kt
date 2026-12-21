package app.localbridge.desktop.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import app.localbridge.desktop.core.decodeTransferPreview
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.components.LobbyTextField
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.AndroidLogo
import com.adamglin.phosphoricons.bold.AppleLogo
import com.adamglin.phosphoricons.bold.DeviceTablet
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.Laptop
import com.adamglin.phosphoricons.bold.LinuxLogo
import com.adamglin.phosphoricons.bold.WindowsLogo
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.awt.FileDialog
import java.awt.Frame
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun platformIcon(platform: DevicePlatform): ImageVector = when (platform) {
    DevicePlatform.ANDROID -> PhosphorIcons.Bold.AndroidLogo
    DevicePlatform.IOS -> PhosphorIcons.Bold.AppleLogo
    DevicePlatform.TABLET -> PhosphorIcons.Bold.DeviceTablet
    DevicePlatform.WINDOWS -> PhosphorIcons.Bold.WindowsLogo
    DevicePlatform.LINUX -> PhosphorIcons.Bold.LinuxLogo
    DevicePlatform.MACOS -> PhosphorIcons.Bold.Laptop
    DevicePlatform.UNKNOWN -> PhosphorIcons.Bold.Devices
}

internal fun previewBitmap(encoded: String?): ImageBitmap? =
    decodeTransferPreview(encoded)?.toComposeImageBitmap()

internal fun spacedCode(code: String): String =
    if (code.length == 6) "${code.take(3)} ${code.drop(3)}" else code

internal fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestamp))

@Composable
internal fun TransferNumberField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    LobbyTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 10.sp) },
        modifier = modifier
    )
}

internal fun qrBitmap(text: String): ImageBitmap? = runCatching {
    val matrix = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        360,
        360,
        mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
        )
    )
    val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_INT_RGB)
    for (x in 0 until matrix.width) {
        for (y in 0 until matrix.height) {
            image.setRGB(x, y, if (matrix[x, y]) 0xFF0B1220.toInt() else 0xFFFFFFFF.toInt())
        }
    }
    image.toComposeImageBitmap()
}.getOrNull()

internal fun chooseFiles(): List<File> {
    val dialog = FileDialog(null as Frame?, "Choose files to send with LoBBY", FileDialog.LOAD).apply {
        isMultipleMode = true
        isVisible = true
    }
    return dialog.files?.toList().orEmpty()
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun droppedFiles(event: DragAndDropEvent): List<File> {
    val data = runCatching { event.dragData() }.getOrNull() as? DragData.FilesList
        ?: return emptyList()
    val uris = runCatching { data.readFiles() }.getOrDefault(emptyList())
    return resolveDroppedFiles(uris)
}

internal fun resolveDroppedFiles(uris: List<String>): List<File> =
    uris.mapNotNull { raw ->
        val value = raw.trim()
        if (value.isEmpty()) return@mapNotNull null
        runCatching {
            if (value.startsWith("file:", ignoreCase = true)) File(URI(value)) else File(value)
        }.getOrNull()
    }.filter { it.isFile && it.canRead() }

internal fun chooseBenchmarkFile(): File? {
    val dialog = FileDialog(null as Frame?, "Choose a file to benchmark with LoBBY", FileDialog.LOAD).apply {
        isMultipleMode = false
        isVisible = true
    }
    return dialog.files?.firstOrNull()
}
