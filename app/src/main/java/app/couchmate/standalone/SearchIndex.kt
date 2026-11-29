package app.couchmate.standalone

import android.util.JsonReader
import android.util.JsonToken
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * The catalogue of a kept list (live TV, films, series), read once, streaming, into a small index of names and the
 * few fields an item needs: for searching, for finding one entry by its id and for a group's channels. A list of a
 * hundred thousand films takes a few seconds to read and a fraction of a second to search.
 */
object SearchIndex {
    /** One searchable list, as the plugin describes it. */
    class Source(val spec: JSONObject) {
        val id: String = spec.optString("id")
        val url: String = spec.optString("url")
        val fields: List<String> = spec.optJSONArray("fields")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        val nameAt = fields.indexOf("name").coerceAtLeast(0)
    }

    private class Index(val modified: Long, val keys: Array<String>, val values: Array<Array<String?>>) {
        /** Row by the first field (the provider's id). */
        val byId = HashMap<String, Int>(values.size * 2).apply { this@Index.values.forEachIndexed { i, row -> row[0]?.let { put(it, i) } } }
    }

    private val indexes = ConcurrentHashMap<String, Index>()
    private val building = ConcurrentHashMap.newKeySet<String>()

    /** Searches one list: the best [limit] items, ranked like the plugin ranks them. Null when its list is not kept yet. */
    fun search(src: Source, file: File?, query: String, limit: Int = 40): JSONArray? {
        val index = indexFor(src, file) ?: return null
        val phrase = searchable(query)
        val words = phrase.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return JSONArray()
        val hits = ArrayList<Pair<Int, Int>>()
        for (i in index.keys.indices) {
            val r = rank(index.keys[i], words, phrase)
            if (r >= 0) hits += i to r
        }
        hits.sortWith(compareBy<Pair<Int, Int>> { it.second }.thenBy { index.keys[it.first].length })
        val out = JSONArray()
        val seen = HashSet<String>()
        for ((i, _) in hits) {
            val item = itemOf(src, index.values[i]) ?: continue
            if (!seen.add(item.optString("id"))) continue
            out.put(item)
            if (out.length() >= limit) break
        }
        return out
    }

    /** One entry as an item, by the provider's id (the first field). */
    fun item(src: Source, file: File?, rawId: String): JSONObject? {
        val index = indexFor(src, file) ?: return null
        return index.byId[rawId]?.let { itemOf(src, index.values[it]) }
    }

    /** One field of an entry, by the provider's id. */
    fun field(src: Source, file: File?, rawId: String, field: String): String? {
        val index = indexFor(src, file) ?: return null
        val at = src.fields.indexOf(field).takeIf { it >= 0 } ?: return null
        return index.byId[rawId]?.let { index.values[it][at] }
    }

    /** Every entry whose [field] is [value], as items in the list's order (e.g. the channels of one group). */
    fun itemsWhere(src: Source, file: File?, field: String, value: String): JSONArray {
        val out = JSONArray()
        val index = indexFor(src, file) ?: return out
        val at = src.fields.indexOf(field).takeIf { it >= 0 } ?: return out
        for (row in index.values) if (row[at] == value) itemOf(src, row)?.let { out.put(it) }
        return out
    }

    /** Builds the index now if there is none (in the background: a search that comes first waits for it). */
    fun prepare(src: Source, file: File?) { if (file != null && file.exists()) indexFor(src, file) }

    private fun indexFor(src: Source, file: File?): Index? {
        if (file == null || !file.exists()) return indexes[src.url]
        val have = indexes[src.url]
        if (have == null) return synchronized(src.url.intern()) { indexes[src.url] ?: build(src, file)?.also { indexes[src.url] = it } }
        // A fresher list: rebuilt beside, the old one answers meanwhile.
        if (file.lastModified() != have.modified && building.add(src.url)) {
            thread(name = "couchmate-index") {
                try { build(src, file)?.let { indexes[src.url] = it } } finally { building.remove(src.url) }
            }
        }
        return have
    }

    private fun build(src: Source, file: File): Index? = try {
        val started = System.currentTimeMillis()
        val modified = file.lastModified()
        val keys = ArrayList<String>(16384)
        val values = ArrayList<Array<String?>>(16384)
        JsonReader(file.bufferedReader(Charsets.UTF_8, 64 * 1024)).use { r ->
            if (r.peek() != JsonToken.BEGIN_ARRAY) return null
            r.beginArray()
            while (r.hasNext()) {
                if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue }
                val row = arrayOfNulls<String>(src.fields.size)
                r.beginObject()
                while (r.hasNext()) {
                    val at = src.fields.indexOf(r.nextName())
                    if (at < 0) { r.skipValue(); continue }
                    row[at] = when (r.peek()) {
                        JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
                        JsonToken.BOOLEAN -> r.nextBoolean().toString()
                        else -> { r.skipValue(); null }
                    }
                }
                r.endObject()
                val name = row[src.nameAt] ?: continue
                keys += searchable(name)
                values += row
            }
            r.endArray()
        }
        Log.i("CouchmateLocal", "search index ${src.id}: ${keys.size} entries in ${System.currentTimeMillis() - started} ms")
        Index(modified, keys.toTypedArray(), values.toTypedArray())
    } catch (e: Exception) {
        Log.w("CouchmateLocal", "search index ${src.id}: ${e.message}")
        null
    }

    private val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val EXT = Regex("^[A-Za-z0-9]{1,8}$")
    private val PLACEHOLDER = Regex("\\{([a-z_]+)\\}")

    /** The item the plugin's template describes, filled from one entry (null when its id would be unsafe). */
    private fun itemOf(src: Source, row: Array<String?>): JSONObject? {
        val defaults = src.spec.optJSONObject("defaults")
        fun value(field: String): String? {
            val at = src.fields.indexOf(field)
            val v = if (at >= 0) row[at]?.trim() else null
            val ok = !v.isNullOrEmpty() && (field != "container_extension" || EXT.matches(v))
            return if (ok) v else defaults?.optString(field)?.takeIf { it.isNotEmpty() }
        }
        val template = src.spec.optJSONObject("item") ?: return null
        val out = JSONObject()
        for (key in template.keys()) {
            val t = template.opt(key)
            if (t !is String) { out.put(key, t); continue }
            var bad = false
            val filled = PLACEHOLDER.replace(t) { m ->
                val v = value(m.groupValues[1]) ?: ""
                if (key == "id" && !ID.matches(v) && m.groupValues[1] != "container_extension") bad = true
                v
            }
            if (bad) return null
            when (key) {
                "title" -> out.put(key, (if (src.spec.optBoolean("cleanTitle")) cleanTitle(filled) else filled).take(200))
                "image" -> out.put(key, if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(filled)) filled else JSONObject.NULL)
                "number" -> out.put(key, filled.toIntOrNull()?.takeIf { it > 0 } ?: JSONObject.NULL)
                else -> out.put(key, filled)
            }
        }
        return out
    }

    // ---- the same text rules as the plugin

    private val MARKS = Regex("\\p{Mn}+")
    private val GROUPS = Regex("[\\[(|][^\\])|]*[\\])|]")
    private val NON_WORD = Regex("[^a-z0-9]+")
    private val BRACKETS = Regex("\\s*[\\[(][^\\])]*[\\])]")
    private val SPACES = Regex("\\s{2,}")

    fun searchable(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD).replace(MARKS, "").lowercase()
            .replace(GROUPS, " ").replace(NON_WORD, " ").trim()

    private fun cleanTitle(name: String): String = name.replace(BRACKETS, "").replace(SPACES, " ").trim().ifEmpty { name }

    fun rank(key: String, words: List<String>, phrase: String): Int {
        for (w in words) if (!key.contains(w)) return -1
        if (key == phrase) return 0
        if (key.startsWith(phrase)) return 1
        if (words.all { key.startsWith(it) || key.contains(" $it") }) return 2
        return 3
    }
}
