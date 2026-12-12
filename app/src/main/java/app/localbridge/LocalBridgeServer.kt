package app.localbridge

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.localbridge.server.NativeTransferHandler
import app.localbridge.server.WebdavRequestHandler
import app.localbridge.server.textResponse
import app.localbridge.shared.core.LobbyApi
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.File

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
    port: Int = 8765,
    private val recordHistory: Boolean = true,
    private val suppressNotifications: Boolean = false,
    private val webdavTreeUri: Uri? = null,
    selectedWebdavFileRoot: File? = null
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
        sharedFileRoot = sharedFileRoot,
        sharedRoot = sharedRoot,
        recordHistory = recordHistory,
        suppressNotifications = suppressNotifications,
        onTransferChanged = onTransferChanged,
        extraActiveTransfers = { webdavHandler.activeUploads() }
    )

    override fun serve(session: IHTTPSession): Response {
        return try {
            val rawPath = session.uri.substringBefore('?')
            when {
                rawPath.startsWith("${LobbyApi.ROOT}/") -> transferHandler.handle(session, rawPath)
                !LobbyServerService.webdavEnabled -> textResponse(
                    Response.Status.FORBIDDEN,
                    "WebDAV browser mode is disabled. Enable it on LoBBY Home or Settings."
                )
                else -> webdavHandler.handle(session, rawPath)
            }.withCommonHeaders()
        } catch (e: IllegalArgumentException) {
            textResponse(Response.Status.BAD_REQUEST, e.message ?: "Bad request").withCommonHeaders()
        } catch (e: Exception) {
            textResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Server error").withCommonHeaders()
        }
    }

    private fun Response.withCommonHeaders(): Response = apply {
        addHeader("Access-Control-Allow-Origin", "*")
        addHeader("Access-Control-Allow-Methods", "GET, POST, PUT, HEAD, DELETE, OPTIONS")
        addHeader("Access-Control-Allow-Headers", "Content-Type, Range, If-Range, Depth, X-Chunk-Index, X-Chunk-Size, X-LoBBY-Session")
        addHeader("Access-Control-Expose-Headers", "Accept-Ranges, Content-Length, Content-Range, ETag")
        addHeader("DAV", "1")
        addHeader("X-Content-Type-Options", "nosniff")
    }

    fun pendingPairRequests(): List<JSONObject> = transferHandler.pendingPairRequests()

    fun decideTransferLocally(id: String, accept: Boolean): String =
        transferHandler.decideTransferLocally(id, accept)

    fun decidePairingLocally(nonce: String, accept: Boolean): String =
        transferHandler.decidePairingLocally(nonce, accept)

    internal fun pendingTransfers(): List<IncomingTransferInfo> = transferHandler.pendingTransfers()

    fun updateSelectedInterface(interfaceId: String) {
        webdavHandler.updateSelectedInterface(interfaceId)
    }
}
