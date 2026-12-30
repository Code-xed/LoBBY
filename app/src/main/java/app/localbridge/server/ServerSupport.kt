package app.localbridge.server

import android.content.Context
import app.localbridge.LobbyNotifications
import app.localbridge.shared.core.LobbyHttpLimits
import app.localbridge.shared.core.LobbyJsonIntegrity
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal fun textResponse(status: Response.Status, message: String): Response =
    NanoHTTPD.newFixedLengthResponse(status, "text/plain; charset=utf-8", message).apply {
        if (status.requestStatus !in 200..299) addHeader("Connection", "close")
    }

internal fun jsonResponse(value: JSONObject): Response =
    NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())

internal fun jsonResponse(value: JSONArray): Response =
    NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())

internal fun errorResponse(status: Response.Status, message: String): Response =
    NanoHTTPD.newFixedLengthResponse(status, "application/json; charset=utf-8", JSONObject().put("error", message).toString()).apply {
        // Error responses may be sent before a request body is consumed; do
        // not let the next keep-alive request be parsed from leftover bytes.
        addHeader("Connection", "close")
    }

internal fun parseContentLength(session: IHTTPSession): Long? {
    val header = session.headers["content-length"] ?: return null
    val declared = header.trim().toLongOrNull()
        ?: throw IllegalArgumentException("Invalid Content-Length")
    if (declared < 0L) throw IllegalArgumentException("Invalid Content-Length")
    return declared
}

internal fun readJsonBody(session: IHTTPSession): JSONObject {
    val declaredLength = parseContentLength(session)
    if (declaredLength != null && declaredLength > LobbyHttpLimits.MAX_JSON_BODY_BYTES) {
        throw IllegalArgumentException("Request body is too large")
    }
    val parsed = HashMap<String, String>()
    session.parseBody(parsed)

    // NanoHTTPD stores raw POST bodies (including application/json) under
    // "postData". The "content" entry is used for PUT bodies saved to a
    // temporary file. Treating every POST as "content" caused valid JSON
    // transfer and pairing requests to fail with "Missing request body".
    val raw = parsed["postData"]?.takeIf { it.isNotBlank() }?.also { postData ->
        if (postData.toByteArray(Charsets.UTF_8).size.toLong() > LobbyHttpLimits.MAX_JSON_BODY_BYTES) {
            throw IllegalArgumentException("Request body is too large")
        }
    } ?: run {
        val bodyPath = parsed["content"] ?: throw IllegalArgumentException("Missing request body")
        val bodyFile = File(bodyPath)
        try {
            if (bodyFile.length() > LobbyHttpLimits.MAX_JSON_BODY_BYTES) {
                throw IllegalArgumentException("Request body is too large")
            }
            bodyFile.readText(Charsets.UTF_8)
        } finally {
            bodyFile.delete()
        }
    }
    LobbyJsonIntegrity.validateUniqueObjectKeys(raw)
    return JSONObject(raw)
}

internal fun showServerNotification(
    context: Context,
    suppressNotifications: Boolean,
    id: Int,
    title: String,
    text: String,
    transferId: String? = null,
    openInbox: Boolean = transferId != null,
    previewCandidates: List<LobbyNotifications.PreviewCandidate> = emptyList()
) {
    if (!suppressNotifications) {
        LobbyNotifications.show(context, id, title, text, transferId, openInbox, previewCandidates)
    }
}
