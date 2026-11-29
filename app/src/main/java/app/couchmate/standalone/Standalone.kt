package app.couchmate.standalone

import android.content.Context
import android.util.Log
import app.couchmate.Prefs
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/**
 * Standalone mode: no Couchmate server – the app runs a tiny one of its own ([LocalServer]) with the IPTV plugin
 * from GitHub ([PluginRuntime]), and connects to it like to any server.
 */
object Standalone {
    const val PORT = 8786
    const val PIN = "standalone"
    const val URL = "http://127.0.0.1:$PORT"

    private var server: LocalServer? = null
    private var runtime: PluginRuntime? = null
    private var settingsKey: String? = null
    private var lastUpdateCheck = 0L

    /** What the plugin gets as its settings: the source chosen in the app's settings. */
    private fun settingsOf(prefs: Prefs) = JSONObject()
        .put("source", prefs.iptvSource).put("xtreamUrl", prefs.xtreamUrl).put("user", prefs.xtreamUser).put("pass", prefs.xtreamPass)
        .put("m3uUrl", prefs.m3uUrl).toString()

    /** Starts the local server (or restarts the plugin when the source changed). Safe to call again. */
    @Synchronized
    fun ensure(context: Context, prefs: Prefs) {
        val settings = settingsOf(prefs)
        if (server != null && settings == settingsKey) return
        settingsKey = settings
        val rt = runtime ?: PluginRuntime(context.applicationContext, { settingsKey ?: "{}" }, { ids -> server?.watched(ids) ?: JSONObject() }).also { runtime = it }
        rt.start()
        if (server == null) {
            server = LocalServer(PORT, PIN, rt, File(context.filesDir, "standalone").apply { mkdirs() }).also { it.start(0, false) }
            Log.i("CouchmateLocal", "standalone server on $URL, IPTV plugin ${rt.version}")
        }
        // Read the catalogues in the background, then look for a newer plugin on GitHub (at most every 6 hours).
        thread(name = "couchmate-warm") {
            // The whole catalogue is fetched beside the plugin (it runs on one thread – nothing waits behind this).
            runCatching {
                val urls = rt.call("warmUrls") as? org.json.JSONArray
                if (urls != null) rt.prefetch((0 until urls.length()).map { urls.getString(it) })
            }
            if (System.currentTimeMillis() - lastUpdateCheck > 6 * 3600 * 1000) {
                lastUpdateCheck = System.currentTimeMillis()
                if (rt.checkUpdate()) runCatching { rt.start() }
            }
        }
    }

    @Synchronized
    fun stop() {
        server?.shutdown(); server = null
        runtime?.close(); runtime = null
        settingsKey = null
    }
}
