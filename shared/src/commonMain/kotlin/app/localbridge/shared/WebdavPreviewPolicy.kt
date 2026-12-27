package app.localbridge.shared

/** Loopback origin for the in-app WebDAV preview WebView. */
data class WebdavPreviewOrigin(
    val scheme: String,
    val host: String,
    val port: Int
)

/**
 * Navigation and origin rules for the in-app WebDAV preview WebView.
 *
 * The offline preview may only navigate inside bundled `webdav` assets, and
 * the live preview may only navigate within its own loopback origin. This
 * keeps hash routes and same-origin downloads working while blocking external
 * pages, alternate schemes, lookalike hosts, and asset path traversal.
 */
object WebdavPreviewPolicy {
    const val OFFLINE_ASSET_BASE_URL = "file:///android_asset/webdav/"
    private val INTERFACE_ID = Regex("[A-Za-z0-9_-]{1,64}")
    private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "[::1]")

    fun offlineAssetUrl(interfaceId: String): String? {
        val id = interfaceId.trim()
        if (!INTERFACE_ID.matches(id)) return null
        return "$OFFLINE_ASSET_BASE_URL$id/index.html"
    }

    /** Parses the loopback origin of a live WebDAV preview URL. */
    fun parseServerOrigin(url: String): WebdavPreviewOrigin? {
        val origin = parseOrigin(url) ?: return null
        if (origin.host !in LOOPBACK_HOSTS) return null
        return origin
    }

    /** True only for destinations the preview WebView is allowed to navigate to. */
    fun isAllowedNavigation(previewUrl: String, requestedUrl: String): Boolean {
        val requested = requestedUrl.trim()
        if (requested.isEmpty() || hasUnsafeCharacters(requested)) return false
        if (previewUrl.startsWith(OFFLINE_ASSET_BASE_URL)) {
            val previewPath = allowedAssetPath(previewUrl) ?: return false
            val requestedPath = allowedAssetPath(requested) ?: return false
            return isAllowedAssetTransition(previewPath, requestedPath)
        }
        val expected = parseServerOrigin(previewUrl) ?: return false
        val candidate = if (requested.startsWith("blob:", ignoreCase = true)) {
            requested.substring("blob:".length)
        } else {
            requested
        }
        val actual = parseServerOrigin(candidate) ?: return false
        return sameOrigin(expected, actual)
    }

    private fun sameOrigin(a: WebdavPreviewOrigin, b: WebdavPreviewOrigin): Boolean =
        a.scheme == b.scheme && a.host == b.host && a.port == b.port

    private fun allowedAssetPath(url: String): String? {
        if (!url.startsWith(OFFLINE_ASSET_BASE_URL)) return null
        val path = url.substring(OFFLINE_ASSET_BASE_URL.length)
            .substringBefore('#')
            .substringBefore('?')
            .removeSuffix("/")
        if (path.isEmpty() || path.startsWith("/") || '%' in path) return null
        if (path.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return path
    }

    private fun isAllowedAssetTransition(previewPath: String, requestedPath: String): Boolean {
        val previewInterface = previewPath.substringBefore('/')
        val requestedSegments = requestedPath.split('/')
        if (requestedSegments.first() == previewInterface) return true
        // Cross-interface navigation is limited to nested static assets; sibling
        // interface roots and their HTML entry points stay unreachable.
        return requestedSegments.size >= 3
    }

    private fun parseOrigin(url: String): WebdavPreviewOrigin? {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || hasUnsafeCharacters(trimmed)) return null
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = trimmed.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return null
        val afterScheme = trimmed.substring(schemeEnd + 3)
        val authorityEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let {
            if (it < 0) afterScheme.length else it
        }
        val authority = afterScheme.substring(0, authorityEnd)
        if (authority.isEmpty() || '@' in authority) return null
        val host: String
        val portText: String
        if (authority.startsWith("[")) {
            val closing = authority.indexOf(']')
            if (closing <= 1) return null
            host = authority.substring(0, closing + 1).lowercase()
            val rest = authority.substring(closing + 1)
            if (!rest.startsWith(":")) return null
            portText = rest.substring(1)
        } else {
            val colon = authority.lastIndexOf(':')
            if (colon <= 0) return null
            host = authority.substring(0, colon).lowercase()
            portText = authority.substring(colon + 1)
            if (host.isEmpty() || ':' in host) return null
        }
        if (portText.isEmpty() || portText.length > 5 || portText.any { it !in '0'..'9' }) return null
        val port = portText.toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return WebdavPreviewOrigin(scheme, host, port)
    }

    private fun hasUnsafeCharacters(url: String): Boolean =
        url.any { it <= ' ' || it == '\u007f' || it == '\\' }
}
