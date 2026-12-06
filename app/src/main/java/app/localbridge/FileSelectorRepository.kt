package app.localbridge

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import app.localbridge.shared.screens.FileSelectorBreadcrumb
import app.localbridge.shared.screens.FileSelectorNode
import java.io.File
import java.util.ArrayDeque

/**
 * Represents the active folder being browsed inside [app.localbridge.shared.screens.FileSelectorSheet].
 */
internal sealed interface BrowseLocation {
    data class LocalFile(val dir: File, val root: File) : BrowseLocation

    data class SafCrumb(val uri: Uri, val label: String, val doc: DocumentFile)

    data class SafTree(
        val rootUri: Uri,
        val currentDoc: DocumentFile,
        val trail: List<SafCrumb>
    ) : BrowseLocation
}

/**
 * Selected file or folder entry tracked across folder navigation inside the unified selector.
 */
internal sealed interface SelectedSelectorEntry {
    val id: String

    data class Local(val file: File) : SelectedSelectorEntry {
        override val id: String get() = file.absolutePath
    }

    data class Saf(
        val uri: Uri,
        val name: String,
        val isFolder: Boolean,
        val mimeType: String,
        val sizeBytes: Long,
        val doc: DocumentFile? = null
    ) : SelectedSelectorEntry {
        override val id: String get() = uri.toString()
    }
}

internal data class DirectoryListing(
    val nodes: List<FileSelectorNode>,
    val entriesById: Map<String, SelectedSelectorEntry>,
    val breadcrumbs: List<FileSelectorBreadcrumb>
)

internal object FileSelectorRepository {
    private const val MAX_STAT_FILES_PER_FOLDER = 250

    fun defaultLocalLocation(): BrowseLocation.LocalFile {
        val root = Environment.getExternalStorageDirectory()
        return BrowseLocation.LocalFile(dir = root, root = root)
    }

    fun listDirectory(context: Context, location: BrowseLocation): DirectoryListing {
        return when (location) {
            is BrowseLocation.LocalFile -> listLocalDirectory(location)
            is BrowseLocation.SafTree -> listSafDirectory(context, location)
        }
    }

    fun navigateUp(location: BrowseLocation): BrowseLocation? {
        return when (location) {
            is BrowseLocation.LocalFile -> {
                if (location.dir.absolutePath == location.root.absolutePath) {
                    null
                } else {
                    val parent = location.dir.parentFile ?: return null
                    if (parent.absolutePath.length < location.root.absolutePath.length) null
                    else location.copy(dir = parent)
                }
            }
            is BrowseLocation.SafTree -> {
                if (location.trail.size <= 1) return null
                val newTrail = location.trail.dropLast(1)
                location.copy(currentDoc = newTrail.last().doc, trail = newTrail)
            }
        }
    }

    fun openBreadcrumb(location: BrowseLocation, crumbId: String): BrowseLocation? {
        return when (location) {
            is BrowseLocation.LocalFile -> {
                val target = File(crumbId)
                if (target.exists() && target.isDirectory) location.copy(dir = target) else null
            }
            is BrowseLocation.SafTree -> {
                val idx = location.trail.indexOfFirst { it.uri.toString() == crumbId }
                if (idx < 0) return null
                val newTrail = location.trail.subList(0, idx + 1)
                location.copy(currentDoc = newTrail.last().doc, trail = newTrail)
            }
        }
    }

    fun openChildFolder(location: BrowseLocation, entry: SelectedSelectorEntry): BrowseLocation? {
        return when {
            location is BrowseLocation.LocalFile && entry is SelectedSelectorEntry.Local && entry.file.isDirectory -> {
                location.copy(dir = entry.file)
            }
            location is BrowseLocation.SafTree && entry is SelectedSelectorEntry.Saf && entry.isFolder -> {
                val childDoc = entry.doc
                    ?: location.currentDoc.listFiles().firstOrNull { it.uri == entry.uri }
                    ?: return null
                location.copy(
                    currentDoc = childDoc,
                    trail = location.trail + BrowseLocation.SafCrumb(entry.uri, entry.name, childDoc)
                )
            }
            else -> null
        }
    }

    fun expandSelectionToSharedItems(
        context: Context,
        entries: Collection<SelectedSelectorEntry>
    ): List<SharedItem> {
        val result = mutableListOf<SharedItem>()
        for (entry in entries) {
            when (entry) {
                is SelectedSelectorEntry.Local -> expandLocalEntry(entry.file, result)
                is SelectedSelectorEntry.Saf -> expandSafEntry(context, entry, result)
            }
        }
        return result.distinctBy { it.uri.toString() }
    }

    private fun listLocalDirectory(location: BrowseLocation.LocalFile): DirectoryListing {
        val rawChildren = location.dir.listFiles()
            ?.filter { !it.name.startsWith(".") && (it.isDirectory || it.isFile) }
            .orEmpty()
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))

        val entriesById = LinkedHashMap<String, SelectedSelectorEntry>(rawChildren.size)
        val nodes = rawChildren.map { file ->
            val id = file.absolutePath
            entriesById[id] = SelectedSelectorEntry.Local(file)
            if (file.isDirectory) {
                val (count, size) = measureFolderShallow(file)
                FileSelectorNode(
                    id = id,
                    name = file.name,
                    isFolder = true,
                    sizeBytes = size,
                    itemCount = count,
                    typeLabel = "Folder",
                    mimeType = "inode/directory",
                    lastModified = file.lastModified()
                )
            } else {
                val mime = inferMimeType(file.name)
                FileSelectorNode(
                    id = id,
                    name = file.name,
                    isFolder = false,
                    sizeBytes = file.length(),
                    itemCount = 0,
                    typeLabel = friendlyFileTypeLabel(file.name, mime),
                    mimeType = mime,
                    lastModified = file.lastModified()
                )
            }
        }

        val breadcrumbs = buildLocalBreadcrumbs(location.dir, location.root)
        return DirectoryListing(nodes = nodes, entriesById = entriesById, breadcrumbs = breadcrumbs)
    }

    private fun listSafDirectory(context: Context, location: BrowseLocation.SafTree): DirectoryListing {
        val rawChildren = location.currentDoc.listFiles()
            .filter { !(it.name ?: "").startsWith(".") }
            .sortedWith(compareBy<DocumentFile>({ !it.isDirectory }, { (it.name ?: "").lowercase() }))

        val entriesById = LinkedHashMap<String, SelectedSelectorEntry>(rawChildren.size)
        val nodes = rawChildren.mapNotNull { doc ->
            val name = doc.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val uri = doc.uri
            val id = uri.toString()
            val isFolder = doc.isDirectory
            val mime = if (isFolder) "inode/directory" else (doc.type ?: inferMimeType(name))
            val size = if (isFolder) -1L else doc.length()
            val childCount = if (isFolder) doc.listFiles().size else 0

            entriesById[id] = SelectedSelectorEntry.Saf(
                uri = uri,
                name = name,
                isFolder = isFolder,
                mimeType = mime,
                sizeBytes = size,
                doc = doc
            )
            FileSelectorNode(
                id = id,
                name = name,
                isFolder = isFolder,
                sizeBytes = size,
                itemCount = childCount,
                typeLabel = if (isFolder) "Folder" else friendlyFileTypeLabel(name, mime),
                mimeType = mime,
                lastModified = doc.lastModified()
            )
        }

        val breadcrumbs = location.trail.map { crumb ->
            FileSelectorBreadcrumb(id = crumb.uri.toString(), label = crumb.label)
        }
        return DirectoryListing(nodes = nodes, entriesById = entriesById, breadcrumbs = breadcrumbs)
    }

    private fun buildLocalBreadcrumbs(dir: File, root: File): List<FileSelectorBreadcrumb> {
        val crumbs = mutableListOf<FileSelectorBreadcrumb>()
        var cursor: File? = dir
        val rootPath = root.absolutePath
        while (cursor != null && cursor.absolutePath.length >= rootPath.length) {
            val label = if (cursor.absolutePath == rootPath) "Internal Storage" else cursor.name
            crumbs.add(FileSelectorBreadcrumb(id = cursor.absolutePath, label = label))
            if (cursor.absolutePath == rootPath) break
            cursor = cursor.parentFile
        }
        return crumbs.reversed()
    }

    private fun measureFolderShallow(dir: File): Pair<Int, Long> {
        val direct = dir.listFiles()?.filter { !it.name.startsWith(".") }.orEmpty()
        val directCount = direct.size
        var totalSize = 0L
        var scanned = 0
        val queue = ArrayDeque<File>()
        for (child in direct) {
            if (child.isFile) {
                totalSize += child.length()
                scanned++
            } else if (child.isDirectory) {
                queue.add(child)
            }
        }
        while (queue.isNotEmpty() && scanned < MAX_STAT_FILES_PER_FOLDER) {
            val next = queue.removeFirst()
            val nested = next.listFiles()?.filter { !it.name.startsWith(".") }.orEmpty()
            for (item in nested) {
                if (item.isFile) {
                    totalSize += item.length()
                    scanned++
                    if (scanned >= MAX_STAT_FILES_PER_FOLDER) break
                } else if (item.isDirectory) {
                    queue.add(item)
                }
            }
        }
        return directCount to totalSize
    }

    private fun expandLocalEntry(file: File, out: MutableList<SharedItem>) {
        if (!file.exists()) return
        if (file.isFile && file.canRead()) {
            val safeName = sanitizeName(file.name)
            out.add(SharedItem(Uri.fromFile(file), safeName, inferMimeType(safeName), file.length()))
            return
        }
        if (file.isDirectory) {
            val stack = ArrayDeque<File>()
            stack.add(file)
            while (stack.isNotEmpty()) {
                val current = stack.removeFirst()
                val children = current.listFiles()
                    ?.filter { !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase() }
                    .orEmpty()
                for (child in children) {
                    if (child.isDirectory) {
                        stack.add(child)
                    } else if (child.isFile && child.canRead()) {
                        val safeName = sanitizeName(child.name)
                        out.add(SharedItem(Uri.fromFile(child), safeName, inferMimeType(safeName), child.length()))
                    }
                }
            }
        }
    }

    private fun expandSafEntry(
        context: Context,
        entry: SelectedSelectorEntry.Saf,
        out: MutableList<SharedItem>
    ) {
        if (!entry.isFolder) {
            val safeName = sanitizeName(entry.name)
            out.add(SharedItem(entry.uri, safeName, entry.mimeType, entry.sizeBytes))
            return
        }
        val rootDoc = entry.doc ?: DocumentFile.fromTreeUri(context, entry.uri) ?: return
        val stack = ArrayDeque<DocumentFile>()
        stack.add(rootDoc)
        while (stack.isNotEmpty()) {
            val current = stack.removeFirst()
            for (child in current.listFiles()) {
                val name = child.name?.takeIf { it.isNotBlank() && !it.startsWith(".") } ?: continue
                if (child.isDirectory) {
                    stack.add(child)
                } else if (child.isFile) {
                    val safeName = sanitizeName(name)
                    val mime = child.type ?: inferMimeType(safeName)
                    out.add(SharedItem(child.uri, safeName, mime, child.length()))
                }
            }
        }
    }

    private fun sanitizeName(raw: String): String {
        return raw.replace("/", "_").replace("\\", "_")
            .takeUnless { it == "." || it == ".." }
            .orEmpty()
            .ifBlank { "shared-file" }
    }

    private fun inferMimeType(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "apk") return "application/vnd.android.package-archive"
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun friendlyFileTypeLabel(name: String, mimeType: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext == "apk" -> "Android app"
            mimeType == "application/pdf" || ext == "pdf" -> "PDF document"
            ext == "txt" -> "Text file"
            ext == "md" -> "Markdown file"
            ext == "json" -> "JSON file"
            ext == "zip" || ext == "rar" || ext == "7z" || ext == "tar" || ext == "gz" -> "Archive"
            mimeType.startsWith("image/") -> "Image"
            mimeType.startsWith("video/") -> "Video"
            mimeType.startsWith("audio/") -> "Audio"
            mimeType.startsWith("text/") -> "Text document"
            ext.isNotBlank() -> "${ext.uppercase()} file"
            else -> "File"
        }
    }
}
