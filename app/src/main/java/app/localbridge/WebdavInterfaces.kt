package app.localbridge

import android.content.Context
import org.json.JSONArray

internal typealias WebdavInterfaceInfo = app.localbridge.shared.WebdavInterfaceInfo

internal object WebdavInterfaces {
    private const val PREFS = "localbridge"
    private const val SELECTED_KEY = "selected_webdav_interface"
    private const val DEFAULT_ID = "default"

    fun loadInterfaces(context: Context): List<WebdavInterfaceInfo> {
        return try {
            val raw = context.assets.open("webdav/interfaces.json").bufferedReader().use { it.readText() }
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                when (val item = array.opt(index)) {
                    is org.json.JSONObject -> {
                        val id = item.optString("id").trim()
                        val name = item.optString("name", id).trim().ifBlank { id }
                        if (id.isNotBlank()) WebdavInterfaceInfo(id, name) else null
                    }
                    is String -> {
                        val id = item.trim()
                        if (id.isNotBlank()) WebdavInterfaceInfo(id, id) else null
                    }
                    else -> null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun selectedInterfaceId(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(SELECTED_KEY, DEFAULT_ID)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_ID
        val available = loadInterfaces(context)
        if (available.isEmpty()) return DEFAULT_ID
        if (available.any { it.id == saved }) return saved
        return available.firstOrNull { it.id == DEFAULT_ID }?.id ?: available.first().id
    }

    fun saveSelectedInterface(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(SELECTED_KEY, id)
            .apply()
    }
}

internal class AndroidWebdavInterfaces(context: Context) : app.localbridge.shared.WebdavInterfacePort {
    private val appContext = context.applicationContext

    override fun loadInterfaces(): List<WebdavInterfaceInfo> = WebdavInterfaces.loadInterfaces(appContext)
    override fun selectedInterfaceId(): String = WebdavInterfaces.selectedInterfaceId(appContext)
    override fun saveSelectedInterface(id: String) = WebdavInterfaces.saveSelectedInterface(appContext, id)
}
