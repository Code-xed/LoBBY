package app.localbridge.server

import android.content.Context
import app.localbridge.LobbyNotifications
import app.localbridge.shared.core.LobbyHttpLimits
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal fun textResponse(status: Response.Status, message: String): Response =
    NanoHTTPD.newFixedLengthResponse(status, "text/plain; charset=utf-8", message)

internal fun jsonResponse(value: JSONObject): Response =
    NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())

internal fun jsonResponse(value: JSONArray): Response =
    NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())

internal fun errorResponse(status: Response.Status, message: String): Response =
    NanoHTTPD.newFixedLengthResponse(status, "application/json; charset=utf-8", JSONObject().put("error", message).toString())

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
    val postData = parsed["postData"]
    if (!postData.isNullOrBlank()) {
        if (postData.toByteArray(Charsets.UTF_8).size.toLong() > LobbyHttpLimits.MAX_JSON_BODY_BYTES) {
            throw IllegalArgumentException("Request body is too large")
        }
        return JSONObject(postData)
    }

    val bodyPath = parsed["content"] ?: throw IllegalArgumentException("Missing request body")
    val bodyFile = File(bodyPath)
    return try {
        if (bodyFile.length() > LobbyHttpLimits.MAX_JSON_BODY_BYTES) {
            throw IllegalArgumentException("Request body is too large")
        }
        JSONObject(bodyFile.readText(Charsets.UTF_8))
    } finally {
        bodyFile.delete()
    }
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
