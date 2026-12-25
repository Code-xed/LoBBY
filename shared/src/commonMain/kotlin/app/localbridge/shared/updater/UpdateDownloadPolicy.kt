package app.localbridge.shared.updater

/**
 * Boundary checks for update metadata and downloads. Release JSON and redirect
 * responses are untrusted input: only HTTPS GitHub release endpoints may be
 * contacted, responses and installers are size-capped, and installer names
 * must match the platform's expected package extensions.
 */
internal object UpdateDownloadPolicy {
    const val MAX_RESPONSE_BYTES: Long = 4L * 1024L * 1024L
    const val MAX_UPDATE_BYTES: Long = 512L * 1024L * 1024L
    const val MAX_REDIRECTS: Int = 5

    private data class ParsedHttpsUrl(val host: String, val path: String)

    fun isAllowedReleaseAssetUrl(url: String, owner: String, repo: String): Boolean {
        if (owner.isBlank() || repo.isBlank()) return false
        val parsed = parseHttpsUrl(url) ?: return false
        if (!parsed.host.equals("github.com", ignoreCase = true)) return false
        val expectedPath = "/$owner/$repo/releases/download/"
        if (!parsed.path.startsWith(expectedPath)) return false
        val remainder = parsed.path.removePrefix(expectedPath)
        val parts = remainder.split('/')
        return parts.size >= 2 && parts.none { it.isEmpty() || it == "." || it == ".." }
    }

    fun isAllowedRedirectUrl(url: String, owner: String, repo: String): Boolean {
        val parsed = parseHttpsUrl(url) ?: return false
        val host = parsed.host.lowercase()
        if (host == "github.com") return isAllowedReleaseAssetUrl(url, owner, repo)
        val suffix = ".githubusercontent.com"
        if (!host.endsWith(suffix)) return false
        val subdomain = host.removeSuffix(suffix)
        return subdomain.isNotEmpty() &&
            !subdomain.contains('.') &&
            subdomain.all { it.isLetterOrDigit() || it == '-' } &&
            !subdomain.startsWith("-") &&
            !subdomain.endsWith("-")
    }

    fun isAllowedAssetName(name: String, selector: AppUpdateAssetSelector): Boolean =
        isAllowedFileName(name, selector.fileExtensions)

    fun isAllowedFileName(name: String, extensions: List<String>): Boolean {
        if (name.isBlank() || name.length > 200) return false
        if (name == "." || name == "..") return false
        if (name.any { it.code < 0x20 || it.code == 0x7f }) return false
        if (name.contains('/') || name.contains('\\')) return false
        if (extensions.isEmpty()) return false
        return extensions.any { extension ->
            extension.length > 1 &&
                extension.startsWith(".") &&
                name.length > extension.length &&
                name.endsWith(extension, ignoreCase = true)
        }
    }

    fun isAllowedExpectedSize(expectedSizeBytes: Long?): Boolean =
        expectedSizeBytes == null ||
            (expectedSizeBytes >= 1L && expectedSizeBytes <= MAX_UPDATE_BYTES)

    private fun parseHttpsUrl(raw: String): ParsedHttpsUrl? {
        if (raw.isEmpty() || raw.length > 2048) return null
        // Reject whitespace, control characters, and non-ASCII bytes outright.
        if (raw.any { it.code < 0x21 || it.code > 0x7e }) return null
        val prefix = "https://"
        if (!raw.startsWith(prefix, ignoreCase = true)) return null
        val rest = raw.substring(prefix.length)
        val slash = rest.indexOf('/')
        if (slash <= 0) return null
        val authority = rest.substring(0, slash)
        if (authority.contains('@')) return null
        if (authority.startsWith("[")) return null
        val colon = authority.indexOf(':')
        val host: String
        if (colon >= 0) {
            if (authority.indexOf(':', colon + 1) >= 0) return null
            if (authority.substring(colon + 1) != "443") return null
            host = authority.substring(0, colon)
        } else {
            host = authority
        }
        if (host.isEmpty() || host.length > 253) return null
        if (host.any { !(it.isLetterOrDigit() || it == '-' || it == '.') }) return null
        if (host.startsWith(".") || host.endsWith(".") || host.contains("..")) return null
        if (host.split('.').any { label ->
                label.isEmpty() || label.length > 63 || label.startsWith("-") || label.endsWith("-")
            }
        ) {
            return null
        }
        val path = rest.substring(slash)
        if (path.contains('?') || path.contains('#')) return null
        if (path.contains('\\') || path.contains("//")) return null
        return ParsedHttpsUrl(host = host, path = path)
    }
}
