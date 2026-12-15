package app.localbridge

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

object LobbyNotifications {
    const val CHANNEL_SERVICE_ID = "lobby_service"
    private const val CHANNEL_INCOMING_ID = "lobby_incoming_popup"
    private const val CHANNEL_ID = "lobby_transfers"

    data class PreviewCandidate(
        val id: String,
        val name: String,
        val mimeType: String,
        val sizeBytes: Long = -1L,
        /** Sender-provided base64 JPEG for showing the image before it arrives. */
        val preview: String? = null
    )

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVICE_ID, "LoBBY active status", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Quiet status bar indicator while LoBBY is discoverable"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        )
        manager.deleteNotificationChannel("lobby_incoming_silent")
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_INCOMING_ID, "Incoming LoBBY popups", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Heads-up transfer requests and received file previews"
                enableVibration(true)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "LoBBY transfers", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Incoming transfer requests and completed file transfers"
                enableVibration(false)
                setSound(null, null)
            }
        )
    }

    fun show(
        context: Context,
        id: Int,
        title: String,
        text: String,
        transferId: String? = null,
        openInbox: Boolean = transferId != null,
        previewCandidates: List<PreviewCandidate> = emptyList(),
        overridePreviewBitmap: Bitmap? = null
    ) {
        createChannel(context)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("lobby_open_inbox", openInbox)
            transferId?.let { putExtra("lobby_transfer_id", it) }
        }
        val pendingIntent = PendingIntent.getActivity(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )

        val previewBitmap = overridePreviewBitmap ?: previewCandidates.firstNotNullOfOrNull { candidate ->
            val loaded = if (candidate.id.isNotBlank()) {
                FileSelectorRepository.loadBitmap(context, candidate.id, candidate.name, candidate.mimeType, 512)
            } else null
            loaded ?: decodeTransferPreview(candidate.preview)
        }
        val primaryCandidate = previewCandidates.firstOrNull()
        val fallbackBadge = if (previewBitmap == null && primaryCandidate != null) {
            renderFileManagerIconBitmap(primaryCandidate.mimeType, primaryCandidate.name)
        } else null

        val builder = NotificationCompat.Builder(context, CHANNEL_INCOMING_ID)
            .setSmallIcon(R.drawable.ic_lobby_mark)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)

        when {
            previewBitmap != null -> {
                builder.setLargeIcon(previewBitmap)
                builder.setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(previewBitmap)
                        .bigLargeIcon(null as Bitmap?)
                        .setBigContentTitle(title)
                        .setSummaryText(text)
                )
            }
            previewCandidates.size > 1 -> {
                if (fallbackBadge != null) builder.setLargeIcon(fallbackBadge)
                val inbox = NotificationCompat.InboxStyle()
                    .setBigContentTitle(title)
                    .setSummaryText(text)
                previewCandidates.take(5).forEach { item ->
                    val line = if (item.sizeBytes >= 0) "${item.name} · ${formatCompactBytes(item.sizeBytes)}" else item.name
                    inbox.addLine(line)
                }
                if (previewCandidates.size > 5) {
                    inbox.addLine("+${previewCandidates.size - 5} more file(s)")
                }
                builder.setStyle(inbox)
            }
            else -> {
                if (fallbackBadge != null) builder.setLargeIcon(fallbackBadge)
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(text))
            }
        }

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id, builder.build())
    }

    internal fun decodeTransferPreview(encoded: String?): Bitmap? {
        if (encoded.isNullOrBlank() || encoded.length > 400_000) return null
        return try {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            if (bytes.size > 300_000) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun renderFileManagerIconBitmap(mimeType: String, name: String): Bitmap {
        val sizePx = 144
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val lower = name.lowercase()
        val mime = mimeType.lowercase()

        val (bgColor, fgColor, kind) = when {
            mime.startsWith("image/") || lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") ->
                Triple(0xFF1A3A3A.toInt(), 0xFF4FD1C5.toInt(), "image")
            mime.startsWith("video/") || lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".mov") || lower.endsWith(".webm") ->
                Triple(0xFF3E1E24.toInt(), 0xFFFF7A7A.toInt(), "video")
            mime.startsWith("audio/") || lower.endsWith(".mp3") || lower.endsWith(".flac") || lower.endsWith(".wav") || lower.endsWith(".ogg") ->
                Triple(0xFF2B2046.toInt(), 0xFFB794F4.toInt(), "audio")
            lower.endsWith(".zip") || lower.endsWith(".tar") || lower.endsWith(".7z") || lower.endsWith(".apk") ->
                Triple(0xFF3D2E16.toInt(), 0xFFF6AD55.toInt(), "archive")
            else ->
                Triple(0xFF1D2847.toInt(), 0xFF7C9CFF.toInt(), "file")
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), 34f, 34f, bgPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.STROKE
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        when (kind) {
            "image" -> {
                canvas.drawRoundRect(RectF(36f, 38f, 108f, 106f), 12f, 12f, strokePaint)
                val mountain = Path().apply {
                    moveTo(42f, 94f)
                    lineTo(62f, 70f)
                    lineTo(78f, 86f)
                    lineTo(90f, 74f)
                    lineTo(102f, 94f)
                }
                canvas.drawPath(mountain, strokePaint)
            }
            "video" -> {
                canvas.drawRoundRect(RectF(34f, 42f, 110f, 102f), 14f, 14f, strokePaint)
                val play = Path().apply {
                    moveTo(64f, 58f)
                    lineTo(86f, 72f)
                    lineTo(64f, 86f)
                    close()
                }
                canvas.drawPath(play, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgColor })
            }
            "audio" -> {
                canvas.drawCircle(56f, 94f, 12f, strokePaint)
                canvas.drawCircle(90f, 86f, 12f, strokePaint)
                canvas.drawLine(68f, 94f, 68f, 44f, strokePaint)
                canvas.drawLine(102f, 86f, 102f, 38f, strokePaint)
                canvas.drawLine(68f, 44f, 102f, 38f, strokePaint)
            }
            else -> {
                val doc = Path().apply {
                    moveTo(46f, 34f)
                    lineTo(82f, 34f)
                    lineTo(98f, 50f)
                    lineTo(98f, 110f)
                    lineTo(46f, 110f)
                    close()
                }
                canvas.drawPath(doc, strokePaint)
                canvas.drawLine(58f, 70f, 86f, 70f, strokePaint)
                canvas.drawLine(58f, 88f, 78f, 88f, strokePaint)
            }
        }
        return bitmap
    }

    private fun formatCompactBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024} KB"
        bytes < 1024L * 1024L * 1024L -> "${"%.1f".format(bytes / (1024.0 * 1024.0))} MB"
        else -> "${"%.2f".format(bytes / (1024.0 * 1024.0 * 1024.0))} GB"
    }
}
