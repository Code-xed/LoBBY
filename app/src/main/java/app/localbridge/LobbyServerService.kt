package app.localbridge

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import app.localbridge.server.WebdavAuth
import app.localbridge.server.WebdavTls
import app.localbridge.shared.core.LobbyPorts
import java.io.File
import javax.net.ssl.SSLContext

/** Keeps the local-network receiving endpoint and mDNS advertisement alive while the UI is backgrounded. */
class LobbyServerService : Service() {
    companion object {
        @Volatile var activeServer: LocalBridgeServer? = null
            private set
        @Volatile var activeDiscovery: LobbyDiscovery? = null
            private set

        /** Port the native receiver actually bound. Discovery and URLs must use this. */
        @Volatile var activePort: Int? = null
            private set

        /** Port serving the browser/WebDAV UI: the TLS listener when active, otherwise [activePort]. */
        @Volatile var activeWebdavPort: Int? = null
            private set

        /** True when the optional HTTPS WebDAV listener is running. */
        @Volatile var webdavTlsActive: Boolean = false
            private set

        @Volatile var uiListener: (() -> Unit)? = null
        @Volatile var webdavEnabled: Boolean = false
        @Volatile var remoteP2pActiveTransfers: () -> Boolean = { false }
        @Volatile var remoteP2pRunning: () -> Boolean = { false }

        /** Set when the service stopped itself so the UI can explain why. */
        @Volatile var lastStopReason: String? = null
            private set

        private const val NOTIFICATION_ID = 4105
        private const val PREFS = "localbridge"
        private const val AUTO_STOP_MINUTES_KEY = "auto_stop_minutes"
        const val DEFAULT_AUTO_STOP_MINUTES = 15
        private const val IDLE_CHECK_INTERVAL_MS = 15_000L

        @Volatile private var lastActivityElapsed = SystemClock.elapsedRealtime()

        /** Preferred auto-off timeout in minutes. 0 disables auto-off. */
        fun autoStopMinutes(context: Context): Int = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(AUTO_STOP_MINUTES_KEY, DEFAULT_AUTO_STOP_MINUTES)
            .coerceIn(0, 24 * 60)

        fun setAutoStopMinutes(context: Context, minutes: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(AUTO_STOP_MINUTES_KEY, minutes.coerceIn(0, 24 * 60))
                .apply()
        }

        fun clearStopReason() {
            lastStopReason = null
        }

        /** Resets the idle countdown. Any native or WebDAV request counts as activity. */
        fun noteActivity() {
            lastActivityElapsed = SystemClock.elapsedRealtime()
        }
    }

    private var discovery: LobbyDiscovery? = null
    private var secureWebdavServer: LocalBridgeServer? = null
    private val idleHandler = Handler(Looper.getMainLooper())

    private val idleCheck = object : Runnable {
        override fun run() {
            if (checkIdle()) return
            idleHandler.postDelayed(this, IDLE_CHECK_INTERVAL_MS)
        }
    }

    private fun checkIdle(): Boolean {
        val minutes = autoStopMinutes(this)
        if (minutes <= 0 || activeServer == null) return false
        val idleForMs = SystemClock.elapsedRealtime() - lastActivityElapsed
        if (idleForMs < minutes * 60_000L) return false
        if (hasActiveTransfers()) return false
        lastStopReason = "LoBBY turned off after $minutes min of inactivity"
        android.util.Log.i("LoBBY", "Auto-stopping receiving service after $minutes min idle")
        stopSelf()
        return true
    }

    private fun hasActiveTransfers(): Boolean {
        fun receiving(server: LocalBridgeServer?): Boolean =
            server?.pendingTransfers()?.any { it.status == "receiving" } == true
        return receiving(activeServer) || receiving(secureWebdavServer) || remoteP2pActiveTransfers()
    }

    private fun scheduleIdleCheck() {
        idleHandler.removeCallbacks(idleCheck)
        idleHandler.postDelayed(idleCheck, IDLE_CHECK_INTERVAL_MS)
    }

    override fun onCreate() {
        super.onCreate()
        LobbyNotifications.createChannel(this)
        val notification = NotificationCompat.Builder(this, LobbyNotifications.CHANNEL_SERVICE_ID)
            .setSmallIcon(R.drawable.ic_lobby_mark)
            .setContentTitle("LoBBY active")
            .setContentText(
                autoStopMinutes(this).takeIf { it > 0 }
                    ?.let { "Discoverable · auto-off after $it min idle" }
                    ?: "Discoverable on local network"
            )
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
            clearStopReason()
            noteActivity()
            scheduleIdleCheck()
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

        val securityPrefs = getSharedPreferences("lobby_security", MODE_PRIVATE)
        val authRequested = securityPrefs.getBoolean("webdav_auth_enabled", false)
        val authUser = securityPrefs.getString("webdav_auth_user", "").orEmpty().trim()
        val authPassword = securityPrefs.getString("webdav_auth_password", "").orEmpty()
        var webdavBlockedReason: String? = null
        if (authRequested && (authUser.isEmpty() || authPassword.isEmpty())) {
            webdavBlockedReason =
                "WebDAV sign-in is enabled without credentials. Add a username and password in Settings."
            android.util.Log.e("LoBBY", "WebDAV sign-in is enabled without credentials; WebDAV stays locked")
        }
        val webdavAuth = if (authRequested && authUser.isNotEmpty() && authPassword.isNotEmpty()) {
            WebdavAuth(authUser, authPassword)
        } else null

        val httpsRequested = webdavEnabled && securityPrefs.getBoolean("webdav_https_enabled", false)
        val tlsContext = if (httpsRequested) {
            val uri = securityPrefs.getString("webdav_tls_uri", null)
            val password = securityPrefs.getString("webdav_tls_password", "").orEmpty()
            if (uri.isNullOrBlank()) null else runCatching { WebdavTls.load(this, uri, password) }
                .onFailure { android.util.Log.e("LoBBY", "WebDAV certificate could not be loaded", it) }
                .getOrNull()
        } else null
        if (httpsRequested && tlsContext == null) {
            webdavBlockedReason =
                "WebDAV HTTPS was requested but the certificate could not be read. Update it in Settings."
            android.util.Log.e("LoBBY", "WebDAV HTTPS was requested without a usable certificate; WebDAV stays locked")
        }

        fun buildServer(port: Int, webdavOnly: Boolean, tls: SSLContext?): LocalBridgeServer = LocalBridgeServer(
            context = this@LobbyServerService,
            sharedTreeUri = sharedUri,
            websiteTreeUri = websiteUri,
            sharePathInput = sharePath,
            selectedFileRoot = fileRoot,
            onTransferChanged = { uiListener?.invoke() },
            port = port,
            webdavTreeUri = webdavUri,
            selectedWebdavFileRoot = webdavFileRoot,
            webdavAuth = webdavAuth,
            webdavBlockProvider = { webdavBlockedReason },
            webdavOnly = webdavOnly,
            tlsContext = tls
        )

        fun startAdaptive(webdavOnly: Boolean, tls: SSLContext?, preferredPort: Int): LocalBridgeServer {
            var lastError: Exception? = null
            for (candidate in LobbyPorts.withEphemeral(preferredPort)) {
                val server = buildServer(candidate, webdavOnly, tls)
                try {
                    server.start()
                    return server
                } catch (error: Exception) {
                    lastError = error
                    runCatching { server.stop() }
                }
            }
            throw lastError ?: IllegalStateException("No free LoBBY server port")
        }

        // Give each Android user profile a distinct preferred port so two
        // LoBBY instances on one device never advertise the same host:port.
        // Android app UIDs are userId * 100000 + appId.
        val preferredPort = LobbyPorts.preferredForProfile(
            LobbyPorts.profileSlotForUserId(android.os.Process.myUid() / 100000)
        )
        val server = startAdaptive(webdavOnly = false, tls = null, preferredPort = preferredPort)
        activeServer = server
        activePort = server.listeningPort
        val profile = LobbyPreferencesStore(this).loadLocalProfile(Build.MODEL ?: "LoBBY Device")
        val advertiser = LobbyDiscovery(this)
        advertiser.advertise(
            server.listeningPort,
            "LoBBY-${profile.displayName}",
            sharePath,
            LobbyIdentity.get(this).deviceId,
            profile.avatarId,
            profile.avatarColorId
        )
        discovery = advertiser
        activeDiscovery = advertiser

        val secure = if (tlsContext != null) {
            runCatching { startAdaptive(webdavOnly = true, tls = tlsContext, preferredPort = preferredPort) }
                .onFailure {
                    android.util.Log.e("LoBBY", "WebDAV HTTPS listener could not start", it)
                }
                .getOrNull()
        } else null
        if (tlsContext != null && secure == null) {
            webdavBlockedReason =
                "WebDAV HTTPS could not start. Check the certificate and restart sharing."
        }
        secureWebdavServer = secure
        webdavTlsActive = secure != null
        activeWebdavPort = secure?.listeningPort ?: server.listeningPort
        uiListener?.invoke()
    }

    override fun onDestroy() {
        idleHandler.removeCallbacks(idleCheck)
        activeServer?.stop()
        activeServer = null
        secureWebdavServer?.stop()
        secureWebdavServer = null
        activePort = null
        activeWebdavPort = null
        webdavTlsActive = false
        discovery?.stop()
        discovery = null
        activeDiscovery = null
        uiListener?.invoke()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
