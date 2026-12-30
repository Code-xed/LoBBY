package app.localbridge

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.localbridge.server.NativeTransferHandler
import app.localbridge.server.WebdavAuth
import app.localbridge.server.WebdavRequestHandler
import app.localbridge.server.textResponse
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.core.LobbyWebdav
import app.localbridge.shared.screens.PairingRequestUi
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Method
import java.io.File
import java.io.FilterInputStream
import javax.net.ssl.SSLContext

/**
 * Local LAN server. Delegates WebDAV/browser file requests to [WebdavRequestHandler]
 * and native encrypted transfers, pairing, and benchmarks to [NativeTransferHandler].
 */
class LocalBridgeServer(
    private val context: Context,
    private val sharedTreeUri: Uri?,
    private val websiteTreeUri: Uri?,
    sharePathInput: String,
    selectedFileRoot: File? = null,
    private val onTransferChanged: (() -> Unit)? = null,
    port: Int = LobbyPorts.DEFAULT,
    private val recordHistory: Boolean = true,
    private val suppressNotifications: Boolean = false,
    private val webdavTreeUri: Uri? = null,
    selectedWebdavFileRoot: File? = null,
    private val webdavAuth: WebdavAuth? = null,
    private val webdavBlockProvider: () -> String? = { null },
    private val webdavOnly: Boolean = false,
    tlsContext: SSLContext? = null
) : NanoHTTPD("0.0.0.0", port) {

    private val sharePath = app.localbridge.shared.normalizeSharePath(sharePathInput)
    private val defaultSharedFolder: File =
        (context.getExternalFilesDir("Shared") ?: File(context.filesDir, "Shared")).apply { mkdirs() }
    private val sharedFileRoot: File? = selectedFileRoot ?: if (sharedTreeUri == null) defaultSharedFolder else null
    private val sharedRoot: DocumentFile? = sharedTreeUri?.let { DocumentFile.fromTreeUri(context, it) }
        ?: DocumentFile.fromFile(sharedFileRoot ?: defaultSharedFolder)
    private val webdavFileRoot: File? = selectedWebdavFileRoot ?: if (webdavTreeUri != null) null else sharedFileRoot
    private val webdavRoot: DocumentFile? = when {
        webdavTreeUri != null -> DocumentFile.fromTreeUri(context, webdavTreeUri)
        webdavFileRoot != null -> DocumentFile.fromFile(webdavFileRoot)
        else -> sharedRoot
    }
    private val websiteRoot = websiteTreeUri?.let { DocumentFile.fromTreeUri(context, it) }

    private val webdavHandler = WebdavRequestHandler(
        context = context,
        sharePath = sharePath,
        sharedFileRoot = sharedFileRoot,
        webdavFileRoot = webdavFileRoot,
        webdavRoot = webdavRoot,
        websiteRoot = websiteRoot,
        suppressNotifications = suppressNotifications,
        onTransferChanged = onTransferChanged
    )

    private val transferHandler = NativeTransferHandler(
        context = context,
        sharePath = sharePath,
        sharedFileRoot = sharedFileRoot,
        sharedRoot = sharedRoot,
        recordHistory = recordHistory,
        suppressNotifications = suppressNotifications,
        onTransferChanged = onTransferChanged,
        extraActiveTransfers = { webdavHandler.activeUploads() }
    )

    init {
        if (tlsContext != null) makeSecure(tlsContext.serverSocketFactory, null)
    }

    override fun serve(session: IHTTPSession): Response {
        if (!LobbyWebdav.allowsLocalHostHeader(session.headers["host"])) {
            return textResponse(Response.Status.BAD_REQUEST, "Invalid Host header").withCommonHeaders()
        }
        val rawPath = session.uri.substringBefore('?')
        val isDiscoveryProbe = session.method == Method.GET &&
            rawPath == LobbyApi.IDENTITY &&
            session.headers[LobbyDiscovery.PROBE_HEADER.lowercase()] == "1"
        if (!isDiscoveryProbe) LobbyServerService.noteActivity()
        val response = try {
            when {
                webdavOnly -> serveWebdav(session, rawPath)
                rawPath.startsWith("${LobbyApi.ROOT}/") -> transferHandler.handle(session, rawPath)
                else -> serveWebdav(session, rawPath)
            }
        } catch (e: IllegalArgumentException) {
            textResponse(Response.Status.BAD_REQUEST, e.message ?: "Bad request")
        } catch (e: Exception) {
            textResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Server error")
        }
        // Same-device discovery probes must not keep the auto-off idle timer alive.
        return if (isDiscoveryProbe) {
            response.withCommonHeaders()
        } else {
            response.withCommonHeaders().trackStreamActivity()
        }
    }

    /**
     * Large downloads and streamed responses can outlive the request itself, so
     * every read also refreshes the service idle timer.
     */
    private fun Response.trackStreamActivity(): Response {
        val source = data ?: return this
        data = object : FilterInputStream(source) {
            override fun read(): Int {
                LobbyServerService.noteActivity()
                return super.read()
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                LobbyServerService.noteActivity()
                return super.read(buffer, offset, length)
            }
        }
        return this
    }

    private fun serveWebdav(session: IHTTPSession, rawPath: String): Response {
        if (!LobbyServerService.webdavEnabled) {
            return textResponse(
                Response.Status.FORBIDDEN,
                "WebDAV browser mode is disabled. Enable it on LoBBY Home or Settings."
            )
        }
        val blocked = webdavBlockProvider()
        if (blocked != null) {
            return textResponse(Response.Status.SERVICE_UNAVAILABLE, blocked)
        }
        if (webdavAuth != null &&
            session.method != Method.OPTIONS &&
            !webdavAuth.allows(session.headers["authorization"])
        ) {
            return NanoHTTPD.newFixedLengthResponse(
                Response.Status.UNAUTHORIZED,
                "text/plain",
                "Sign in to use the LoBBY browser endpoint."
            ).apply {
                addHeader("WWW-Authenticate", "Basic realm=\"LoBBY WebDAV\", charset=\"UTF-8\"")
            }
        }
        return webdavHandler.handle(session, rawPath)
    }

    private fun Response.withCommonHeaders(): Response = apply {
        // The bundled browser UI is served from the same origin. Do not grant
        // arbitrary websites access to the LAN share or native API.
        addHeader("Cross-Origin-Resource-Policy", "same-origin")
        addHeader("Referrer-Policy", "no-referrer")
        addHeader("DAV", "1")
        addHeader("X-Content-Type-Options", "nosniff")
    }

    fun pendingPairRequests(): List<PairingRequestUi> = transferHandler.pendingPairRequests()

    fun decideTransferLocally(id: String, accept: Boolean): String =
        transferHandler.decideTransferLocally(id, accept)

    fun setTransferPaused(id: String, paused: Boolean): String =
        transferHandler.setTransferPaused(id, paused)

    fun decidePairingLocally(nonce: String, accept: Boolean): String =
        transferHandler.decidePairingLocally(nonce, accept)

    internal fun pendingTransfers(): List<IncomingTransferInfo> = transferHandler.pendingTransfers()

    fun updateSelectedInterface(interfaceId: String) {
        webdavHandler.updateSelectedInterface(interfaceId)
    }
}
