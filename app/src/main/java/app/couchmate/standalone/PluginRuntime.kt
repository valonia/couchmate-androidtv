package app.couchmate.standalone

import android.content.Context
import android.util.Log
import app.cash.quickjs.QuickJs
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** What the plugin script can call (registered in the engine as `__host`; the prelude wraps it as `host`). */
interface JsHost {
    /** The answer's text – or "\u0000ERR:" + the error (the prelude turns that into a JS exception). */
    fun fetch(url: String, options: String): String
    /** Several URLs side by side: JSON array of texts (null where it failed). */
    fun fetchMany(urls: String): String
    fun settings(): String
    fun watched(ids: String): String
    fun log(text: String)
}

/**
 * Runs the standalone IPTV plugin (valonia/couchmate-iptv, dist/standalone.js) in a small JavaScript engine
 * (QuickJS) on a thread of its own. The app carries a copy (assets/standalone/iptv.js); a newer release on GitHub
 * is fetched and used instead – plugins update without updating the app.
 */
class PluginRuntime(
    private val context: Context,
    private val settings: () -> String,
    private val watched: (ids: JSONArray) -> JSONObject,
) {
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(null, r, "couchmate-js", 16L * 1024 * 1024) }
    private val pool = Executors.newFixedThreadPool(8)
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
    private var js: QuickJs? = null
    @Volatile var version: String = ""
        private set

    private val dir = File(context.filesDir, "standalone").apply { mkdirs() }
    private val downloaded = File(dir, "iptv.js")

    // ---- the catalogue kept on the TV
    // Answers the plugin marks { "cache": true } (groups, channels, films, series – not the guide) are kept as files:
    // the next start shows them at once while a fresh copy is fetched in the background for the time after.
    private val cacheDir = File(dir, "cache").apply {
        mkdirs()
        // A provider no longer used leaves files behind – gone after two weeks untouched.
        listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 14 * 24 * 3600_000L }?.forEach { it.delete() }
    }
    private val prefetchLock = Any()
    private val refreshedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun cacheFile(url: String) = File(cacheDir, java.security.MessageDigest.getInstance("SHA-1")
        .digest(url.toByteArray()).joinToString("") { "%02x".format(it) })

    private fun download(url: String): String = try {
        http.newCall(Request.Builder().url(url).header("User-Agent", "Couchmate").build()).execute().use { r ->
            if (!r.isSuccessful) ERR + "HTTP ${r.code}" else r.body?.string() ?: ""
        }
    } catch (e: Exception) { ERR + (e.message ?: e.javaClass.simpleName) }

    /**
     * Streams the answer straight into the kept file (written whole, then swapped in) – a catalogue can be tens of
     * megabytes, so it is never held in memory here. Returns null when done, or an ERR string.
     */
    private fun saveToCache(url: String): String? {
        refreshedAt[url] = System.currentTimeMillis()
        val f = cacheFile(url)
        val tmp = File(f.path + "." + Thread.currentThread().id + ".tmp")
        return try {
            http.newCall(Request.Builder().url(url).header("User-Agent", "Couchmate").build()).execute().use { r ->
                if (!r.isSuccessful) return ERR + "HTTP ${r.code}"
                val body = r.body ?: return ERR + "empty"
                tmp.outputStream().use { out -> body.byteStream().copyTo(out, 64 * 1024) }
            }
            if (tmp.length() == 0L) { tmp.delete(); return ERR + "empty" }
            synchronized(this) { tmp.renameTo(f) || run { f.delete(); tmp.renameTo(f) } }
            null
        } catch (e: Exception) { tmp.delete(); ERR + (e.message ?: e.javaClass.simpleName) }
    }
    /** Fetched into the kept file, then read from it (the plugin needs the text). */
    private fun downloadToCache(url: String): String =
        saveToCache(url) ?: runCatching { cacheFile(url).readText() }.getOrElse { ERR + (it.message ?: "read") }

    /** The kept copy at once – and a fresh one fetched in the background (at most every 30 minutes per address). */
    private fun cached(url: String): String {
        val f = cacheFile(url)
        if (!f.exists()) return downloadToCache(url)
        val last = refreshedAt[url] ?: 0L
        if (System.currentTimeMillis() - last > 30 * 60_000L) {
            refreshedAt[url] = System.currentTimeMillis()
            pool.submit { saveToCache(url) }
        }
        return runCatching { f.readText() }.getOrElse { downloadToCache(url) }
    }

    /**
     * Loads the whole catalogue into the kept files, one list at a time (a small TV's memory) – [force] fetches again
     * even what is kept. [progress] gets (done, total). Returns the problems (empty when all went well).
     */
    fun load(urls: List<String>, force: Boolean, progress: (Int, Int) -> Unit = { _, _ -> }): List<String> = synchronized(prefetchLock) {
        val todo = if (force) urls else urls.filter { !cacheFile(it).exists() }
        val problems = mutableListOf<String>()
        todo.forEachIndexed { i, u -> progress(i, todo.size); saveToCache(u)?.let { problems += it.removePrefix(ERR) } }
        progress(todo.size, todo.size)
        problems
    }

    /** The kept file of a list – fetched first when it is not kept yet. Null when that failed. */
    fun keptFile(url: String): File? {
        val f = cacheFile(url)
        if (!f.exists()) load(listOf(url), force = false)
        return f.takeIf { it.exists() }
    }

    /** The plugin's searchSources() for the app's own search (asked once per start; empty: search in the plugin). */
    @Volatile private var searchSpecs: List<SearchIndex.Source>? = null
    fun searchSources(): List<SearchIndex.Source> = searchSpecs ?: runCatching {
        (if (has("searchSources")) call("searchSources") as? JSONArray else null)
            ?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(SearchIndex::Source) } } ?: emptyList()
    }.getOrDefault(emptyList()).also { searchSpecs = it }

    private val host = object : JsHost {
        override fun fetch(url: String, options: String): String =
            if (options.contains("\"cache\":true")) cached(url) else download(url)

        override fun fetchMany(urls: String): String {
            val list = JSONArray(urls)
            val futures = (0 until list.length()).map { i ->
                pool.submit(Callable { fetch(list.getString(i), "{}").takeUnless { it.startsWith(ERR) } })
            }
            return JSONArray().apply { futures.forEach { f -> put(runCatching { f.get(60, TimeUnit.SECONDS) }.getOrNull() ?: JSONObject.NULL) } }.toString()
        }

        override fun settings(): String = this@PluginRuntime.settings()
        override fun watched(ids: String): String = runCatching { this@PluginRuntime.watched(JSONArray(ids)).toString() }.getOrDefault("{}")
        override fun log(text: String) { Log.i("CouchmatePlugin", text) }
    }

    /** The newest copy we have: the downloaded one when it is newer than the one in the app. */
    private fun script(): String {
        val bundled = context.assets.open("standalone/iptv.js").bufferedReader().use { it.readText() }
        val fetched = if (downloaded.exists()) downloaded.readText() else null
        return if (fetched != null && newer(versionOf(fetched), versionOf(bundled))) fetched else bundled
    }

    /** (Re)starts the engine with the plugin – also after the settings changed (the plugin reads them at start). */
    fun start() {
        exec.submit {
            runCatching { js?.close() }
            val src = script()
            val q = QuickJs.create()
            q.set("__host", JsHost::class.java, host)
            q.evaluate(PRELUDE, "prelude.js")
            q.evaluate(src, "iptv.js")
            js = q
            version = versionOf(src)
            searchSpecs = null
        }.get(30, TimeUnit.SECONDS)
    }

    /**
     * Calls plugin.<fn>(...args). Returns its answer (JSONObject / JSONArray / value / null); throws with the
     * plugin's message when it failed.
     */
    fun call(fn: String, args: JSONArray = JSONArray(), timeoutSec: Long = 60): Any? {
        val raw = exec.submit(Callable<String> {
            val q = js ?: throw IllegalStateException("The plugin is not running")
            q.evaluate("__call(${JSONObject.quote(fn)}, ${JSONObject.quote(args.toString())})", "call.js") as String
        }).get(timeoutSec, TimeUnit.SECONDS)
        val o = JSONObject(raw)
        if (o.has("error")) throw Exception(o.getString("error"))
        if (o.optBoolean("missing")) return null
        return o.opt("ok").takeIf { it != JSONObject.NULL }
    }

    fun has(fn: String): Boolean = exec.submit(Callable {
        (js?.evaluate("typeof plugin !== 'undefined' && typeof plugin[${JSONObject.quote(fn)}] === 'function'", "has.js") as? Boolean) ?: false
    }).get(10, TimeUnit.SECONDS)

    /**
     * A newer plugin on GitHub (the latest release's standalone.js): downloaded and used from the next start.
     * Returns true when one was fetched.
     */
    fun checkUpdate(): Boolean = runCatching {
        val rel = http.newCall(Request.Builder().url("https://api.github.com/repos/$REPO/releases/latest").header("User-Agent", "Couchmate").build()).execute().use { r ->
            if (!r.isSuccessful) return false
            JSONObject(r.body?.string() ?: "{}")
        }
        val assets = rel.optJSONArray("assets") ?: return false
        val url = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == "standalone.js" }
            ?.optString("browser_download_url") ?: return false
        val text = http.newCall(Request.Builder().url(url).header("User-Agent", "Couchmate").build()).execute().use { r ->
            if (!r.isSuccessful) return false
            r.body?.string() ?: return false
        }
        if (!text.contains("var plugin") || !newer(versionOf(text), version)) return false
        downloaded.writeText(text)
        Log.i("CouchmatePlugin", "IPTV plugin ${versionOf(text)} downloaded from GitHub")
        true
    }.getOrDefault(false)

    fun close() {
        exec.submit { runCatching { js?.close() }; js = null }
        exec.shutdown()
        pool.shutdown()
    }

    companion object {
        const val REPO = "valonia/couchmate-iptv"
        /** Marks a failed fetch for the plugin's prelude (which turns it into a JS exception). */
        private const val ERR = "\u0000ERR:"

        private val PRELUDE = """
            var host = {
              fetch: function (url, options) {
                var r = __host.fetch(String(url), options ? String(options) : '{}');
                if (r.indexOf('\u0000ERR:') === 0) throw new Error(r.slice(5));
                return r;
              },
              fetchMany: function (urls) { return __host.fetchMany(String(urls)); },
              settings: function () { return __host.settings(); },
              watched: function (ids) { return __host.watched(String(ids)); },
              log: function (t) { __host.log(String(t)); },
            };
            var console = { log: function () { host.log(Array.prototype.join.call(arguments, ' ')); } };
            console.warn = console.log; console.error = console.log;
            function __call(fn, argsJson) {
              try {
                if (typeof plugin === 'undefined' || typeof plugin[fn] !== 'function') return JSON.stringify({ missing: true });
                var r = plugin[fn].apply(plugin, JSON.parse(argsJson));
                return JSON.stringify({ ok: r === undefined ? null : r });
              } catch (e) {
                return JSON.stringify({ error: String((e && e.message) || e) });
              }
            }
        """.trimIndent()

        fun versionOf(src: String): String = Regex("""var PLUGIN_VERSION = "([0-9.]+)"""").find(src)?.groupValues?.get(1) ?: "0"

        fun newer(a: String, b: String): Boolean {
            val x = a.split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }
                if (p != q) return p > q
            }
            return false
        }
    }
}
