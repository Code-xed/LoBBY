package app.localbridge.shared.core

import java.io.File
import java.nio.file.Files

/**
 * Filesystem containment helpers for transfer staging and checkpoint folders.
 * Paths are confined to a canonical direct parent and symlinks are rejected so
 * a manifest or local folder cannot redirect reads, truncation, or deletes.
 */
object LobbyFileSafety {
    fun isSymbolicLink(file: File): Boolean =
        try {
            Files.isSymbolicLink(file.toPath())
        } catch (_: Exception) {
            true
        }

    /** Returns a direct child path rooted at [root], rejecting traversal and symlinks. */
    fun directChild(root: File, name: String): File {
        require(
            name.isNotEmpty() &&
                name != "." &&
                name != ".." &&
                '/' !in name &&
                '\\' !in name &&
                '\u0000' !in name
        ) { "Unsafe path segment" }
        val canonicalRoot = root.canonicalFile
        val candidate = File(canonicalRoot, name)
        val canonicalCandidate = candidate.canonicalFile
        require(canonicalCandidate.parentFile == canonicalRoot && !isSymbolicLink(candidate)) {
            "Path escapes its root"
        }
        return candidate
    }

    fun isRegularFileOrAbsent(file: File): Boolean =
        !isSymbolicLink(file) && (!file.exists() || file.isFile)

    /** Validates or creates a regular direct child path for staging/temp files. */
    fun safeChildFile(root: File, name: String): File {
        val child = directChild(root, name)
        require(isRegularFileOrAbsent(child)) { "Staging path is not a regular file" }
        return child
    }

    /** Deletes a file tree without following symlinked directories. */
    fun deleteRecursivelyNoFollow(target: File): Boolean {
        if (isSymbolicLink(target)) return target.delete()
        if (!target.exists()) return true
        if (!target.isDirectory) return target.delete()
        val children = target.listFiles() ?: return false
        var allDeleted = true
        for (child in children) {
            if (!deleteRecursivelyNoFollow(child)) allDeleted = false
        }
        return target.delete() && allDeleted
    }
}
