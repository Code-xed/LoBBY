package app.localbridge.shared.updater

/** Semantic version with prerelease identifiers ordered per SemVer 2.0 precedence. */
internal data class SemanticVersion(
    val major: Long,
    val minor: Long,
    val patch: Long,
    val prerelease: List<String>
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        val majorDiff = major.compareTo(other.major)
        if (majorDiff != 0) return majorDiff
        val minorDiff = minor.compareTo(other.minor)
        if (minorDiff != 0) return minorDiff
        val patchDiff = patch.compareTo(other.patch)
        if (patchDiff != 0) return patchDiff

        val leftPre = prerelease
        val rightPre = other.prerelease
        if (leftPre.isEmpty() && rightPre.isEmpty()) return 0
        if (leftPre.isEmpty()) return 1
        if (rightPre.isEmpty()) return -1

        val common = minOf(leftPre.size, rightPre.size)
        for (i in 0 until common) {
            val order = compareIdentifier(leftPre[i], rightPre[i])
            if (order != 0) return order
        }
        return leftPre.size.compareTo(rightPre.size)
    }

    private fun compareIdentifier(left: String, right: String): Int {
        val leftNumber = left.all { it.isDigit() }
        val rightNumber = right.all { it.isDigit() }
        return when {
            leftNumber && rightNumber -> {
                val a = left.trimStart('0').ifEmpty { "0" }
                val b = right.trimStart('0').ifEmpty { "0" }
                if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)
            }
            leftNumber -> -1
            rightNumber -> 1
            else -> left.compareTo(right)
        }
    }
}

internal object VersionUtils {
    private val releaseTagPattern = Regex(
        "^(\\d+)\\.(\\d+)\\.(\\d+)" +
            "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?" +
            "(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?$"
    )

    fun normalize(raw: String?): String =
        if (raw.isNullOrBlank()) "" else raw.trim().removePrefix("v").removePrefix("V")

    fun parse(raw: String?): SemanticVersion? {
        val candidate = normalize(raw)
        val groups = releaseTagPattern.matchEntire(candidate)?.groupValues ?: return null
        val major = groups[1].toLongOrNull() ?: return null
        val minor = groups[2].toLongOrNull() ?: return null
        val patch = groups[3].toLongOrNull() ?: return null
        val pre = groups[4].takeIf { it.isNotEmpty() }?.split('.') ?: emptyList()
        return SemanticVersion(major, minor, patch, pre)
    }

    fun isPrerelease(raw: String?): Boolean = parse(raw)?.prerelease?.isNotEmpty() == true

    fun isRemoteNewer(remote: String?, local: String?): Boolean {
        val remoteVersion = parse(remote) ?: return false
        val localVersion = parse(local) ?: return false
        return remoteVersion > localVersion
    }

    /**
     * Ordering used by the all-releases channel: numeric components decide the
     * winner, and if either side is not semver, any changed label counts as new.
     */
    fun isRemoteNewerLegacy(remote: String?, local: String?): Boolean {
        val remoteParts = legacyParts(remote)
        val localParts = legacyParts(local)
        if (remoteParts == null || localParts == null) {
            val remoteLabel = normalize(remote)
            val localLabel = normalize(local)
            return remoteLabel.isNotBlank() && localLabel.isNotBlank() && remoteLabel != localLabel
        }
        val count = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until count) {
            val remotePart = remoteParts.getOrElse(i) { 0 }
            val localPart = localParts.getOrElse(i) { 0 }
            if (remotePart != localPart) return remotePart > localPart
        }
        return false
    }

    private fun legacyParts(raw: String?): List<Int>? {
        val value = normalize(raw)
        if (value.isBlank()) return null
        val parts = value.split('.', '-', '_')
            .filter { it.isNotBlank() }
            .mapNotNull { token -> token.takeWhile { it.isDigit() }.toIntOrNull() }
        return parts.takeIf { it.isNotEmpty() }
    }
}
