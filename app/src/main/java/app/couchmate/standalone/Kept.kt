package app.couchmate.standalone

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Fetching for standalone mode, and what is kept on the TV: the catalogue (groups, channels, films, series) is
 * streamed straight into files – a big provider's lists are tens of megabytes, never held whole in memory – and
 * shown from them at once next time while a fresh copy is fetched in the background. The guide is not kept.
 */
class Kept(context: Context) {
    val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
    val pool = Executors.newFixedThreadPool(6)

    private val dir = File(context.filesDir, "standalone/cache").apply {
        mkdirs()
        // A provider no longer used leaves files behind – gone after two weeks untouched.
        listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 14 * 24 * 3600_000L }?.forEach { it.delete() }
    }
    private val refreshedAt = ConcurrentHashMap<String, Long>()
    private val loadLock = Any()

    fun file(url: String) = File(dir, MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })

    /** A short answer as text (the guide, a film's or a series' details) – not kept. */
    fun text(url: String): String =
        http.newCall(request(url)).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.string() ?: ""
        }

    /** Streams the answer into its file (written whole, then swapped in). Throws when it failed. */
    fun save(url: String) {
        refreshedAt[url] = System.currentTimeMillis()
        val f = file(url)
        val tmp = File(f.path + "." + Thread.currentThread().id + ".tmp")
        try {
            http.newCall(request(url)).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val body = r.body ?: throw IOException("empty")
                tmp.outputStream().use { out -> body.byteStream().copyTo(out, 64 * 1024) }
            }
            if (tmp.length() == 0L) throw IOException("empty")
            // The same as what is kept: the old file stays (its time too), so what was read from it still holds –
            // e.g. the search index is not built again for nothing.
            if (f.exists() && f.length() == tmp.length() && checksum(f) == checksum(tmp)) return
            synchronized(this) { tmp.renameTo(f) || run { f.delete(); tmp.renameTo(f) } }
        } finally { tmp.delete() }
    }

    /**
     * The kept file at once (a fresh copy fetched in the background, at most every [refreshMs]) – or, the first
     * time, fetched now.
     */
    fun kept(url: String, refreshMs: Long = 30 * 60_000L): File {
        val f = file(url)
        if (!f.exists()) { save(url); return f }
        // Counted from when it was last fetched – also across restarts (the file's time), so a restart does not
        // fetch everything again.
        if (System.currentTimeMillis() - maxOf(refreshedAt[url] ?: 0L, f.lastModified()) > refreshMs) {
            refreshedAt[url] = System.currentTimeMillis()
            pool.submit { runCatching { save(url) } }
        }
        return f
    }

    /**
     * Loads lists into their files one at a time (a small TV's memory) – [force] fetches again even what is kept.
     * [progress] gets (done, total). Returns the problems (empty when all went well).
     */
    fun load(urls: List<String>, force: Boolean, progress: (Int, Int) -> Unit = { _, _ -> }): List<String> = synchronized(loadLock) {
        val todo = if (force) urls else urls.filter { !file(it).exists() }
        val problems = mutableListOf<String>()
        todo.forEachIndexed { i, u ->
            progress(i, todo.size)
            runCatching { save(u) }.onFailure { problems += (it.message ?: it.javaClass.simpleName) }
        }
        progress(todo.size, todo.size)
        problems
    }

    private fun checksum(f: File): Long {
        val crc = java.util.zip.CRC32()
        f.inputStream().buffered(256 * 1024).use { s ->
            val buf = ByteArray(256 * 1024)
            while (true) { val n = s.read(buf); if (n <= 0) break; crc.update(buf, 0, n) }
        }
        return crc.value
    }

    private fun request(url: String) = Request.Builder().url(url).header("User-Agent", "Couchmate").build()

    fun close() { pool.shutdown() }
}
