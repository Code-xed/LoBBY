package app.localbridge.shared

/** Destination carried by a supported Direct P2P deep link. */
enum class RemoteP2pLinkKind {
    PAIR,
    FILE
}

const val REMOTE_P2P_PAIR_PREFIX = "lobby-pair-v1:"
const val REMOTE_P2P_FILE_PREFIX = "lobby-file-v1:"

private const val OFFICIAL_LINK_HOST = "code-xed.github.io"
private const val OFFICIAL_PAIR_PATH = "/LoBBY/pair"
private const val OFFICIAL_FILE_PATH = "/LoBBY/file"
private const val MAX_PAIR_TOKEN_CHARS = 8 * 1024
private const val MAX_FILE_TOKEN_CHARS = 4 * 1024 * 1024

/**
 * Classifies links accepted by Android's Direct P2P intent filters. Only the
 * `lobby://pair` / `lobby://file` app links and the official HTTPS redirect
 * pages are recognized; lookalike hosts and path prefixes are rejected.
 */
fun parseRemoteP2pLinkKind(raw: String): RemoteP2pLinkKind? {
    val trimmed = raw.trim()
    val schemeEnd = trimmed.indexOf("://")
    if (schemeEnd <= 0) return null
    val scheme = trimmed.substring(0, schemeEnd).lowercase()
    val afterScheme = trimmed.substring(schemeEnd + 3)
    val authorityEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let {
        if (it < 0) afterScheme.length else it
    }
    val authority = afterScheme.substring(0, authorityEnd)
    if (scheme == "lobby") {
        return when (authority.lowercase()) {
            "pair" -> RemoteP2pLinkKind.PAIR
            "file" -> RemoteP2pLinkKind.FILE
            else -> null
        }
    }
    if (scheme != "https" || !authority.equals(OFFICIAL_LINK_HOST, ignoreCase = true)) return null
    val tail = afterScheme.substring(authorityEnd)
    val path = tail.substringBefore('?').substringBefore('#')
    return when {
        isExactSegmentPath(path, OFFICIAL_PAIR_PATH) -> RemoteP2pLinkKind.PAIR
        isExactSegmentPath(path, OFFICIAL_FILE_PATH) -> RemoteP2pLinkKind.FILE
        else -> null
    }
}

private fun isExactSegmentPath(path: String, base: String): Boolean =
    path == base || path.startsWith("$base/")

/**
 * Extracts a raw `lobby-pair-v1:` or `lobby-file-v1:` token from either a
 * direct token string, a shared message, a `lobby://pair|file` link, or an
 * official `https://code-xed.github.io/LoBBY/pair|file/#token=...` URL.
 *
 * The returned token is bounded to the protocol limit plus a rejection
 * sentinel and contains only hex characters after the expected prefix, so
 * surrounding punctuation or message text cannot be smuggled into the FFI.
 */
fun extractRemoteP2pToken(raw: String, expectedPrefix: String): String {
    val trimmed = raw.trim()
    val maxTokenChars = expectedPrefix.length +
        (if (expectedPrefix == REMOTE_P2P_PAIR_PREFIX) MAX_PAIR_TOKEN_CHARS else MAX_FILE_TOKEN_CHARS) +
        1
    tokenAt(trimmed, 0, expectedPrefix, maxTokenChars)?.let { return it }
    if (parseRemoteP2pLinkKind(trimmed) != null) {
        val blocks = listOf(
            trimmed.substringAfter('#', ""),
            trimmed.substringAfter('?', "").substringBefore('#')
        )
        for (block in blocks) {
            if (block.isEmpty()) continue
            for (part in block.split('&')) {
                if (part.substringBefore('=') != "token") continue
                val value = percentDecode(part.substringAfter('=', ""))
                tokenAt(value, 0, expectedPrefix, maxTokenChars)?.let { return it }
            }
        }
    }
    val index = trimmed.indexOf(expectedPrefix)
    if (index >= 0) {
        tokenAt(trimmed, index, expectedPrefix, maxTokenChars)?.let { return it }
    }
    return trimmed
}

private fun tokenAt(value: String, index: Int, expectedPrefix: String, maxTokenChars: Int): String? {
    if (!value.startsWith(expectedPrefix, index)) return null
    val limit = minOf(value.length, index + maxTokenChars)
    var end = index + expectedPrefix.length
    while (end < limit && isHexTokenChar(value[end])) end++
    // Keep one extra hex digit beyond a protocol limit so the FFI rejects
    // oversized tokens instead of silently truncating them to a valid token.
    if (end == limit && end < value.length && isHexTokenChar(value[end])) end++
    return value.substring(index, end)
}

private fun isHexTokenChar(char: Char): Boolean =
    char in '0'..'9' || char in 'a'..'f' || char in 'A'..'F'

private fun percentDecode(value: String): String {
    if ('%' !in value) return value
    val output = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 2 < value.length) {
            val high = hexNibble(value[index + 1])
            val low = hexNibble(value[index + 2])
            if (high >= 0 && low >= 0) {
                output.append(((high shl 4) or low).toChar())
                index += 3
                continue
            }
        }
        output.append(char)
        index++
    }
    return output.toString()
}

private fun hexNibble(char: Char): Int = when (char) {
    in '0'..'9' -> char - '0'
    in 'a'..'f' -> char - 'a' + 10
    in 'A'..'F' -> char - 'A' + 10
    else -> -1
}
