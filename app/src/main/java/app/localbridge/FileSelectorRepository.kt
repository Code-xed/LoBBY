package app.localbridge

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.LruCache
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.documentfile.provider.DocumentFile
import app.localbridge.shared.screens.FileSelectorBreadcrumb
import app.localbridge.shared.screens.FileSelectorNode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap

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

internal data class SafRootShortcut(
    val uri: Uri,
    val label: String,
    val doc: DocumentFile
)

internal object FileSelectorRepository {
    private const val PREF_SAF_ROOTS = "saf_selector_roots"
    private const val INDEX_FILE_NAME = "file_selector_index.json"
    private const val MAX_CACHED_DIRS = 60

    private val listingCache = ConcurrentHashMap<String, DirectoryListing>()
    private val thumbnailCache = LruCache<String, ImageBitmap>(72)
    @Volatile
    private var diskWarmed = false

    fun defaultLocalLocation(): BrowseLocation.LocalFile {
        val root = Environment.getExternalStorageDirectory()
        return BrowseLocation.LocalFile(dir = root, root = root)
    }

    fun loadPersistedSafRoots(context: Context, prefs: SharedPreferences): List<SafRootShortcut> {
        val raw = prefs.getStringSet(PREF_SAF_ROOTS, emptySet()).orEmpty()
        if (raw.isEmpty()) return emptyList()
        val valid = mutableListOf<SafRootShortcut>()
        val keptUris = mutableSetOf<String>()
        for (uriString in raw) {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: continue
            val doc = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
            if (doc != null && doc.exists() && doc.isDirectory) {
                val label = doc.name?.takeIf { it.isNotBlank() } ?: "SAF Folder"
                valid.add(SafRootShortcut(uri = uri, label = label, doc = doc))
                keptUris.add(uriString)
            }
        }
        if (keptUris.size != raw.size) {
            prefs.edit().putStringSet(PREF_SAF_ROOTS, keptUris).apply()
        }
        return valid.sortedBy { it.label.lowercase() }
    }

    fun savePersistedSafRoot(prefs: SharedPreferences, uri: Uri) {
        val current = prefs.getStringSet(PREF_SAF_ROOTS, emptySet()).orEmpty().toMutableSet()
        if (current.add(uri.toString())) {
            prefs.edit().putStringSet(PREF_SAF_ROOTS, current).apply()
        }
    }

    fun warmCacheFromDisk(context: Context) {
        if (diskWarmed) return
        diskWarmed = true
        val indexFile = File(context.filesDir, INDEX_FILE_NAME)
        if (!indexFile.exists()) return
        try {
            val rootJson = JSONObject(indexFile.readText())
            val keys = rootJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val dirJson = rootJson.optJSONObject(key) ?: continue
                val nodesArr = dirJson.optJSONArray("nodes") ?: continue
                val crumbsArr = dirJson.optJSONArray("breadcrumbs") ?: JSONArray()
                val nodes = ArrayList<FileSelectorNode>(nodesArr.length())
                val entriesById = LinkedHashMap<String, SelectedSelectorEntry>(nodesArr.length())
                val isSaf = key.startsWith("saf:")
                for (i in 0 until nodesArr.length()) {
                    val obj = nodesArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
                    val isFolder = obj.optBoolean("isFolder", false)
                    val sizeBytes = obj.optLong("sizeBytes", -1L)
                    val itemCount = obj.optInt("itemCount", 0)
                    val typeLabel = obj.optString("typeLabel", "")
                    val mimeType = obj.optString("mimeType", "application/octet-stream")
                    val lastModified = obj.optLong("lastModified", 0L)
                    nodes.add(
                        FileSelectorNode(
                            id = id,
                            name = name,
                            isFolder = isFolder,
                            sizeBytes = sizeBytes,
                            itemCount = itemCount,
                            typeLabel = typeLabel,
                            mimeType = mimeType,
                            lastModified = lastModified
                        )
                    )
                    entriesById[id] = if (isSaf) {
                        SelectedSelectorEntry.Saf(
                            uri = Uri.parse(id),
                            name = name,
                            isFolder = isFolder,
                            mimeType = mimeType,
                            sizeBytes = sizeBytes
                        )
                    } else {
                        SelectedSelectorEntry.Local(File(id))
                    }
                }
                val breadcrumbs = ArrayList<FileSelectorBreadcrumb>(crumbsArr.length())
                for (i in 0 until crumbsArr.length()) {
                    val obj = crumbsArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val label = obj.optString("label")
                    if (id.isNotBlank() && label.isNotBlank()) {
                        breadcrumbs.add(FileSelectorBreadcrumb(id = id, label = label))
                    }
                }
                listingCache.putIfAbsent(key, DirectoryListing(nodes, entriesById, breadcrumbs))
            }
        } catch (_: Exception) {
        }
    }

    private fun saveCacheToDisk(context: Context) {
        try {
            val rootJson = JSONObject()
            val entries = listingCache.entries.take(MAX_CACHED_DIRS)
            for ((key, listing) in entries) {
                val nodesArr = JSONArray()
                for (node in listing.nodes) {
                    nodesArr.put(
                        JSONObject()
                            .put("id", node.id)
                            .put("name", node.name)
                            .put("isFolder", node.isFolder)
                            .put("sizeBytes", node.sizeBytes)
                            .put("itemCount", node.itemCount)
                            .put("typeLabel", node.typeLabel)
                            .put("mimeType", node.mimeType)
                            .put("lastModified", node.lastModified)
                    )
                }
                val crumbsArr = JSONArray()
                for (crumb in listing.breadcrumbs) {
                    crumbsArr.put(
                        JSONObject()
                            .put("id", crumb.id)
                            .put("label", crumb.label)
                    )
                }
                rootJson.put(
                    key,
                    JSONObject()
                        .put("nodes", nodesArr)
                        .put("breadcrumbs", crumbsArr)
                )
            }
            File(context.filesDir, INDEX_FILE_NAME).writeText(rootJson.toString())
        } catch (_: Exception) {
        }
    }

    fun cacheKey(location: BrowseLocation): String {
        return when (location) {
            is BrowseLocation.LocalFile -> "local:${location.dir.absolutePath}"
            is BrowseLocation.SafTree -> "saf:${location.currentDoc.uri}"
        }
    }

    fun getCachedListing(location: BrowseLocation): DirectoryListing? {
        return listingCache[cacheKey(location)]
    }

    fun clearCaches(context: Context, deleteDiskIndex: Boolean = true) {
        listingCache.clear()
        thumbnailCache.evictAll()
        if (deleteDiskIndex) {
            runCatching { File(context.filesDir, INDEX_FILE_NAME).delete() }
        }
    }

    fun listDirectory(
        context: Context,
        location: BrowseLocation,
        forceRefresh: Boolean = false,
        persistIndex: Boolean = true
    ): DirectoryListing {
        val key = cacheKey(location)
        if (!forceRefresh && persistIndex) {
            listingCache[key]?.let { return it }
        }
        val listing = when (location) {
            is BrowseLocation.LocalFile -> listLocalDirectory(location)
            is BrowseLocation.SafTree -> listSafDirectory(location)
        }
        if (persistIndex) {
            listingCache[key] = listing
            saveCacheToDisk(context)
        }
        return listing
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
                val count = file.list()?.count { !it.startsWith(".") } ?: 0
                FileSelectorNode(
                    id = id,
                    name = file.name,
                    isFolder = true,
                    sizeBytes = -1L,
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

    private fun listSafDirectory(location: BrowseLocation.SafTree): DirectoryListing {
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

    fun loadBitmap(
        context: Context,
        id: String,
        name: String,
        mimeType: String,
        targetPx: Int = 192
    ): Bitmap? = try {
        val lower = name.lowercase()
        val isLocalPath = !id.startsWith("content://") && !id.startsWith("file://")
        when {
            mimeType.startsWith("image/") ||
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp") -> {
                decodeSampledImage(context, id, isLocalPath, targetPx)
            }
            mimeType.startsWith("video/") ||
                lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
                lower.endsWith(".mov") || lower.endsWith(".webm") -> {
                decodeVideoThumbnail(context, id, isLocalPath, targetPx)
            }
            lower.endsWith(".apk") && isLocalPath -> {
                decodeApkIcon(context, id, targetPx)
            }
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    fun loadThumbnail(context: Context, node: FileSelectorNode, targetPx: Int = 192): ImageBitmap? {
        if (node.isFolder) return null
        thumbnailCache.get(node.id)?.let { return it }

        val bitmap = loadBitmap(context, node.id, node.name, node.mimeType, targetPx)
        val imageBitmap = bitmap?.asImageBitmap()
        if (imageBitmap != null) {
            thumbnailCache.put(node.id, imageBitmap)
        }
        return imageBitmap
    }

    private fun decodeSampledImage(
        context: Context,
        id: String,
        isLocalPath: Boolean,
        targetPx: Int
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (isLocalPath) {
            BitmapFactory.decodeFile(id, bounds)
        } else {
            context.contentResolver.openInputStream(Uri.parse(id))?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= targetPx && bounds.outHeight / (sampleSize * 2) >= targetPx) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return if (isLocalPath) {
            BitmapFactory.decodeFile(id, decodeOpts)
        } else {
            context.contentResolver.openInputStream(Uri.parse(id))?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        }
    }

    private fun decodeVideoThumbnail(
        context: Context,
        id: String,
        isLocalPath: Boolean,
        targetPx: Int
    ): Bitmap? {
        if (isLocalPath && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching {
                ThumbnailUtils.createVideoThumbnail(File(id), Size(targetPx, targetPx), null)
            }.getOrNull()
        }
        val retriever = MediaMetadataRetriever()
        return try {
            if (isLocalPath) {
                retriever.setDataSource(id)
            } else {
                retriever.setDataSource(context, Uri.parse(id))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetPx, targetPx)
            } else {
                retriever.frameAtTime
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeApkIcon(context: Context, filePath: String, targetPx: Int): Bitmap? {
        val pm = context.packageManager
        val pkgInfo = pm.getPackageArchiveInfo(filePath, 0) ?: return null
        val appInfo = pkgInfo.applicationInfo ?: return null
        appInfo.sourceDir = filePath
        appInfo.publicSourceDir = filePath
        val drawable = appInfo.loadIcon(pm) ?: return null
        val size = targetPx.coerceIn(64, 144)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bmp
    }
}
