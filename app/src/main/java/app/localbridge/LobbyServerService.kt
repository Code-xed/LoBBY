package app.localbridge

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.io.File

/** Keeps the local-network receiving endpoint and mDNS advertisement alive while the UI is backgrounded. */
class LobbyServerService : Service() {
    companion object {
        @Volatile var activeServer: LocalBridgeServer? = null
            private set
        @Volatile var activeDiscovery: LobbyDiscovery? = null
            private set
        @Volatile var uiListener: (() -> Unit)? = null
        @Volatile var webdavEnabled: Boolean = false
        private const val NOTIFICATION_ID = 4105
    }

    private var discovery: LobbyDiscovery? = null

    override fun onCreate() {
        super.onCreate()
        LobbyNotifications.createChannel(this)
        val notification = NotificationCompat.Builder(this, LobbyNotifications.CHANNEL_SERVICE_ID)
            .setSmallIcon(R.drawable.ic_lobby_mark)
            .setContentTitle("LoBBY active")
            .setContentText("Discoverable on local network")
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startLocalServer()
        } catch (error: Exception) {
            android.util.Log.e("LoBBY", "Could not start receiving service", error)
            stopSelf(startId)
        }
        return START_STICKY
    }

    private fun startLocalServer() {
        if (activeServer != null) return
        val prefs = getSharedPreferences("localbridge", MODE_PRIVATE)
        webdavEnabled = prefs.getBoolean("webdav_enabled", false)
        val userPrefersSaf = prefs.getBoolean("user_prefers_saf", false)
        val grantedNow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()
        val allFilesMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            (prefs.getBoolean("all_files_mode", grantedNow) || (grantedNow && !userPrefersSaf))
        if (allFilesMode && !Environment.isExternalStorageManager()) throw IllegalStateException("All Files Access permission is missing")
        val fileRoot = if (allFilesMode) {
            val saved = prefs.getString("file_root", null)?.takeIf { it.isNotBlank() }
            if (saved != null) File(saved).also { if (!it.exists()) it.mkdirs() } else ConfigBackupStore.ensureDefaultShareFolder()
        } else null
        if (fileRoot != null && (!fileRoot.exists() || !fileRoot.isDirectory)) throw IllegalStateException("Selected shared folder is unavailable")
        val sharedUri = if (allFilesMode) null else prefs.getString("shared_uri", null)?.let(Uri::parse)
        val webdavUri = if (allFilesMode) null else prefs.getString("webdav_uri", null)?.let(Uri::parse)
        val webdavFileRoot = if (allFilesMode) {
            prefs.getString("webdav_file_root", null)?.takeIf { it.isNotBlank() }?.let(::File)
        } else null
        val websiteUri = prefs.getString("website_uri", null)?.let(Uri::parse)
        val sharePath = prefs.getString("share_path", "/files") ?: "/files"
        val server = LocalBridgeServer(
            this,
            sharedUri,
            websiteUri,
            sharePath,
            fileRoot,
            onTransferChanged = { uiListener?.invoke() },
            webdavTreeUri = webdavUri,
            selectedWebdavFileRoot = webdavFileRoot
        )
        server.start()
        activeServer = server
        val profileName = prefs.getString("profile_display_name", null)?.takeIf { it.isNotBlank() }
            ?: (Build.MODEL ?: "LoBBY Device")
        val advertiser = LobbyDiscovery(this)
        advertiser.advertise(8765, "LoBBY-$profileName", sharePath, LobbyIdentity.get(this).deviceId)
        discovery = advertiser
        activeDiscovery = advertiser
        uiListener?.invoke()
    }

    override fun onDestroy() {
        activeServer?.stop()
        activeServer = null
        discovery?.stop()
        discovery = null
        activeDiscovery = null
        uiListener?.invoke()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
