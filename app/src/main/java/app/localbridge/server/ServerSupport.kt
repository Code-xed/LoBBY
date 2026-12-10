package app.localbridge.server

import android.content.Context
import app.localbridge.LobbyNotifications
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

internal fun readJsonBody(session: IHTTPSession): JSONObject {
    val parsed = HashMap<String, String>()
    session.parseBody(parsed)

    // NanoHTTPD stores raw POST bodies (including application/json) under
    // "postData". The "content" entry is used for PUT bodies saved to a
    // temporary file. Treating every POST as "content" caused valid JSON
    // transfer and pairing requests to fail with "Missing request body".
    val postData = parsed["postData"]
    if (!postData.isNullOrBlank()) return JSONObject(postData)

    val bodyPath = parsed["content"] ?: throw IllegalArgumentException("Missing request body")
    val bodyFile = File(bodyPath)
    return try {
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

internal fun formatTransferBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}
