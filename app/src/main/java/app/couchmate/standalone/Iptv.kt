package app.couchmate.standalone

import android.content.res.AssetManager
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import app.couchmate.Playlist
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * IPTV in standalone mode, straight against the provider – Xtream codes (live TV, films, series, the guide) or an
 * M3U playlist (live TV). One per playlist. It answers what the local server asks (menu, views, lists, the guide,
 * search, what to play) with the same shapes the server's IPTV plugin gives, so the app draws it the same way.
 * The big lists are read from the kept files, streaming; only small indexes stay in memory.
 */
class Iptv(
    private val kept: Kept,
    val playlist: Playlist,
    private val assets: AssetManager,
    /** From the history: { id: { position, duration, finished, at } }. */
    private val watched: (JSONArray) -> JSONObject,
) {
    private val m3uMode = playlist.source == "m3u"
    private val xtUrl = playlist.xtreamUrl.trim().trimEnd('/')
    private val xtUser = playlist.user.trim()
    private val xtPass = playlist.pass.trim()
    private val m3uUrl = playlist.m3uUrl.trim()
    val configured = if (m3uMode) m3uUrl.isNotEmpty() else xtUrl.isNotEmpty() && xtUser.isNotEmpty() && xtPass.isNotEmpty()

    // ------------------------------------------------------------------ small helpers

    private fun t(s: String, vararg vars: Pair<String, Any?>): JSONObject =
        JSONObject().put("\$t", s).apply { if (vars.isNotEmpty()) put("vars", JSONObject().apply { vars.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } }) }

    private fun str(v: Any?): String = when (v) { null, JSONObject.NULL -> ""; else -> v.toString() }
    private fun clean(v: Any?, max: Int) = str(v).replace(CONTROL, "").trim().take(max)
    private fun cleanTitle(name: String) = name.replace(BRACKETS, "").replace(SPACES, " ").trim().ifEmpty { name }
    private fun img(v: Any?): Any = clean(v, 1000).takeIf { HTTP.containsMatchIn(it) } ?: JSONObject.NULL
    private fun rating(v: Any?): Any = str(v).toDoubleOrNull()?.takeIf { it > 0 } ?: JSONObject.NULL
    private fun orNull(s: String): Any = s.ifEmpty { null } ?: JSONObject.NULL
    private fun pad2(n: Int) = n.toString().padStart(2, '0')
    private fun clock(sec: Double): String {
        val s = maxOf(0, Math.round(sec).toInt())
        return if (s >= 3600) "${s / 3600}:${pad2(s / 60 % 60)}:${pad2(s % 60)}" else "${s / 60}:${pad2(s % 60)}"
    }
    private fun b64(v: Any?): String {
        val s = str(v)
        if (s.isEmpty() || s.length % 4 != 0 || !B64.matches(s)) return s
        return runCatching { String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull()?.takeUnless { it.contains('�') } ?: s
    }
    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")

    /** A player_api address (the same one each time, so what is kept is found again). */
    private fun api(vararg params: Pair<String, String>): String =
        "$xtUrl/player_api.php?" + (listOf("username" to xtUser, "password" to xtPass) + params).joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

    private fun streamUrl(kind: String, id: String, ext: String) = "$xtUrl/$kind/${enc(xtUser)}/${enc(xtPass)}/$id.$ext"

    private val memo = ConcurrentHashMap<String, Pair<Long, Any>>()
    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> memo(key: String, ttlMs: Long, make: () -> T): T {
        memo[key]?.let { (at, v) -> if (System.currentTimeMillis() - at < ttlMs) return v as T }
        return make().also { memo[key] = System.currentTimeMillis() to it }
    }

    /** A JSON answer as a list of objects (Xtream sometimes sends an object of objects instead of an array). */
    private fun objects(v: Any?): List<JSONObject> = when (v) {
        is JSONArray -> (0 until v.length()).mapNotNull { v.optJSONObject(it) }
        is JSONObject -> v.keys().asSequence().mapNotNull { v.optJSONObject(it) }.toList()
        else -> emptyList()
    }
    private fun parse(text: String): Any? = text.trim().let { if (it.startsWith("[")) JSONArray(it) else if (it.startsWith("{")) JSONObject(it) else null }

    // ------------------------------------------------------------------ Xtream lists

    private data class Kind(val cats: String, val items: String)
    private val kinds = mapOf(
        "live" to Kind("get_live_categories", "get_live_streams"),
        "movies" to Kind("get_vod_categories", "get_vod_streams"),
        "series" to Kind("get_series_categories", "get_series"),
    )

    /** The catalogues as indexes – for search, for one entry by id, for a group's channels. */
    private val catalog: Map<String, SearchIndex.Source> by lazy {
        mapOf(
            "live" to SearchIndex.Source(JSONObject().put("id", "live").put("title", t("Live TV")).put("style", "channels").put("url", api("action" to "get_live_streams"))
                .put("fields", JSONArray(listOf("stream_id", "name", "stream_icon", "num", "category_id")))
                .put("item", JSONObject().put("id", "live:{stream_id}").put("kind", "channel").put("live", true).put("title", "{name}").put("image", "{stream_icon}").put("number", "{num}"))),
            "movies" to SearchIndex.Source(JSONObject().put("id", "movies").put("title", t("Movies")).put("style", "poster").put("url", api("action" to "get_vod_streams")).put("cleanTitle", true)
                .put("fields", JSONArray(listOf("stream_id", "name", "stream_icon", "container_extension"))).put("defaults", JSONObject().put("container_extension", "mp4"))
                .put("item", JSONObject().put("id", "movie:{stream_id}:{container_extension}").put("kind", "movie").put("action", "open").put("view", "film").put("title", "{name}").put("image", "{stream_icon}"))),
            "series" to SearchIndex.Source(JSONObject().put("id", "series").put("title", t("Series")).put("style", "poster").put("url", api("action" to "get_series")).put("cleanTitle", true)
                .put("fields", JSONArray(listOf("series_id", "name", "cover")))
                .put("item", JSONObject().put("id", "series:{series_id}").put("kind", "series").put("action", "open").put("view", "show").put("title", "{name}").put("image", "{cover}"))),
        )
    }
    /** The whole catalogue changes slowly – fetched again at most every 6 hours ("Update" in the settings: at once). */
    private fun catalogFile(kind: String): File? = catalog[kind]?.let { runCatching { kept.kept(it.url, CATALOG_REFRESH_MS) }.getOrNull() }

    private fun categories(kind: String): List<Pair<String, String>> {
        if (m3uMode) return if (kind == "live") m3u().groups else emptyList()
        val url = api("action" to kinds.getValue(kind).cats)
        val f = kept.kept(url)
        return memo("cats:$url:${f.lastModified()}", 30 * 60_000L) {
            objects(parse(f.readText())).map { str(it.opt("category_id")) to (clean(it.opt("category_name"), 200).ifEmpty { "Unknown" }) }.filter { ID.matches(it.first) }
        }
    }

    /** The items of one group – read straight from its kept list. */
    private fun groupItems(kind: String, group: String): JSONArray {
        if (m3uMode) {
            if (kind != "live") return JSONArray()
            return JSONArray().apply { m3u().channels.filter { group.isEmpty() || group == "all" || it.group == group }.forEach { put(it.item()) } }
        }
        val url = if (group.isEmpty() || group == "all") api("action" to kinds.getValue(kind).items)
            else api("action" to kinds.getValue(kind).items, "category_id" to group)
        val f = kept.kept(url)
        return memo("group:$url:${f.lastModified()}", 10 * 60_000L) {
            JSONArray().apply { readObjects(f) { o -> toItem(kind, o)?.let { put(it) } } }
        }
    }

    /** Reads a JSON list of objects from a file, one object at a time (arrays inside keep their plain values). */
    private fun readObjects(f: File, each: (Map<String, Any?>) -> Unit) {
        JsonReader(f.bufferedReader(Charsets.UTF_8, 64 * 1024)).use { r ->
            fun obj(): Map<String, Any?> {
                val m = HashMap<String, Any?>()
                r.beginObject()
                while (r.hasNext()) {
                    val k = r.nextName()
                    m[k] = when (r.peek()) {
                        JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
                        JsonToken.BOOLEAN -> r.nextBoolean().toString()
                        JsonToken.BEGIN_ARRAY -> {
                            val l = ArrayList<String?>()
                            r.beginArray()
                            while (r.hasNext()) if (r.peek() == JsonToken.STRING || r.peek() == JsonToken.NUMBER) l += r.nextString() else r.skipValue()
                            r.endArray(); l
                        }
                        else -> { r.skipValue(); null }
                    }
                }
                r.endObject()
                return m
            }
            when (r.peek()) {
                JsonToken.BEGIN_ARRAY -> { r.beginArray(); while (r.hasNext()) if (r.peek() == JsonToken.BEGIN_OBJECT) each(obj()) else r.skipValue(); r.endArray() }
                JsonToken.BEGIN_OBJECT -> { r.beginObject(); while (r.hasNext()) { r.nextName(); if (r.peek() == JsonToken.BEGIN_OBJECT) each(obj()) else r.skipValue() }; r.endObject() }
                else -> {}
            }
        }
    }

    private fun first(v: Any?): Any? = if (v is List<*>) v.firstOrNull() else v

    private fun toItem(kind: String, x: Map<String, Any?>): JSONObject? = when (kind) {
        "live" -> str(x["stream_id"]).takeIf { ID.matches(it) }?.let { id ->
            JSONObject().put("id", "live:$id").put("kind", "channel").put("live", true).put("title", clean(x["name"], 200))
                .put("image", img(x["stream_icon"])).put("number", str(x["num"]).toIntOrNull()?.takeIf { it > 0 } ?: JSONObject.NULL)
        }
        "movies" -> str(x["stream_id"]).takeIf { ID.matches(it) }?.let { id ->
            val ext = str(x["container_extension"]).takeIf { EXT.matches(it) } ?: "mp4"
            val name = clean(x["name"], 200)
            JSONObject().put("id", "movie:$id:$ext").put("kind", "movie").put("action", "open").put("view", "film")
                .put("title", cleanTitle(name)).put("image", img(x["stream_icon"])).put("description", orNull(clean(x["plot"], 1000)))
                .put("year", orNull(clean(x["year"], 8).ifEmpty { YEAR.find(str(x["name"]))?.groupValues?.get(1) ?: "" }))
                .put("genre", orNull(clean(x["genre"], 100))).put("rating", rating(x["rating"]))
        }
        "series" -> str(x["series_id"]).takeIf { ID.matches(it) }?.let { id ->
            JSONObject().put("id", "series:$id").put("kind", "series").put("action", "open").put("view", "show")
                .put("title", cleanTitle(clean(x["name"], 200))).put("image", img(x["cover"])).put("backdrop", img(first(x["backdrop_path"])))
                .put("description", orNull(clean(x["plot"], 1000))).put("year", orNull(clean(x["releaseDate"] ?: x["release_date"], 10).take(4)))
                .put("genre", orNull(clean(x["genre"], 100))).put("rating", rating(x["rating"]))
        }
        else -> null
    }

    // ------------------------------------------------------------------ M3U

    private class Channel(val n: Int, val title: String, val image: Any, val group: String, val url: String) {
        fun item(): JSONObject = JSONObject().put("id", "live:$n").put("kind", "channel").put("live", true).put("title", title).put("image", image).put("number", n + 1)
    }
    private class M3u(val channels: List<Channel>, val groups: List<Pair<String, String>>)

    private fun m3u(): M3u {
        val f = kept.kept(m3uUrl)
        return memo("m3u:${f.lastModified()}", 6 * 3600_000L) {
            val channels = ArrayList<Channel>()
            val groups = ArrayList<Pair<String, String>>()
            val seen = HashMap<String, String>()
            var info: Triple<String, Any, String>? = null
            f.bufferedReader().useLines { lines ->
                for (raw in lines) {
                    val line = raw.trim()
                    if (line.isEmpty()) continue
                    if (line.startsWith("#EXTINF")) {
                        fun attr(n: String) = Regex("$n=\"([^\"]*)\"").find(line)?.groupValues?.get(1) ?: ""
                        info = Triple(clean(line.substring(line.lastIndexOf(',') + 1), 200), img(attr("tvg-logo")), clean(attr("group-title"), 200).ifEmpty { "Channels" })
                        continue
                    }
                    if (line.startsWith("#")) continue
                    val i = info ?: continue
                    val gid = seen.getOrPut(i.third) { "g${seen.size}".also { groups += it to i.third } }
                    channels += Channel(channels.size, i.first.ifEmpty { "Channel ${channels.size + 1}" }, i.second, gid, line)
                    info = null
                }
            }
            M3u(channels, groups)
        }
    }

    // ------------------------------------------------------------------ the guide

    private class Programme(val title: String, val description: String?, val start: Long, val end: Long) {
        fun json(): JSONObject = JSONObject().put("title", title).put("description", description ?: JSONObject.NULL).put("start", start).put("end", end)
    }

    private fun liveId(id: String) = LIVE_ID.find(id)?.groupValues?.get(1)

    private fun shortEpg(sid: String, limit: Int): List<Programme> {
        if (m3uMode) return emptyList()
        val url = api("action" to "get_short_epg", "stream_id" to sid, "limit" to limit.toString())
        return memo("epg:$url", 10 * 60_000L) {
            val d = parse(kept.text(url)) as? JSONObject ?: JSONObject()
            objects(d.opt("epg_listings")).map {
                Programme(clean(b64(it.opt("title")), 200), clean(b64(it.opt("description")), 1000).ifEmpty { null },
                    str(it.opt("start_timestamp")).toLongOrNull() ?: 0, str(it.opt("stop_timestamp")).toLongOrNull() ?: 0)
            }
        }
    }

    private fun channelName(id: String): String {
        val sid = liveId(id) ?: return ""
        if (m3uMode) return m3u().channels.getOrNull(sid.toIntOrNull() ?: -1)?.title ?: ""
        return clean(catalog["live"]?.let { SearchIndex.field(it, catalogFile("live"), sid, "name") }, 200)
    }

    /** A guide that only names the channel ("dummy" programmes) says nothing – left out. */
    private fun realOnly(list: List<Programme>, name: String): List<Programme> {
        val n = name.trim().lowercase()
        return if (n.isNotEmpty() && list.isNotEmpty() && list.all { it.title.trim().lowercase() == n }) emptyList() else list
    }

    /** 24/7 channels: their show all day. */
    private fun guessed(name: String): List<Programme>? {
        if (!Regex("^24/7\\s", RegexOption.IGNORE_CASE).containsMatchIn(name)) return null
        val show = name.replace(Regex("^24/7\\s*", RegexOption.IGNORE_CASE), "").replace(Regex("\\[[^]]*]"), " ")
            .replace(Regex("(\\s+(FHD|UHD|HD|SD|4K|[A-Z]{2}))+\\s*$"), "").trim()
        val now = System.currentTimeMillis() / 1000
        val start = now - now % 3600
        return if (show.isNotEmpty()) listOf(Programme(show, null, start, start + 24 * 3600)) else null
    }

    private fun epgFor(ids: List<String>): JSONObject {
        val now = System.currentTimeMillis() / 1000
        val wanted = ids.take(60)
        // Fetched side by side first; the loop below then finds them remembered.
        if (!m3uMode) wanted.mapNotNull { liveId(it) }.map { sid -> kept.pool.submit { runCatching { shortEpg(sid, 6) } } }
            .forEach { runCatching { it.get(30, TimeUnit.SECONDS) } }
        val out = JSONObject()
        for (id in wanted) {
            val sid = liveId(id) ?: continue
            val name = channelName(id)
            var l = runCatching { realOnly(shortEpg(sid, 6), name).filter { it.end > now }.sortedBy { it.start }.take(4) }.getOrDefault(emptyList())
            if (l.isEmpty()) l = guessed(name) ?: emptyList()
            if (l.isNotEmpty()) out.put(id, JSONArray().apply { l.forEach { put(it.json()) } })
        }
        return out
    }

    private fun guideFor(id: String): JSONArray {
        val sid = liveId(id) ?: return JSONArray()
        val now = System.currentTimeMillis() / 1000
        val name = channelName(id)
        val real = runCatching { realOnly(shortEpg(sid, 200), name).filter { it.end > now }.take(120) }.getOrDefault(emptyList())
        return JSONArray().apply { (real.ifEmpty { guessed(name) ?: emptyList() }).forEach { put(it.json()) } }
    }

    // ------------------------------------------------------------------ series and films

    private class Episode(val id: String, val season: Int, val episode: Int, val label: String, val name: String?, val image: Any, val description: String?, val duration: Double?)
    private class Season(val season: Int, val episodes: List<Episode>)
    private class SeriesInfo(val title: String, val image: Any, val backdrop: Any, val description: String?, val year: String?, val genre: String?, val rating: Any, val seasons: List<Season>)

    private fun seriesInfo(seriesId: String): SeriesInfo {
        val url = api("action" to "get_series_info", "series_id" to seriesId)
        val f = kept.kept(url)
        return memo("series:$url:${f.lastModified()}", 10 * 60_000L) {
            val d = parse(f.readText()) as? JSONObject ?: JSONObject()
            val info = d.optJSONObject("info") ?: JSONObject()
            val eps = d.opt("episodes")
            // { "1": [episodes], ... } or [[episodes], ...] or a flat list.
            val groups: List<Pair<String?, Any?>> = when (eps) {
                is JSONArray -> (0 until eps.length()).map { null to eps.opt(it) }
                is JSONObject -> eps.keys().asSequence().map { it to eps.opt(it) }.toList()
                else -> emptyList()
            }
            val seasons = sortedMapOf<Int, MutableList<Episode>>()
            for ((key, value) in groups) {
                val list = when (value) { is JSONArray -> objects(value); is JSONObject -> if (value.has("id")) listOf(value) else emptyList(); else -> emptyList() }
                for (e in list) {
                    val season = str(e.opt("season")).toIntOrNull() ?: key?.toIntOrNull() ?: 0
                    val num = str(e.opt("episode_num")).toIntOrNull() ?: 0
                    val ext = str(e.opt("container_extension")).takeIf { EXT.matches(it) } ?: "mp4"
                    val eid = str(e.opt("id")).takeIf { ID.matches(it) } ?: continue
                    val ei = e.optJSONObject("info")
                    seasons.getOrPut(season) { ArrayList() } += Episode(
                        "episode:$eid:$ext:$seriesId", season, num, "S${pad2(season)}E${pad2(num)}", clean(e.opt("title"), 200).ifEmpty { null },
                        img(ei?.opt("movie_image")), clean(ei?.opt("plot"), 1000).ifEmpty { null }, ei?.optDouble("duration_secs")?.takeIf { it > 0 },
                    )
                }
            }
            SeriesInfo(
                clean(info.opt("name"), 200), img(info.opt("cover")), img(info.optJSONArray("backdrop_path")?.optString(0)),
                clean(info.opt("plot"), 1500).ifEmpty { null }, clean(info.opt("releaseDate") ?: info.opt("release_date"), 10).take(4).ifEmpty { null },
                clean(info.opt("genre"), 100).ifEmpty { null }, rating(info.opt("rating")),
                seasons.map { (s, l) -> Season(s, l.sortedBy { it.episode }) },
            )
        }
    }

    private fun episodeItem(info: SeriesInfo, e: Episode): JSONObject = JSONObject().put("id", e.id).put("kind", "episode")
        .put("title", e.name ?: t("Episode {n}", "n" to e.episode)).put("subtitle", e.label)
        .put("image", if (e.image != JSONObject.NULL) e.image else info.image).put("description", e.description ?: JSONObject.NULL)
        .put("duration", e.duration ?: JSONObject.NULL)

    private class Progress(val seen: Boolean, val started: Boolean, val position: Double, val duration: Double, val at: Long)

    private fun progressOf(w: JSONObject, id: String, ownDuration: Double?): Progress {
        val x = w.optJSONObject(id) ?: return Progress(false, false, 0.0, ownDuration ?: 0.0, 0)
        val position = x.optDouble("position", 0.0)
        val duration = x.optDouble("duration", 0.0).takeIf { it > 0 } ?: ownDuration ?: 0.0
        val seen = x.optBoolean("finished") || (duration > 0 && duration - position <= minOf(300.0, duration * 0.08))
        return Progress(seen, !seen && position >= 30, Math.round(position).toDouble(), duration, x.optLong("at"))
    }

    private fun remaining(p: Progress): JSONObject {
        val left = maxOf(1, Math.round((p.duration - p.position) / 60).toInt())
        return if (left >= 60) t("{h} h {m} min remaining", "h" to left / 60, "m" to left % 60) else t("{m} min remaining", "m" to left)
    }

    // ------------------------------------------------------------------ views

    private val templates = ConcurrentHashMap<String, String>()
    private fun template(name: String): JSONObject =
        JSONObject(templates.getOrPut(name) { assets.open("iptv/$name.json").bufferedReader().use { it.readText() } })

    private fun findById(node: Any?, id: String): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.optString("id") == id && node.optString("type") == "list") return node
                for (k in node.keys()) findById(node.opt(k), id)?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) findById(node.opt(i), id)?.let { return it }
        }
        return null
    }

    /** Removes from every "children" list the parts that hold the list [id] (e.g. the groups column for one group). */
    private fun removeHolding(node: Any?, id: String) {
        if (node is JSONObject) {
            node.optJSONArray("children")?.let { kids ->
                for (i in kids.length() - 1 downTo 0) {
                    val k = kids.opt(i)
                    if (k is JSONObject && (k.optString("id") == id || (k.optString("type") != "list" && findById(k, id) != null && k.optJSONArray("children")?.let { c -> (0 until c.length()).any { c.optJSONObject(it)?.optString("id") == id } } == true))) kids.remove(i)
                    else removeHolding(k, id)
                }
            }
        }
    }

    /** Removes just the list [id] (the row around it stays – e.g. the favourite button next to the seasons). */
    private fun removeList(node: Any?, id: String) {
        if (node !is JSONObject) return
        node.optJSONArray("children")?.let { kids ->
            for (i in kids.length() - 1 downTo 0) {
                val k = kids.opt(i)
                if (k is JSONObject && k.optString("type") == "list" && k.optString("id") == id) kids.remove(i) else removeList(k, id)
            }
        }
    }

    private fun groupsJson(groups: List<Pair<String, String>>) = JSONArray().apply { groups.forEach { (id, title) -> put(JSONObject().put("id", id).put("title", title)) } }

    private fun liveView(groups: List<Pair<String, String>>): JSONObject {
        val v = template("live")
        val first = groups.firstOrNull()
        v.getJSONObject("state").put("group", first?.first ?: JSONObject.NULL).put("groupTitle", first?.second ?: "").put("channel", JSONObject.NULL)
        if (groups.size > 1) findById(v, "groups")?.put("items", groupsJson(groups)) else removeHolding(v, "groups")
        return v
    }

    private fun postersView(menu: String, groups: List<Pair<String, String>>): JSONObject {
        val v = template("posters_$menu")
        v.getJSONObject("state").put("group", groups.firstOrNull()?.first ?: JSONObject.NULL).put("focused", JSONObject.NULL)
        if (groups.size > 1) findById(v, "groups")?.put("items", groupsJson(groups)) else removeHolding(v, "groups")
        return v
    }

    private fun seriesView(seasons: List<JSONObject>, startSeason: String?, startEpisode: String?, item: JSONObject): JSONObject {
        val v = template("series")
        val list = seasons.filter { (it.optJSONArray("items")?.length() ?: 0) > 0 }
        val start = list.firstOrNull { it.optString("id") == startSeason } ?: list.firstOrNull()
        v.getJSONObject("state").put("season", start?.optString("id") ?: JSONObject.NULL).put("episodes", start?.optJSONArray("items") ?: JSONArray())
        if (list.size > 1) findById(v, "seasons")?.put("items", JSONArray(list))?.put("initial", start?.optString("id"))
        else removeList(v, "seasons")
        findById(v, "episodes")?.let { if (startEpisode != null) it.put("initial", startEpisode) else it.remove("initial") }
        v.put("view", JSONObject().put("item", item))
        return v
    }

    private fun filmView(item: JSONObject, p: Progress?): JSONObject {
        val v = template("film")
        val children = v.getJSONArray("children")
        val buttons = children.getJSONObject(2).getJSONArray("children")
        if (p != null && p.started) {
            buttons.put(0, JSONObject().put("type", "button").put("text", t("▶ Continue from {time}", "time" to clock(p.position))).put("autofocus", true)
                .put("onClick", JSONObject().put("play", "{{view.item}}").put("position", p.position)))
            val rest = (1 until buttons.length()).map { buttons.get(it) }
            while (buttons.length() > 1) buttons.remove(1)
            buttons.put(JSONObject().put("type", "button").put("text", t("↺ Start over")).put("onClick", JSONObject().put("play", "{{view.item}}").put("position", 0)))
            rest.forEach { buttons.put(it) }
            val row = JSONArray()
            if (p.at > 0) row.put(JSONObject().put("type", "time").put("value", p.at / 1000).put("format", "datetime").put("style", "soft").put("size", 14))
            if (p.duration > 0) row.put(JSONObject().put("type", "text").put("text", remaining(p)).put("style", "soft").put("size", 14).put("padding", JSONArray(listOf(if (p.at > 0) 24 else 0, 0, 0, 0))))
            val col = JSONArray().put(JSONObject().put("type", "row").put("align", "center").put("children", row))
            if (p.duration > 0) col.put(JSONObject().put("type", "progress").put("value", "%.3f".format(java.util.Locale.ROOT, minOf(1.0, p.position / p.duration))).put("width", 420).put("padding", JSONArray(listOf(0, 8, 0, 0))))
            children.put(JSONObject().put("type", "column").put("padding", JSONArray(listOf(14, 4, 0, 0))).put("children", col))
        } else if (p != null && p.seen) {
            buttons.put(JSONObject().put("type", "text").put("text", t("✓ Seen")).put("color", "accent").put("bold", true).put("size", 15).put("padding", JSONArray(listOf(10, 8, 10, 8))))
        }
        v.put("view", JSONObject().put("item", item))
        return v
    }

    private fun message(text: JSONObject) = JSONObject().put("type", "column").put("padding", 20)
        .put("children", JSONArray().put(JSONObject().put("type", "text").put("text", text).put("style", "dim")))

    // ------------------------------------------------------------------ what the local server asks

    private val livePlayer by lazy {
        JSONObject().put("keys", JSONObject().put("ok", "channels").put("up", "channels").put("down", "settings").put("left", "channel_up").put("right", "channel_down"))
            .put("channels", true).put("guide", true).put("settings", playerSettings()).put("overlay", template("live_overlay"))
    }
    private fun vodPlayer() = JSONObject().put("keys", JSONObject().put("ok", "pause").put("up", "info").put("down", "settings").put("left", "seek_back").put("right", "seek_forward"))
        .put("settings", playerSettings())
    private fun playerSettings() = JSONArray().put(JSONObject().put("type", "audio").put("title", t("Audio"))).put(JSONObject().put("type", "subtitles").put("title", t("Subtitles")))

    fun menu(): JSONArray {
        if (!configured) return JSONArray()
        val out = JSONArray().put(JSONObject().put("id", "live").put("title", t("Live TV")).put("icon", ICON_LIVE))
        if (!m3uMode) {
            out.put(JSONObject().put("id", "movies").put("title", t("Movies")).put("icon", ICON_MOVIES))
            out.put(JSONObject().put("id", "series").put("title", t("Series")).put("icon", ICON_SERIES))
        }
        return out
    }

    fun view(id: String, params: Map<String, String>): JSONObject {
        if (!configured) return message(t("Add your IPTV provider in the settings."))
        return when (id) {
            "live" -> liveView(categories("live"))
            "movies", "series" -> postersView(id, categories(id))
            "show" -> {
                val sid = Regex("^series:([A-Za-z0-9_-]{1,64})$").find(params["id"] ?: "")?.groupValues?.get(1) ?: return message(t("Nothing here."))
                val info = seriesInfo(sid)
                val item = JSONObject().put("id", params["id"]).put("kind", "series").put("action", "open").put("view", "show").put("title", info.title)
                    .put("image", info.image).put("backdrop", info.backdrop).put("description", info.description ?: JSONObject.NULL)
                    .put("year", info.year ?: JSONObject.NULL).put("genre", info.genre ?: JSONObject.NULL).put("rating", info.rating)
                val all = info.seasons.flatMap { s -> s.episodes }
                val w = runCatching { watched(JSONArray(all.map { it.id })) }.getOrDefault(JSONObject())
                fun episode(e: Episode): JSONObject {
                    val it = episodeItem(info, e).put("minutes", e.duration?.let { d -> maxOf(1, Math.round(d / 60).toInt()) } ?: JSONObject.NULL)
                    val p = progressOf(w, e.id, e.duration)
                    if (p.seen) it.put("seen", true)
                    else if (p.started) {
                        it.put("resume", p.position).put("resumeLabel", clock(p.position))
                        if (p.duration > 0) it.put("progress", "%.3f".format(java.util.Locale.ROOT, minOf(1.0, p.position / p.duration))).put("left", remaining(p))
                        if (p.at > 0) it.put("lastAt", Math.round(p.at / 1000.0))
                    }
                    return it
                }
                // Where to carry on: the episode last paused in, else the one after the last seen.
                val paused = all.map { it to progressOf(w, it.id, it.duration) }.filter { it.second.started }.maxByOrNull { it.second.at }?.first
                val target = paused ?: run {
                    val main = all.filter { it.season != 0 }
                    val last = main.indexOfLast { progressOf(w, it.id, it.duration).seen }
                    if (last >= 0) main.getOrNull(last + 1) else null
                }
                val seasons = info.seasons.map { s ->
                    JSONObject().put("id", s.season.toString()).put("title", if (s.season != 0) t("Season {n}", "n" to s.season) else t("Extras"))
                        .put("items", JSONArray().apply { s.episodes.forEach { put(episode(it)) } })
                }
                seriesView(seasons, target?.season?.toString(), target?.id, item)
            }
            "film" -> {
                val m = Regex("^movie:([A-Za-z0-9_-]{1,64}):([A-Za-z0-9]{1,8})$").find(params["id"] ?: "") ?: return message(t("Nothing here."))
                val hit = catalog["movies"]?.let { SearchIndex.item(it, catalogFile("movies"), m.groupValues[1]) }
                val d = runCatching { kept.kept(api("action" to "get_vod_info", "vod_id" to m.groupValues[1])).readText().let { parse(it) as? JSONObject } }.getOrNull()
                val i = d?.optJSONObject("info") ?: JSONObject()
                val seconds = i.optDouble("duration_secs", 0.0).takeIf { !it.isNaN() } ?: 0.0
                val director = clean(i.opt("director"), 200)
                val cast = clean(i.opt("cast") ?: i.opt("actors"), 400)
                val s = seconds.toLong()
                val item = JSONObject().put("id", params["id"]).put("kind", "movie").put("action", "open").put("view", "film")
                    .put("title", hit?.optString("title")?.takeIf { it.isNotEmpty() } ?: cleanTitle(clean(d?.optJSONObject("movie_data")?.opt("name") ?: i.opt("name"), 200)).ifEmpty { null } ?: t("Film"))
                    .put("image", hit?.opt("image")?.takeIf { it != JSONObject.NULL } ?: img(i.opt("movie_image") ?: i.opt("cover_big")))
                    .put("backdrop", img(i.optJSONArray("backdrop_path")?.optString(0)))
                    .put("description", orNull(clean(i.opt("plot") ?: i.opt("description"), 1500)))
                    .put("year", orNull(clean(i.opt("releasedate") ?: i.opt("release_date"), 10).take(4)))
                    .put("genre", orNull(clean(i.opt("genre"), 100))).put("rating", rating(i.opt("rating")))
                    .put("length", if (s > 0) (if (s >= 3600) t("{h} h {m} min", "h" to s / 3600, "m" to Math.round(s / 60.0) % 60) else t("{m} min", "m" to Math.round(s / 60.0))) else JSONObject.NULL)
                    .put("director", if (director.isNotEmpty()) t("Director: {name}", "name" to director) else JSONObject.NULL)
                    .put("cast", if (cast.isNotEmpty()) t("Cast: {names}", "names" to cast) else JSONObject.NULL)
                val w = runCatching { watched(JSONArray().put(params["id"])) }.getOrDefault(JSONObject())
                val p = progressOf(w, params["id"] ?: "", seconds.takeIf { it > 0 })
                filmView(item, p.takeIf { it.seen || it.started })
            }
            else -> message(t("Nothing here."))
        }
    }

    fun data(name: String, params: Map<String, String>): Any? = when (name) {
        "group" -> if (params["menu"] in kinds) groupItems(params["menu"]!!, params["group"] ?: "") else JSONArray()
        "epg" -> epgFor((params["ids"] ?: "").split(','))
        "guide" -> guideFor(params["id"] ?: "")
        "now" -> {
            val id = params["id"] ?: ""
            val now = System.currentTimeMillis() / 1000
            val list = epgFor(listOf(id)).optJSONArray(id)
            val progs = (0 until (list?.length() ?: 0)).map { list!!.getJSONObject(it) }
            val number: Any = liveId(id)?.let { sid ->
                if (m3uMode) sid.toIntOrNull()?.plus(1)
                else catalog["live"]?.let { SearchIndex.field(it, catalogFile("live"), sid, "num") }?.toIntOrNull()?.takeIf { it > 0 }
            } ?: JSONObject.NULL
            JSONObject().put("number", number)
                .put("now", progs.firstOrNull { it.optLong("start") <= now && it.optLong("end") > now } ?: JSONObject.NULL)
                .put("next", progs.firstOrNull { it.optLong("start") > now } ?: JSONObject.NULL)
        }
        "channels" -> {
            val sid = liveId(params["id"] ?: "")
            when {
                sid == null -> JSONArray()
                m3uMode -> {
                    val all = m3u().channels
                    val group = all.getOrNull(sid.toIntOrNull() ?: -1)?.group
                    JSONArray().apply { if (group != null) all.filter { it.group == group }.forEach { put(it.item()) } }
                }
                else -> catalog.getValue("live").let { src ->
                    val f = catalogFile("live")
                    SearchIndex.field(src, f, sid, "category_id")?.let { SearchIndex.itemsWhere(src, f, "category_id", it) } ?: JSONArray()
                }
            }
        }
        else -> null
    }

    fun search(query: String): JSONObject {
        val sections = JSONArray()
        if (m3uMode) {
            val phrase = SearchIndex.searchable(query)
            val words = phrase.split(' ').filter { it.isNotEmpty() }
            if (words.isNotEmpty()) {
                val hits = m3u().channels.map { it to SearchIndex.searchable(it.title) }.mapNotNull { (c, k) -> SearchIndex.rank(k, words, phrase).takeIf { it >= 0 }?.let { Triple(c, k, it) } }
                    .sortedWith(compareBy<Triple<Channel, String, Int>> { it.third }.thenBy { it.second.length }).take(40)
                sections.put(JSONObject().put("id", "live").put("title", t("Live TV")).put("style", "channels").put("items", JSONArray().apply { hits.forEach { put(it.first.item()) } }))
            }
        } else for (kind in listOf("live", "movies", "series")) {
            val src = catalog.getValue(kind)
            val items = SearchIndex.search(src, catalogFile(kind), query) ?: continue
            sections.put(JSONObject().put("id", kind).put("title", src.spec.opt("title")).put("style", src.spec.optString("style")).put("items", items))
        }
        return JSONObject().put("sections", sections)
    }

    fun resolve(id: String): JSONObject {
        Regex("^live:([A-Za-z0-9_-]{1,64})$").find(id)?.let { m ->
            if (m3uMode) {
                val c = m3u().channels.getOrNull(m.groupValues[1].toIntOrNull() ?: -1) ?: throw Exception("That channel is gone")
                return JSONObject().put("url", c.url).put("type", if (Regex("\\.m3u8(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(c.url)) "hls" else "file")
                    .put("live", true).put("kind", "channel").put("title", c.title).put("image", c.image).put("player", livePlayer)
            }
            val hit = catalog["live"]?.let { SearchIndex.item(it, catalogFile("live"), m.groupValues[1]) }
            return JSONObject().put("url", streamUrl("live", m.groupValues[1], "ts")).put("type", "file").put("live", true).put("kind", "channel")
                .put("title", hit?.opt("title") ?: JSONObject.NULL).put("image", hit?.opt("image") ?: JSONObject.NULL).put("player", livePlayer)
        }
        Regex("^movie:([A-Za-z0-9_-]{1,64}):([A-Za-z0-9]{1,8})$").find(id)?.let { m ->
            val hit = catalog["movies"]?.let { SearchIndex.item(it, catalogFile("movies"), m.groupValues[1]) }
            return JSONObject().put("url", streamUrl("movie", m.groupValues[1], m.groupValues[2])).put("type", "file").put("live", false).put("kind", "movie")
                .put("title", hit?.opt("title") ?: JSONObject.NULL).put("image", hit?.opt("image") ?: JSONObject.NULL).put("player", vodPlayer())
        }
        Regex("^episode:([A-Za-z0-9_-]{1,64}):([A-Za-z0-9]{1,8}):([A-Za-z0-9_-]{1,64})$").find(id)?.let { m ->
            val info = runCatching { seriesInfo(m.groupValues[3]) }.getOrNull()
            val e = info?.seasons?.flatMap { it.episodes }?.firstOrNull { it.id == id }
            return JSONObject().put("url", streamUrl("series", m.groupValues[1], m.groupValues[2])).put("type", "file").put("live", false).put("kind", "episode")
                .put("title", info?.title ?: JSONObject.NULL)
                .put("subtitle", e?.let { listOfNotNull(it.label, it.name).joinToString(" · ") } ?: JSONObject.NULL)
                .put("image", e?.image?.takeIf { it != JSONObject.NULL } ?: info?.image ?: JSONObject.NULL)
                .put("player", vodPlayer().put("upNextBefore", 10))
        }
        throw Exception("Unknown item")
    }

    /** The episode after this one (null for the last one, a film or a channel). */
    fun next(id: String): JSONObject? {
        val m = Regex("^episode:([^:]+):[^:]+:([A-Za-z0-9_-]{1,64})$").find(id) ?: return null
        val info = seriesInfo(m.groupValues[2])
        val all = info.seasons.flatMap { it.episodes }
        val i = all.indexOfFirst { it.id == id }
        val e = all.getOrNull(if (i < 0) -1 else i + 1) ?: return null
        return episodeItem(info, e).put("title", info.title).put("subtitle", listOfNotNull(e.label, e.name).joinToString(" · "))
    }

    /** Drops what is remembered (after "Update", so the fresh lists show at once). */
    fun forget() = memo.clear()

    /** Everything the menus open with – loaded when a playlist is added or updated. */
    fun warmUrls(): List<String> = when {
        !configured -> emptyList()
        m3uMode -> listOf(m3uUrl)
        else -> kinds.values.flatMap { listOf(api("action" to it.cats), api("action" to it.items)) }
    }

    /** Reads what search and the lists need into memory beforehand (in the background, after start). */
    fun prepare() {
        if (!configured) return
        if (m3uMode) { runCatching { m3u() }; return }
        catalog.forEach { (kind, src) -> runCatching { SearchIndex.prepare(src, catalogFile(kind)) } }
    }

    companion object {
        private const val CATALOG_REFRESH_MS = 6 * 3600_000L
        private val CONTROL = Regex("[\\u0000-\\u001f]")
        private val BRACKETS = Regex("\\s*[\\[(][^\\])]*[\\])]")
        private val SPACES = Regex("\\s{2,}")
        private val HTTP = Regex("^https?://", RegexOption.IGNORE_CASE)
        private val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        private val EXT = Regex("^[A-Za-z0-9]{1,8}$")
        private val B64 = Regex("^[A-Za-z0-9+/]+={0,2}$")
        private val YEAR = Regex("[\\[(]((?:19|20)\\d{2})[\\])]")
        private val LIVE_ID = Regex("^live:([A-Za-z0-9_-]{1,64})$")
        private const val ICON_LIVE = "M21 6h-7.59l3.29-3.29L16 2l-4 4-4-4-.71.71L10.59 6H3c-1.1 0-2 .89-2 2v12c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V8c0-1.11-.9-2-2-2zm0 14H3V8h18v12zM9 10v8l7-4z"
        private const val ICON_MOVIES = "M18 4l2 4h-3l-2-4h-2l2 4h-3l-2-4H8l2 4H7L5 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V4h-4z"
        private const val ICON_SERIES = "M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-8 12.5v-9l6 4.5-6 4.5z"
    }
}
