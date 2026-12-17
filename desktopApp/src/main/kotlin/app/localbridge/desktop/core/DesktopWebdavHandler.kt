package app.localbridge.desktop.core

import app.localbridge.shared.TransferHistoryEntry
import com.sun.net.httpserver.HttpExchange
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URLDecoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

internal fun webdavSslContext(keystorePath: String, password: String): SSLContext {
    val file = File(keystorePath)
    if (!file.isFile) throw IOException("Choose a PKCS#12 keystore for HTTPS")
    val keyStore = KeyStore.getInstance("PKCS12")
    file.inputStream().use { keyStore.load(it, password.toCharArray()) }
    val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
        init(keyStore, password.toCharArray())
    }
    return SSLContext.getInstance("TLS").apply {
        init(keyManagers.keyManagers, null, null)
    }
}

/**
 * File-backed browser and WebDAV handler for the desktop receiver.
 *
 * It mirrors the Android endpoint contract (`/api/files`, `/files/...`) so the
 * same browser UI and third-party WebDAV clients can talk to either platform.
 * The desktop version does not need SAF abstractions: every path resolves to a
 * plain folder under the configured share root.
 */
class DesktopWebdavHandler(
    private val rootProvider: () -> File,
    private val historyStore: HistoryStore,
    private val sharePath: String = "/files",
    private val auth: Auth? = null,
    private val onActivity: () -> Unit = {},
    private val onUploadCompleted: ((File) -> Unit)? = null,
    assetLoader: ClassLoader? = DesktopWebdavHandler::class.java.classLoader
) {
    data class Auth(val user: String, val password: String)

    private data class UploadState(val name: String, val bytes: Long, val startedAt: Long)

    private class BundledWebdavAssets(private val loader: ClassLoader?) {
        private val interfaceIds: List<String> by lazy {
            loader?.getResourceAsStream("webdav/interfaces.json")?.use { stream ->
                runCatching {
                    val array = JSONArray(stream.bufferedReader().use { it.readText() })
                    (0 until array.length()).mapNotNull { index ->
                        when (val item = array.opt(index)) {
                            is JSONObject -> item.optString("id").trim().takeIf { it.isNotBlank() }
                            is String -> item.trim().takeIf { it.isNotBlank() }
                            else -> null
                        }
                    }.distinct()
                }.getOrDefault(emptyList())
            }.orEmpty()
        }

        private val activeInterface: String?
            get() = interfaceIds.firstOrNull { it == "default" } ?: interfaceIds.firstOrNull()

        fun open(relativePath: String): InputStream? {
            val active = activeInterface ?: return null
            return openFrom(active, relativePath)
                ?: if (active != "default") openFrom("default", relativePath) else null
        }

        private fun openFrom(interfaceId: String, relativePath: String): InputStream? =
            loader?.getResourceAsStream("webdav/$interfaceId/$relativePath")
    }

    private val bundledWebdav = BundledWebdavAssets(assetLoader)
    private val uploads = ConcurrentHashMap<String, UploadState>()

    fun hasActiveUploads(): Boolean = uploads.isNotEmpty()

    fun handle(exchange: HttpExchange) {
        onActivity()
        try {
            if (!authorized(exchange)) {
                exchange.responseHeaders.set("WWW-Authenticate", "Basic realm=\"LoBBY\"")
                respondText(exchange, 401, "Authentication required")
                return
            }
            val path = exchange.requestURI.rawPath
            val method = exchange.requestMethod.uppercase()
            when {
                method == "OPTIONS" -> {
                    exchange.responseHeaders.set("DAV", "1,2")
                    exchange.responseHeaders.set("Allow", "OPTIONS, GET, HEAD, PUT, DELETE, MKCOL")
                    respondEmpty(exchange, 204)
                }
                method == "GET" && path == "/api/files" ->
                    listing(exchange, queryParameter(exchange.requestURI.rawQuery, "path").orEmpty())
                method == "GET" && path == sharePath -> listing(exchange, "")
                method == "GET" && path.startsWith("$sharePath/") ->
                    download(exchange, decodeRelative(path.removePrefix("$sharePath/")))
                method == "HEAD" && path.startsWith("$sharePath/") ->
                    head(exchange, decodeRelative(path.removePrefix("$sharePath/")))
                method == "PUT" && path.startsWith("$sharePath/") ->
                    upload(exchange, decodeRelative(path.removePrefix("$sharePath/")))
                method == "DELETE" && path.startsWith("$sharePath/") ->
                    delete(exchange, decodeRelative(path.removePrefix("$sharePath/")))
                method == "MKCOL" && path.startsWith("$sharePath/") ->
                    makeDirectory(exchange, decodeRelative(path.removePrefix("$sharePath/")))
                method == "GET" -> serveWebsite(exchange)
                else -> respondText(exchange, 405, "Method not allowed")
            }
        } catch (error: IllegalArgumentException) {
            runCatching { respondText(exchange, 400, error.message ?: "Invalid request") }
        } catch (error: Exception) {
            runCatching { respondText(exchange, 500, error.message ?: "Server error") }
        } finally {
            exchange.close()
        }
    }

    private fun authorized(exchange: HttpExchange): Boolean {
        val required = auth ?: return true
        if (required.user.isBlank() || required.password.isBlank()) return true
        val header = exchange.requestHeaders.getFirst("Authorization") ?: return false
        if (!header.startsWith("Basic ", ignoreCase = true)) return false
        val decoded = runCatching {
            Base64.getDecoder().decode(header.substringAfter(' ').trim()).toString(Charsets.UTF_8)
        }.getOrNull() ?: return false
        val user = decoded.substringBefore(':', "")
        val password = decoded.substringAfter(':', "")
        return constantTimeEquals(user, required.user) && constantTimeEquals(password, required.password)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val left = a.toByteArray(Charsets.UTF_8)
        val right = b.toByteArray(Charsets.UTF_8)
        if (left.size != right.size) return false
        var result = 0
        for (index in left.indices) result = result or (left[index].toInt() xor right[index].toInt())
        return result == 0
    }

    private fun decodeRelative(raw: String): String =
        raw.split('/').filter { it.isNotBlank() }.joinToString("/") { segment ->
            URLDecoder.decode(segment.replace("+", "%2B"), Charsets.UTF_8.name())
        }

    private fun resolve(relative: String): File? {
        val root = rootProvider().canonicalFile
        val segments = relative.split('/').filter { it.isNotBlank() }
        if (segments.any { it == "." || it == ".." || it.contains('\\') || it.contains('/') }) return null
        val candidate = segments.fold(root) { parent, child -> File(parent, child) }.canonicalFile
        return candidate.takeIf {
            it.path == root.path || it.path.startsWith(root.path + File.separator)
        }
    }

    private fun listing(exchange: HttpExchange, relative: String) {
        val directory = resolve(relative)
            ?: return respondText(exchange, 404, "Folder not found")
        if (!directory.exists() || !directory.isDirectory) {
            return respondText(exchange, 404, "Folder not found")
        }
        val entries = JSONArray()
        directory.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.forEach { item ->
                entries.put(
                    JSONObject()
                        .put("name", item.name)
                        .put("size", if (item.isFile) item.length() else -1L)
                        .put("directory", item.isDirectory)
                        .put("modified", item.lastModified())
                        .put("type", if (item.isDirectory) "vnd.android.document/directory" else mimeType(item.name))
                )
            }
        respondJson(exchange, entries)
    }

    private data class ByteRange(val start: Long, val end: Long)

    private fun parseRange(header: String?, length: Long): ByteRange? {
        if (header.isNullOrBlank()) return null
        if (!header.startsWith("bytes=") || header.contains(',')) {
            throw IllegalArgumentException("Only one byte range is supported")
        }
        val parts = header.removePrefix("bytes=").trim().split('-', limit = 2)
        if (parts.size != 2 || length <= 0L) throw IllegalArgumentException("Invalid byte range")
        val start: Long
        val end: Long
        if (parts[0].isBlank()) {
            val suffix = parts[1].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range")
            if (suffix <= 0L) throw IllegalArgumentException("Invalid byte range")
            start = (length - suffix).coerceAtLeast(0L)
            end = length - 1L
        } else {
            start = parts[0].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range")
            end = if (parts[1].isBlank()) length - 1L
            else (parts[1].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range"))
        }
        if (start >= length || end < start) throw IllegalArgumentException("Range not satisfiable")
        return ByteRange(start, end.coerceAtMost(length - 1L))
    }

    private fun download(exchange: HttpExchange, relative: String) {
        val file = resolve(relative)?.takeIf { it.exists() }
            ?: return respondText(exchange, 404, "Not found")
        if (file.isDirectory) return listing(exchange, relative)
        if (!file.isFile) return respondText(exchange, 404, "Not found")
        val length = file.length()
        val range = try {
            parseRange(exchange.requestHeaders.getFirst("Range"), length)
        } catch (_: IllegalArgumentException) {
            exchange.responseHeaders.set("Content-Range", "bytes */$length")
            return respondText(exchange, 416, "Range not satisfiable")
        }
        val count = range?.let { it.end - it.start + 1L } ?: length
        exchange.responseHeaders.set("Content-Type", mimeType(file.name))
        exchange.responseHeaders.set("Accept-Ranges", "bytes")
        exchange.responseHeaders.set("Content-Length", count.toString())
        exchange.responseHeaders.set("ETag", "W/\"$length-${file.lastModified()}\"")
        exchange.responseHeaders.set("Cache-Control", "no-cache")
        exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
        if (range != null) {
            exchange.responseHeaders.set("Content-Range", "bytes ${range.start}-${range.end}/$length")
        }
        exchange.sendResponseHeaders(if (range == null) 200 else 206, count)
        RandomAccessFile(file, "r").use { input ->
            input.seek(range?.start ?: 0L)
            exchange.responseBody.use { output -> copyExactly(input, output, count) }
        }
    }

    private fun head(exchange: HttpExchange, relative: String) {
        val file = resolve(relative)?.takeIf { it.exists() && it.isFile }
            ?: return respondText(exchange, 404, "Not found")
        exchange.responseHeaders.set("Content-Type", mimeType(file.name))
        exchange.responseHeaders.set("Content-Length", file.length().toString())
        exchange.responseHeaders.set("Accept-Ranges", "bytes")
        exchange.responseHeaders.set("ETag", "W/\"${file.length()}-${file.lastModified()}\"")
        exchange.sendResponseHeaders(200, -1)
    }

    private fun copyExactly(input: RandomAccessFile, output: java.io.OutputStream, count: Long) {
        input.channel.position(input.filePointer)
        val buffer = ByteArray(256 * 1024)
        var remaining = count
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun upload(exchange: HttpExchange, relative: String) {
        val destination = resolve(relative)
            ?: return respondText(exchange, 400, "Invalid destination")
        val parent = destination.parentFile
            ?: return respondText(exchange, 400, "Invalid destination")
        if (!parent.exists() || !parent.isDirectory) {
            return respondText(exchange, 404, "Folder does not exist")
        }
        if (destination.isDirectory) return respondText(exchange, 409, "A folder already exists at that path")
        val id = UUID.randomUUID().toString().replace("-", "")
        val temp = File(parent, ".lobby-webdav-$id.part")
        val expected = exchange.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
        var received = 0L
        uploads[id] = UploadState(destination.name, 0L, System.currentTimeMillis())
        try {
            temp.outputStream().buffered().use { output ->
                val input = exchange.requestBody
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    received += read
                    uploads[id] = UploadState(destination.name, received, System.currentTimeMillis())
                    if (expected != null && received > expected) {
                        throw IOException("Upload exceeded Content-Length")
                    }
                }
            }
            if (expected != null && received != expected) {
                throw IOException("Upload ended before Content-Length")
            }
            Files.move(
                temp.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (error: java.nio.file.AtomicMoveNotSupportedException) {
            runCatching {
                Files.move(
                    temp.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }.onFailure {
                temp.delete()
                return respondText(exchange, 500, it.message ?: "Upload failed")
            }
        } catch (error: Exception) {
            temp.delete()
            return respondText(exchange, 500, error.message ?: "Upload failed")
        } finally {
            uploads.remove(id)
        }
        val mime = mimeType(destination.name)
        historyStore.add(
            TransferHistoryEntry(
                id = id,
                name = destination.name,
                sender = "Browser / local network",
                size = received,
                mimeType = mime,
                timestamp = System.currentTimeMillis(),
                status = "completed",
                uri = destination.absolutePath,
                direction = "in"
            )
        )
        onUploadCompleted?.invoke(destination)
        onActivity()
        respondJson(exchange, JSONObject().put("ok", true).put("name", destination.name), 201)
    }

    private fun delete(exchange: HttpExchange, relative: String) {
        if (relative.isBlank()) return respondText(exchange, 400, "Cannot delete the share root")
        val file = resolve(relative)?.takeIf { it.exists() }
            ?: return respondText(exchange, 404, "Not found")
        if (file.deleteRecursively()) respondEmpty(exchange, 204)
        else respondText(exchange, 500, "Could not delete")
    }

    private fun makeDirectory(exchange: HttpExchange, relative: String) {
        if (relative.isBlank()) return respondText(exchange, 405, "Share root already exists")
        val directory = resolve(relative)
            ?: return respondText(exchange, 400, "Invalid destination")
        if (directory.exists()) return respondText(exchange, 405, "Path already exists")
        val parent = directory.parentFile
        if (parent == null || !parent.exists() || !parent.isDirectory) {
            return respondText(exchange, 409, "Parent folder does not exist")
        }
        if (directory.mkdir()) respondEmpty(exchange, 201)
        else respondText(exchange, 500, "Could not create folder")
    }

    private fun decodedSegments(path: String): List<String> =
        path.split('/')
            .filter { it.isNotBlank() }
            .map { URLDecoder.decode(it.replace("+", "%2B"), Charsets.UTF_8.name()) }
            .also { parts ->
                require(parts.all { it != "." && it != ".." && !it.contains('/') && !it.contains('\\') }) {
                    "Invalid path"
                }
            }

    private fun serveWebsite(exchange: HttpExchange) {
        if (exchange.requestURI.path == "/favicon.ico") return respondEmpty(exchange, 204)
        val rawRelative = exchange.requestURI.path.removePrefix("/").ifBlank { "index.html" }
        val segments = runCatching { decodedSegments(rawRelative) }.getOrNull()
            ?: return respondText(exchange, 404, "Not found")
        val cleanRelative = if (segments.isEmpty()) "index.html" else segments.joinToString("/")

        var resolved = cleanRelative
        var stream = bundledWebdav.open(resolved)
        if (stream == null && !resolved.contains('.')) {
            resolved = "index.html"
            stream = bundledWebdav.open(resolved)
        }
        if (stream != null) {
            stream.use { input ->
                if (resolved.endsWith(".html", ignoreCase = true)) {
                    val html = input.bufferedReader().use { it.readText() }
                        .replace("__SHARE_PATH__", sharePath)
                    val bytes = html.toByteArray(Charsets.UTF_8)
                    exchange.responseHeaders.set("Content-Type", "text/html; charset=utf-8")
                    exchange.responseHeaders.set("Cache-Control", "no-cache")
                    exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
                    exchange.sendResponseHeaders(200, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                } else {
                    val bytes = input.readBytes()
                    exchange.responseHeaders.set("Content-Type", mimeType(resolved))
                    exchange.responseHeaders.set("Cache-Control", "no-cache")
                    exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
                    exchange.sendResponseHeaders(200, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                }
            }
            return
        }
        if (cleanRelative == "index.html" || !cleanRelative.contains('.')) {
            val html = builtInBrowser().replace("__SHARE_PATH__", sharePath)
            val bytes = html.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Content-Type", "text/html; charset=utf-8")
            exchange.responseHeaders.set("Cache-Control", "no-cache")
            exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            return
        }
        respondText(exchange, 404, "Not found")
    }

    private fun mimeType(name: String): String {
        val extension = name.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "html", "htm" -> "text/html; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "txt", "md" -> "text/plain; charset=utf-8"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            "woff2" -> "font/woff2"
            else -> runCatching { Files.probeContentType(File(name).toPath()) }.getOrNull()
                ?: "application/octet-stream"
        }
    }

    private fun respondJson(exchange: HttpExchange, body: Any, status: Int = 200) {
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun respondText(exchange: HttpExchange, status: Int, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.set("Content-Type", "text/plain; charset=utf-8")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun respondEmpty(exchange: HttpExchange, status: Int) {
        exchange.sendResponseHeaders(status, -1)
    }

    /**
     * Self-contained file browser used when the rich WebDAV-UI assets are not
     * bundled. It uses the same JSON/file endpoints as the Android asset bundle.
     */
    private fun builtInBrowser(): String = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>LoBBY · Local files</title>
<style>
:root { color-scheme: dark; --bg:#0a0d14; --card:#121621; --line:#253049; --text:#f3f6fc; --muted:#9ba8c4; --accent:#6b8bff; }
* { box-sizing: border-box; }
body { margin:0; font-family: ui-sans-serif, system-ui, -apple-system, "Segoe UI", sans-serif; background: radial-gradient(1200px 600px at 80% -10%, #1b2b55 0%, var(--bg) 55%); color:var(--text); min-height:100vh; }
main { max-width: 860px; margin: 0 auto; padding: 40px 18px 60px; }
h1 { font-size: 30px; letter-spacing:-0.6px; margin:0; }
p.sub { color:var(--muted); margin:6px 0 24px; font-size:14px; }
.card { background: color-mix(in srgb, var(--card) 88%, transparent); border:1px solid var(--line); border-radius:20px; padding:16px; box-shadow: 0 24px 80px #0008; }
.row { display:flex; align-items:center; gap:12px; padding:10px 8px; border-bottom:1px solid #ffffff10; }
.row:last-child { border-bottom:0; }
.name { flex:1; min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.meta { color:var(--muted); font-size:12px; }
a { color:var(--text); text-decoration:none; }
a:hover { color:var(--accent); }
button, .button { border:1px solid var(--line); background:#1a2133; color:var(--text); border-radius:999px; padding:7px 14px; font-size:12px; cursor:pointer; }
button:hover, .button:hover { border-color: var(--accent); }
button.danger { color:#ff8f9f; }
.crumbs { display:flex; flex-wrap:wrap; gap:6px; margin-bottom:12px; font-size:13px; color:var(--muted); }
.crumbs a { color:var(--accent); }
.toolbar { display:flex; gap:10px; align-items:center; margin-bottom:14px; flex-wrap:wrap; }
.empty { text-align:center; color:var(--muted); padding:40px 10px; font-size:14px; }
#status { min-height:20px; color:var(--muted); font-size:12px; margin-top:12px; }
</style>
</head>
<body>
<main>
<h1>LoBBY</h1>
<p class="sub">Files shared by this device on the local network.</p>
<div class="toolbar">
  <button id="up">↑ Parent folder</button>
  <label class="button">Upload<input id="upload" type="file" multiple hidden></label>
  <button id="refresh">Refresh</button>
</div>
<div class="crumbs" id="crumbs"></div>
<div class="card" id="files"><div class="empty">Loading…</div></div>
<div id="status"></div>
</main>
<script>
const SHARE = '__SHARE_PATH__';
let current = new URLSearchParams(location.search).get('path') || '';
const filesEl = document.getElementById('files');
const crumbsEl = document.getElementById('crumbs');
const statusEl = document.getElementById('status');

function fmt(bytes) {
  if (bytes < 0) return '';
  const units = ['B','KB','MB','GB','TB'];
  let value = bytes, index = 0;
  while (value >= 1024 && index < units.length - 1) { value /= 1024; index++; }
  return (index === 0 ? value : value.toFixed(1)) + ' ' + units[index];
}
function join(base, name) { return base ? base + '/' + name : name; }
function escapeHtml(text) {
  return String(text).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}
function navigate(path) {
  current = path || '';
  const url = new URL(location.href);
  if (current) url.searchParams.set('path', current); else url.searchParams.delete('path');
  history.replaceState(null, '', url);
  load();
}
async function load() {
  statusEl.textContent = 'Loading…';
  try {
    const response = await fetch('/api/files?path=' + encodeURIComponent(current), { cache: 'no-store' });
    if (!response.ok) throw new Error('HTTP ' + response.status);
    const entries = await response.json();
    renderCrumbs();
    if (!entries.length) {
      filesEl.innerHTML = '<div class="empty">This folder is empty.</div>';
    } else {
      filesEl.innerHTML = entries.map(entry => {
        const href = encodeURI(SHARE + '/' + join(current, entry.name));
        const name = escapeHtml(entry.name);
        const meta = entry.directory ? 'Folder' : fmt(entry.size);
        const open = entry.directory
          ? '<a class="button" href="#" data-dir="' + escapeHtml(join(current, entry.name)) + '">Open</a>'
          : '<a class="button" href="' + href + '" download>Download</a>';
        return '<div class="row"><a class="name" href="' + (entry.directory ? '#' : href) + '" ' +
          (entry.directory ? 'data-dir="' + escapeHtml(join(current, entry.name)) + '"' : 'download') + '>' + name + '</a>' +
          '<span class="meta">' + meta + '</span>' + open +
          '<button class="danger" data-delete="' + escapeHtml(join(current, entry.name)) + '">Delete</button></div>';
      }).join('');
    }
    statusEl.textContent = entries.length + ' item(s)';
  } catch (error) {
    filesEl.innerHTML = '<div class="empty">Could not list this folder.</div>';
    statusEl.textContent = error.message;
  }
}
function renderCrumbs() {
  const parts = current ? current.split('/') : [];
  let links = '<a href="#" data-dir="">LoBBY</a>';
  let path = '';
  parts.forEach(part => {
    path = join(path, part);
    links += ' / <a href="#" data-dir="' + escapeHtml(path) + '">' + escapeHtml(part) + '</a>';
  });
  crumbsEl.innerHTML = links;
}
filesEl.addEventListener('click', event => {
  const target = event.target.closest('[data-dir], [data-delete]');
  if (!target) return;
  if (target.dataset.dir !== undefined) {
    event.preventDefault();
    navigate(target.dataset.dir);
    return;
  }
  const path = target.dataset.delete;
  if (path && confirm('Delete ' + path + '?')) {
    fetch(SHARE + '/' + encodeURI(path), { method: 'DELETE' })
      .then(response => { if (!response.ok) throw new Error('HTTP ' + response.status); load(); })
      .catch(error => { statusEl.textContent = error.message; });
  }
});
crumbsEl.addEventListener('click', event => {
  const link = event.target.closest('[data-dir]');
  if (!link) return;
  event.preventDefault();
  navigate(link.dataset.dir);
});
document.getElementById('up').onclick = () => {
  const parts = current.split('/').filter(Boolean);
  parts.pop();
  navigate(parts.join('/'));
};
document.getElementById('refresh').onclick = load;
document.getElementById('upload').onchange = async event => {
  const files = Array.from(event.target.files || []);
  for (const file of files) {
    const target = SHARE + '/' + encodeURI(join(current, file.name));
    statusEl.textContent = 'Uploading ' + file.name + '…';
    try {
      const response = await fetch(target, { method: 'PUT', body: file });
      if (!response.ok) throw new Error('HTTP ' + response.status);
    } catch (error) {
      statusEl.textContent = 'Upload failed: ' + error.message;
      event.target.value = '';
      return;
    }
  }
  event.target.value = '';
  statusEl.textContent = 'Upload complete';
  load();
};
load();
</script>
</body>
</html>
""".trimIndent()
}
