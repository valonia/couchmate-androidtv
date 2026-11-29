package app.couchmate.standalone

import android.content.Context
import android.util.Log
import app.couchmate.Playlist
import app.couchmate.Prefs
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/**
 * Standalone mode: no Couchmate server – the app runs a tiny one of its own ([LocalServer]) with IPTV built in
 * ([Iptv], one per playlist that is turned on), and connects to it like to any server.
 */
object Standalone {
    const val PORT = 8786
    const val PIN = "standalone"
    const val URL = "http://127.0.0.1:$PORT"

    /** A playlist that is turned on, and the IPTV for it. */
    class Source(val playlist: Playlist, val iptv: Iptv)

    private var server: LocalServer? = null
    private var kept: Kept? = null
    private val sources = LinkedHashMap<String, Source>()

    /** True while the app runs on its own (standalone mode) – texts about a room or a server do not apply then. */
    val active: Boolean get() = server != null

    /** The playlists turned on, in their order. */
    fun sources(): List<Source> = synchronized(this) { sources.values.toList() }

    /**
     * Starts the local server and the IPTV of each playlist turned on (a changed playlist gets a fresh one, one
     * turned off is dropped). Safe to call again.
     */
    @Synchronized
    fun ensure(context: Context, prefs: Prefs) {
        val k = kept ?: Kept(context.applicationContext).also { kept = it }
        val wanted = prefs.playlists.filter { it.enabled }
        val fresh = mutableListOf<Iptv>()
        val ordered = LinkedHashMap<String, Source>()
        for (p in wanted) {
            val old = sources[p.id]?.takeIf { it.playlist.pluginSettings() == p.pluginSettings() }
            val iptv = old?.iptv ?: Iptv(k, p, context.applicationContext.assets) { ids -> server?.watched(p.id, ids) ?: JSONObject() }.also { fresh += it }
            ordered[p.id] = Source(p, iptv)
        }
        sources.clear(); sources.putAll(ordered)
        if (server == null) {
            server = LocalServer(PORT, PIN, ::sources, File(context.filesDir, "standalone").apply { mkdirs() }).also { it.start(0, false) }
            Log.i(TAG, "standalone server on $URL, ${sources.size} playlist(s)")
        }
        // New playlists: what is not kept yet is fetched, and search and the lists are read into memory beforehand.
        if (fresh.isNotEmpty()) thread(name = "couchmate-warm") {
            fresh.forEach { iptv -> runCatching { k.load(iptv.warmUrls(), force = false) }; runCatching { iptv.prepare() } }
        }
    }

    /**
     * Loads a playlist's whole catalogue now (the settings wait for this) – [force] fetches everything again, for
     * "Update". [progress] gets (done, total). Returns the problem, or null when it went well.
     */
    fun load(context: Context, prefs: Prefs, id: String, force: Boolean, progress: (Int, Int) -> Unit): String? {
        ensure(context, prefs)
        val k = kept ?: return null
        val iptv = sources().firstOrNull { it.playlist.id == id }?.iptv ?: return null
        return try {
            val urls = iptv.warmUrls()
            val problems = k.load(urls, force, progress)
            if (force) iptv.forget()
            iptv.prepare()
            if (urls.isNotEmpty() && problems.size == urls.size) problems.first() else null
        } catch (e: Exception) { e.message ?: e.javaClass.simpleName }
    }

    @Synchronized
    fun stop() {
        server?.shutdown(); server = null
        sources.clear()
    }

    private const val TAG = "CouchmateLocal"
}
