package app.couchmate.standalone

import android.content.Context
import android.util.Log
import app.couchmate.Playlist
import app.couchmate.Prefs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/**
 * Standalone mode: no Couchmate server – the app runs a tiny one of its own ([LocalServer]) with the IPTV plugin
 * from GitHub ([PluginRuntime]), one copy per playlist that is turned on, and connects to it like to any server.
 */
object Standalone {
    const val PORT = 8786
    const val PIN = "standalone"
    const val URL = "http://127.0.0.1:$PORT"

    /** A playlist that is turned on, and the plugin running it. */
    class Source(val playlist: Playlist, val runtime: PluginRuntime)

    private var server: LocalServer? = null
    private val sources = LinkedHashMap<String, Source>()
    private var lastUpdateCheck = 0L

    /** True while the app runs on its own (standalone mode) – texts about a room or a server do not apply then. */
    val active: Boolean get() = server != null

    /** The playlists turned on, in their order. */
    fun sources(): List<Source> = synchronized(this) { sources.values.toList() }

    /**
     * Starts the local server and a plugin for each playlist turned on (a changed playlist gets a fresh one, one turned
     * off is stopped). Safe to call again.
     */
    @Synchronized
    fun ensure(context: Context, prefs: Prefs) {
        val wanted = prefs.playlists.filter { it.enabled }
        for (id in sources.keys.toList()) {
            val w = wanted.firstOrNull { it.id == id }
            if (w == null || w.pluginSettings() != sources[id]!!.playlist.pluginSettings()) sources.remove(id)?.runtime?.close()
        }
        val fresh = mutableListOf<PluginRuntime>()
        val ordered = LinkedHashMap<String, Source>()
        for (p in wanted) {
            val rt = sources[p.id]?.runtime ?: run {
                val settings = p.pluginSettings()
                PluginRuntime(context.applicationContext, { settings }, { ids -> server?.watched(p.id, ids) ?: JSONObject() })
                    .also { runCatching { it.start() }.onFailure { e -> Log.w(TAG, "plugin ${p.id}: ${e.message}") }; fresh += it }
            }
            ordered[p.id] = Source(p, rt)
        }
        sources.clear(); sources.putAll(ordered)
        if (server == null) {
            server = LocalServer(PORT, PIN, ::sources, File(context.filesDir, "standalone").apply { mkdirs() }).also { it.start(0, false) }
            Log.i(TAG, "standalone server on $URL, ${sources.size} playlist(s)")
        }
        // New plugins read what is not kept yet in the background, then a newer plugin is looked for on GitHub
        // (at most every 6 hours).
        thread(name = "couchmate-warm") {
            fresh.forEach { rt -> runCatching { rt.load(warmUrls(rt), force = false) } }
            // The search index too, so that the first search is quick as well.
            fresh.forEach { rt -> runCatching { rt.searchSources().forEach { s -> SearchIndex.prepare(s, rt.keptFile(s.url)) } } }
            if (System.currentTimeMillis() - lastUpdateCheck > 6 * 3600 * 1000) {
                lastUpdateCheck = System.currentTimeMillis()
                val any = sources().firstOrNull()?.runtime
                if (any != null && any.checkUpdate()) sources().forEach { runCatching { it.runtime.start() } }
            }
        }
    }

    private fun warmUrls(rt: PluginRuntime): List<String> =
        (rt.call("warmUrls") as? JSONArray)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()

    /**
     * Loads a playlist's whole catalogue now (the settings wait for this) – [force] fetches everything again, for
     * "Update". [progress] gets (done, total). Returns the problem, or null when it went well.
     */
    fun load(context: Context, prefs: Prefs, id: String, force: Boolean, progress: (Int, Int) -> Unit): String? {
        ensure(context, prefs)
        val rt = sources().firstOrNull { it.playlist.id == id }?.runtime ?: return null
        return try {
            val urls = warmUrls(rt)
            val problems = rt.load(urls, force, progress)
            // A fresh start drops what the plugin keeps in memory, so the new lists show at once.
            if (force) rt.start()
            if (urls.isNotEmpty() && problems.size == urls.size) problems.first() else null
        } catch (e: Exception) { e.message ?: e.javaClass.simpleName }
    }

    @Synchronized
    fun stop() {
        server?.shutdown(); server = null
        sources.values.forEach { it.runtime.close() }
        sources.clear()
    }

    private const val TAG = "CouchmateLocal"
}
