package app.localbridge

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.brand.LobbyLauncherIcon
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Android platform utilities for intents, ContentResolver media/URIs, clipboard,
 * launcher-icon component switching, network IP lookup, and QR rendering.
 */
internal object AndroidPlatformHelpers {

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    fun openAllFilesSettings(context: Context, onFallback: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            } catch (_: Exception) {
                try {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Exception) {
                    onFallback()
                }
            }
        } else {
            onFallback()
        }
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        return try {
            val uri = Uri.parse(url.trim())
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return false
            if (uri.host.isNullOrBlank() || !uri.userInfo.isNullOrBlank()) return false
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun readSharedItems(context: Context, source: Intent?): List<SharedItem> {
        if (source == null) return emptyList()
        val uris = mutableListOf<Uri>()
        when (source.action) {
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    source.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    source.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                streamUri?.let(uris::add)
                source.data?.let(uris::add)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streams = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    source.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    source.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                streams?.let(uris::addAll)
            }
        }
        source.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(uris::add)
        }
        return uris.distinctBy { it.toString() }.map { describeSharedItem(context, it) }
    }

    fun describeSharedItem(context: Context, uri: Uri): SharedItem {
        var name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "shared-file"
        var size = -1L
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (_: Exception) {
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return SharedItem(uri, name, mime, size)
    }

    fun openHistoryEntry(context: Context, entry: TransferHistoryEntry, share: Boolean, onStatus: (String) -> Unit) {
        try {
            val storedUri = Uri.parse(entry.uri)
            val contentUri = when (storedUri.scheme?.lowercase()) {
                "file" -> androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(storedUri.path ?: throw IOException("File path is unavailable"))
                )
                "content" -> storedUri
                else -> throw IOException("Unsupported history URI")
            }
            val action = if (share) Intent.ACTION_SEND else Intent.ACTION_VIEW
            val intent = Intent(action).apply {
                if (share) {
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    type = entry.mimeType.ifBlank { "*/*" }
                } else {
                    setDataAndType(contentUri, entry.mimeType.ifBlank { "*/*" })
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = if (share) Intent.createChooser(intent, "Share ${entry.name}") else intent
            context.startActivity(chooser)
        } catch (_: Exception) {
            onStatus(if (share) "No app available to share this file" else "No app installed to open ${entry.name}")
        }
    }

    fun deleteHistoryEntry(context: Context, entry: TransferHistoryEntry): Boolean {
        try {
            if (entry.uri.isNotBlank()) {
                val parsed = Uri.parse(entry.uri)
                when (parsed.scheme?.lowercase()) {
                    "file" -> parsed.path?.let { path ->
                        val file = File(path)
                        if (!file.exists()) return@let
                        try {
                            androidx.core.content.FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                            file.delete()
                        } catch (_: IllegalArgumentException) {
                        }
                    }
                    "content" -> androidx.documentfile.provider.DocumentFile.fromSingleUri(context, parsed)?.delete()
                }
            }
        } catch (_: Exception) {
        }
        TransferHistoryStore.remove(context, entry.id, entry.name)
        return true
    }

    fun lanIp(): String? {
        val addresses = try {
            NetworkInterface.getNetworkInterfaces().toList().filter {
                runCatching { it.isUp && !it.isLoopback }.getOrDefault(false)
            }.flatMap { iface ->
                iface.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { !it.isLoopbackAddress }.map {
                    iface.name.lowercase() to it.hostAddress
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        val preferred = listOf("wlan", "ap", "swlan", "p2p", "eth", "usb", "rndis")
        return addresses.sortedBy { (ifaceName, _) ->
            preferred.indexOfFirst { ifaceName.startsWith(it) }.let { if (it == -1) Int.MAX_VALUE else it }
        }.firstOrNull()?.second
    }

    fun customLogoFile(context: Context): File = File(context.filesDir, "custom_lobby_logo.png")

    fun loadCustomLogoBitmap(context: Context): ImageBitmap? = try {
        val f = customLogoFile(context)
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
    } catch (_: Exception) {
        null
    }

    fun saveCustomLogoFromUri(context: Context, uri: Uri): ImageBitmap? = try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        var sample = 1
        while (maxDim / sample > 1024) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val targetMax = 512
        val longest = maxOf(decoded.width, decoded.height)
        val finalBitmap = if (longest > targetMax && longest > 0) {
            val ratio = targetMax.toFloat() / longest.toFloat()
            val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
            val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else decoded
        customLogoFile(context).outputStream().use { out ->
            finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        finalBitmap.asImageBitmap()
    } catch (_: Exception) {
        null
    }

    fun clearCustomLogo(context: Context) {
        try {
            customLogoFile(context).takeIf(File::exists)?.delete()
        } catch (_: Exception) {
        }
    }

    fun applyLauncherIcon(context: Context, target: LobbyLauncherIcon) {
        try {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                ComponentName(context, target.aliasClass),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            LobbyLauncherIcon.values().forEach { candidate ->
                if (candidate != target) {
                    pm.setComponentEnabledSetting(
                        ComponentName(context, candidate.aliasClass),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    fun createQrBitmap(value: String): Bitmap {
        val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 640, 640)
        val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        for (x in 0 until 640) {
            for (y in 0 until 640) {
                bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
        return bitmap
    }

    fun formatSpeed(bytesPerSecond: Double): String = app.localbridge.shared.formatSpeed(bytesPerSecond)
    fun formatDuration(seconds: Long): String = app.localbridge.shared.formatDuration(seconds)
    fun formatFileSize(size: Long): String = app.localbridge.shared.formatFileSize(size)
}
