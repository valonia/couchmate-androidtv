package app.couchmate.standalone

import android.util.Log
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Timer
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.timer

/**
 * A tiny Couchmate server inside the app, for standalone mode: the same HTTP API and room (WebSocket) as the real
 * server, so the rest of the app works unchanged – it simply connects to 127.0.0.1. Plays from one plugin (the
 * standalone IPTV plugin in [PluginRuntime]); keeps the favourites and history in the app's own files.
 */
class LocalServer(port: Int, private val pin: String, private val sources: () -> List<Standalone.Source>, dir: File) : NanoWSD("127.0.0.1", port) {
    private val store = LocalStore(dir)
    /** The plugin running a playlist (its id is the plugin id the app sees). */
    private fun runtime(id: String): PluginRuntime =
        sources().firstOrNull { it.playlist.id == id }?.runtime ?: throw Exception(app.couchmate.I18n.lookup("This playlist is turned off"))
    private fun defaultPlugin(): String = sources().firstOrNull()?.playlist?.id ?: "iptv"
    private val room = LocalRoom(store, ::runtime, ::defaultPlugin)

    // ------------------------------------------------------------------ WebSocket: the room

    override fun openWebSocket(handshake: IHTTPSession): WebSocket = object : WebSocket(handshake) {
        override fun onOpen() { room.attach(this) }
        override fun onClose(code: WebSocketFrame.CloseCode?, reason: String?, initiatedByRemote: Boolean) { room.detach(this) }
        override fun onMessage(frame: WebSocketFrame) {
            runCatching { room.handle(this, JSONObject(frame.textPayload)) }.onFailure { Log.w(TAG, "message: ${it.message}") }
        }
        override fun onPong(pong: WebSocketFrame?) {}
        override fun onException(e: IOException?) { room.detach(this) }
    }

    // ------------------------------------------------------------------ HTTP: the API

    override fun serveHttp(session: IHTTPSession): Response = try {
        route(session)
    } catch (e: Exception) {
        Log.w(TAG, "${session.uri}: ${e.message}")
        json(JSONObject().put("error", e.message ?: "Error"), Response.Status.INTERNAL_ERROR)
    }

    private fun route(s: IHTTPSession): Response {
        val p = s.uri
        val q = s.parameters.mapValues { it.value.firstOrNull() ?: "" }
        if (p == "/api/info") return json(JSONObject().put("app", "Couchmate").put("name", "Couchmate").put("version", "standalone").put("ready", true))
        if ((s.headers["x-pin"] ?: q["pin"]) != pin) return json(JSONObject().put("error", "Wrong PIN code").put("code", "pin"), Response.Status.UNAUTHORIZED)
        val params = q.filterKeys { it != "pin" && it != "lang" && it != "_" }
        var m: MatchResult?
        return when {
            p == "/api/auth" -> json(JSONObject().put("ok", true).put("name", "Couchmate"))
            p == "/api/menu" -> json(menu())
            p.startsWith("/api/view/").also { m = Regex("^/api/view/([a-z0-9_-]+)/([A-Za-z0-9_-]+)$").find(p) } && m != null ->
                json(localize(runtime(m!!.groupValues[1]).call("view", JSONArray().put(m!!.groupValues[2]).put(JSONObject(params)))) ?: JSONObject())
            p.startsWith("/api/data/").also { m = Regex("^/api/data/([a-z0-9_-]+)/([A-Za-z0-9_-]+)$").find(p) } && m != null ->
                // Lists (a group can hold thousands of films) carry no texts to translate – not copied again.
                data(m!!.groupValues[1], m!!.groupValues[2], params).let { d -> json(if (m!!.groupValues[2] in LISTS) d else localize(d) ?: JSONObject.NULL) }
            p == "/api/search" -> json(localize(search(q["q"] ?: "")) ?: JSONArray())
            p == "/api/history" -> json(store.history)
            p == "/api/favorites" -> json(store.favorites)
            p == "/api/reminders" -> json(JSONArray())
            p == "/api/state" -> json(JSONObject().put("state", room.state).put("members", JSONArray()))
            p == "/api/i18n" -> json(JSONObject().put("lang", "en").put("translations", JSONObject()).put("complete", true))
            p.startsWith("/api/prepare/") -> json(JSONObject().put("ok", true), Response.Status.ACCEPTED)
            p.startsWith("/api/qualities/") -> json(JSONArray())
            p.startsWith("/api/call/") -> json(JSONObject().put("ok", true).put("notice", JSONObject.NULL))
            else -> json(JSONObject().put("error", "Not found"), Response.Status.NOT_FOUND)
        }
    }

    private fun menu(): JSONArray {
        val out = JSONArray()
        out.put(JSONObject().put("core", "favorites").put("plugin", JSONObject.NULL).put("id", "favorites").put("title", app.couchmate.I18n.lookup("Favorites")))
        out.put(JSONObject().put("core", "history").put("plugin", JSONObject.NULL).put("id", "history").put("title", app.couchmate.I18n.lookup("History")))
        // Each playlist has rows of its own – named after it when there is more than one.
        val all = sources()
        for (src in all) {
            val entries = runCatching { src.runtime.call("menu") as? JSONArray }.getOrNull() ?: JSONArray()
            for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                val title = text(e.opt("title")).let { if (all.size > 1) "${src.playlist.name} · $it" else it }
                out.put(JSONObject().put("plugin", src.playlist.id).put("id", e.optString("id")).put("title", title).put("icon", e.opt("icon") ?: JSONObject.NULL))
            }
        }
        return out
    }

    /** The same shapes the real server gives for the names the apps know. */
    private fun data(plugin: String, name: String, params: Map<String, String>): Any {
        val d = runtime(plugin).call("data", JSONArray().put(name).put(JSONObject(params)))
        return when (name) {
            "group" -> JSONObject().put("message", JSONObject.NULL).put("items", withPlugin((d as? JSONObject)?.optJSONArray("items") ?: d as? JSONArray ?: JSONArray(), plugin))
            "channels" -> withPlugin(d as? JSONArray ?: JSONArray(), plugin)
            "guide" -> d as? JSONArray ?: JSONArray()
            "epg" -> d as? JSONObject ?: JSONObject()
            else -> d ?: JSONObject.NULL
        }
    }

    private fun search(query: String): JSONArray {
        if (query.trim().length < 2) return JSONArray()
        val out = JSONArray()
        for (src in sources()) {
            val r = nativeSearch(src.runtime, query) ?: runCatching { src.runtime.call("search", JSONArray().put(query)) as? JSONObject }.getOrNull() ?: continue
            val sections = JSONArray()
            val list = r.optJSONArray("sections") ?: JSONArray()
            for (i in 0 until list.length()) {
                val sec = list.getJSONObject(i)
                val items = withPlugin(sec.optJSONArray("items") ?: JSONArray(), src.playlist.id)
                if (items.length() > 0) sections.put(JSONObject().put("id", sec.optString("id")).put("title", sec.opt("title")).put("style", sec.optString("style", "landscape")).put("items", items))
            }
            if (sections.length() > 0) out.put(JSONObject().put("plugin", src.playlist.id).put("name", src.playlist.name).put("sections", sections))
        }
        return out
    }

    /**
     * The app's own search over the kept lists (fast, and the plugin stays free for the menus meanwhile) – null when
     * the plugin has none to offer (M3U, an older plugin): then the plugin searches itself.
     */
    private fun nativeSearch(rt: PluginRuntime, query: String): JSONObject? {
        val sources = rt.searchSources().takeIf { it.isNotEmpty() } ?: return null
        val sections = JSONArray()
        for (s in sources) {
            val items = SearchIndex.search(s, rt.keptFile(s.url), query) ?: continue
            sections.put(JSONObject().put("id", s.id).put("title", s.spec.opt("title") ?: s.id).put("style", s.spec.optString("style", "poster")).put("items", items))
        }
        return JSONObject().put("sections", sections)
    }

    private fun withPlugin(a: JSONArray, plugin: String): JSONArray {
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { if (!it.has("plugin")) it.put("plugin", plugin) }
        return a
    }

    private fun json(body: Any, status: Response.Status = Response.Status.OK): Response =
        NanoHTTPD.newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString()).apply { addHeader("Cache-Control", "no-store") }

    fun shutdown() { room.close(); stop() }

    /** For the plugin (host.watched). */
    fun watched(plugin: String, ids: JSONArray): JSONObject = room.watched(plugin, ids)

    companion object { private const val TAG = "CouchmateLocal" }
}

// ---------------------------------------------------------------------- texts

/** { "$t": "…", vars } → the text in the TV's language (or English) with its values filled in. */
private val LISTS = setOf("group", "channels", "guide")

fun localize(v: Any?): Any? = when (v) {
    is JSONObject -> if (v.has("\$t") && v.opt("\$t") is String) text(v) else JSONObject().also { o -> v.keys().forEach { k -> o.put(k, localize(v.opt(k)) ?: JSONObject.NULL) } }
    is JSONArray -> JSONArray().also { a -> for (i in 0 until v.length()) a.put(localize(v.opt(i)) ?: JSONObject.NULL) }
    else -> v
}

fun text(v: Any?): String = when (v) {
    null, JSONObject.NULL -> ""
    is JSONObject -> if (v.has("\$t")) {
        // In the TV's language when the app carries a translation (there is no server to translate it).
        var s = app.couchmate.I18n.lookup(v.optString("\$t"))
        v.optJSONObject("vars")?.let { vars -> vars.keys().forEach { k -> s = s.replace("{$k}", text(vars.opt(k))) } }
        s
    } else v.toString()
    else -> v.toString()
}

// ---------------------------------------------------------------------- favourites and history

class LocalStore(private val dir: File) {
    private val favFile = File(dir, "favorites.json")
    private val histFile = File(dir, "history.json")
    val favorites: JSONArray = read(favFile)
    val history: JSONArray = read(histFile)

    private fun read(f: File) = runCatching { JSONArray(f.readText()) }.getOrDefault(JSONArray())
    @Synchronized fun saveFavorites() = runCatching { favFile.writeText(favorites.toString()) }
    @Synchronized fun saveHistory() = runCatching { histFile.writeText(history.toString()) }

    fun find(a: JSONArray, key: String): Int = (0 until a.length()).firstOrNull { a.optJSONObject(it)?.optString("key") == key } ?: -1
}

// ---------------------------------------------------------------------- the room

/** One room for the TVs connected to this app (usually just this one): what plays, paused or not, and where. */
class LocalRoom(private val store: LocalStore, private val runtimeOf: (String) -> PluginRuntime, private val defaultPlugin: () -> String) {
    private class Client(val ws: NanoWSD.WebSocket) { var name: String? = null; var watching = false; var readyVersion = -1 }

    private val clients = CopyOnWriteArrayList<Client>()
    val state = JSONObject()
        .put("media", JSONObject.NULL).put("paused", true).put("waiting", false).put("position", 0.0).put("refTime", now())
        .put("version", 0).put("changedBy", JSONObject.NULL).put("action", JSONObject.NULL)
        .put("upNext", JSONObject.NULL).put("preparedNext", JSONObject.NULL).put("reminder", JSONObject.NULL)
    private var waitTimer: Timer? = null
    private val progressTimer = timer("couchmate-room", daemon = true, initialDelay = 15000, period = 15000) { synchronized(this@LocalRoom) { noteProgress() } }

    private fun now() = System.currentTimeMillis()
    private fun media(): JSONObject? = state.optJSONObject("media")

    @Synchronized fun position(): Double {
        val pos = state.optDouble("position", 0.0)
        return if (state.optBoolean("paused")) pos else pos + maxOf(0L, now() - state.optLong("refTime")) / 1000.0
    }

    fun attach(ws: NanoWSD.WebSocket) { clients.add(Client(ws)) }
    fun detach(ws: NanoWSD.WebSocket) { clients.removeAll { it.ws === ws } }
    fun close() { progressTimer.cancel(); waitTimer?.cancel() }

    private fun send(c: Client, msg: JSONObject) { runCatching { synchronized(c.ws) { c.ws.send(msg.toString()) } } }
    private fun broadcast(msg: JSONObject) { val t = msg.toString(); clients.forEach { c -> runCatching { synchronized(c.ws) { c.ws.send(t) } } } }
    private fun stateMsg() = JSONObject().put("type", "state").put("state", JSONObject(state.toString())).put("serverTime", now())
    private fun broadcastState() = broadcast(stateMsg())
    private fun members() = JSONArray().apply { clients.filter { it.name != null }.forEachIndexed { i, c -> put(JSONObject().put("id", "c$i").put("name", c.name).put("device", "").put("watching", c.watching)) } }
    private fun broadcastMembers() = broadcast(JSONObject().put("type", "members").put("members", members()))

    // ---- favourites

    private val groups = mapOf(
        "series" to Triple("Series", 10, "poster"), "movie" to Triple("Movies", 20, "poster"), "channel" to Triple("Channels", 30, "guide"),
        "episode" to Triple("Series", 10, "poster"),
    )
    private fun favoritesMsg(): JSONObject {
        val list = JSONArray()
        for (i in 0 until store.favorites.length()) {
            val f = JSONObject(store.favorites.getJSONObject(i).toString())
            val kind = f.optString("kind")
            val g = groups[kind] ?: Triple("Other", 99, "landscape")
            list.put(f.put("group", JSONObject().put("id", kind.ifEmpty { "other" }).put("title", g.first).put("order", g.second).put("style", g.third)))
        }
        return JSONObject().put("type", "favorites").put("favorites", list)
    }

    // ---- history

    private fun noteProgress() {
        val m = media() ?: return
        if (m.optBoolean("live")) return
        val i = store.find(store.history, "${m.optString("plugin")}:${m.optString("id")}")
        if (i < 0) return
        store.history.getJSONObject(i).put("position", position()).put("lastAt", now())
        store.saveHistory()
    }

    private fun touchHistory(m: JSONObject, by: String?, pos: Double) {
        val key = "${m.optString("plugin")}:${m.optString("id")}"
        val i = store.find(store.history, key)
        val old = if (i >= 0) store.history.getJSONObject(i) else null
        val entry = JSONObject().put("key", key).put("plugin", m.optString("plugin")).put("id", m.optString("id"))
            .put("kind", m.opt("kind")).put("title", m.opt("title")).put("subtitle", m.opt("subtitle")).put("image", m.opt("image"))
            .put("live", m.optBoolean("live")).put("startedBy", by ?: JSONObject.NULL).put("startedAt", now()).put("lastAt", now())
            .put("position", if (m.optBoolean("live")) 0.0 else pos).put("duration", old?.opt("duration") ?: JSONObject.NULL)
        val rest = JSONArray().apply { put(entry); for (j in 0 until store.history.length()) if (j != i) put(store.history.get(j)) }
        while (store.history.length() > 0) store.history.remove(0)
        for (j in 0 until minOf(rest.length(), 300)) store.history.put(rest.get(j))
        store.saveHistory()
        broadcast(JSONObject().put("type", "history_changed"))
    }

    private fun setDuration(d: Double) {
        val m = media() ?: return
        val i = store.find(store.history, "${m.optString("plugin")}:${m.optString("id")}")
        if (i < 0 || d <= 0) return
        store.history.getJSONObject(i).put("duration", d)
        store.saveHistory()
    }

    /** For the plugin (host.watched): how far the room got in these items. */
    fun watched(pluginId: String, ids: JSONArray): JSONObject {
        val out = JSONObject()
        val want = (0 until ids.length()).map { ids.optString(it) }.toSet()
        for (i in 0 until store.history.length()) {
            val e = store.history.getJSONObject(i)
            if (e.optString("plugin") != pluginId || e.optString("id") !in want) continue
            val pos = e.optDouble("position", 0.0); val dur = e.optDouble("duration", 0.0)
            out.put(e.optString("id"), JSONObject().put("position", pos).put("duration", if (dur > 0) dur else JSONObject.NULL)
                .put("finished", dur > 0 && pos >= dur * 0.95).put("at", e.optLong("lastAt")).put("by", e.opt("startedBy")))
        }
        return out
    }

    // ---- playback

    private fun mutate(by: String?, action: String, fn: () -> Unit) {
        waitTimer?.cancel(); waitTimer = null
        noteProgress()
        fn()
        if (action == "load") media()?.let { touchHistory(it, by, state.optDouble("position", 0.0)) }
        state.put("version", state.optInt("version") + 1).put("changedBy", by ?: JSONObject.NULL).put("action", action)
        broadcastState()
        // Waiting for the players to have it buffered – at most a few seconds.
        if (state.optBoolean("waiting")) {
            val v = state.optInt("version")
            waitTimer = timer(initialDelay = 8000, period = 60000) { cancel(); synchronized(this@LocalRoom) { if (state.optInt("version") == v && state.optBoolean("waiting")) startPlayback() } }
        }
    }

    private fun startPlayback() {
        state.put("paused", false).put("waiting", false).put("refTime", now()).put("version", state.optInt("version") + 1).put("action", "play")
        broadcastState()
    }

    private fun checkReady() {
        if (!state.optBoolean("waiting")) return
        val v = state.optInt("version")
        if (clients.filter { it.name != null && it.watching }.all { it.readyVersion == v }) startPlayback()
    }

    private fun playerSpec(raw: JSONObject?): JSONObject {
        val r = raw ?: JSONObject()
        val channels = r.optBoolean("channels"); val guide = r.optBoolean("guide")
        val keys = JSONObject().put("ok", "pause").put("up", "info").put("down", "settings").put("left", "none").put("right", "settings")
        r.optJSONObject("keys")?.let { k -> for (n in listOf("ok", "up", "down", "left", "right")) k.optString(n).takeIf { it.isNotEmpty() }?.let { v ->
            keys.put(n, if (v in listOf("channels", "channel_up", "channel_down") && !channels || v == "chat" || v == "queue") "none" else v)
        } }
        val settings = JSONArray()
        val list = r.optJSONArray("settings") ?: JSONArray().put(JSONObject().put("type", "quality")).put(JSONObject().put("type", "audio")).put(JSONObject().put("type", "subtitles"))
        for (i in 0 until list.length()) list.optJSONObject(i)?.let { s ->
            if (s.optString("type") in listOf("quality", "audio", "subtitles", "captions")) settings.put(JSONObject().put("id", s.optString("type")).put("type", s.optString("type")).put("title", text(s.opt("title"))))
        }
        return JSONObject().put("keys", keys).put("settings", settings).put("channels", channels).put("guide", guide).put("queue", false)
            .put("overlay", r.optJSONObject("overlay")?.let { localize(it) } ?: JSONObject.NULL)
            .put("upNextBefore", 0)
    }

    private fun load(c: Client, pluginId: String, id: String, position: Double, meta: JSONObject) {
        val r = runtimeOf(pluginId).call("resolve", JSONArray().put(id)) as? JSONObject ?: throw Exception("Nothing to play")
        val url = r.optString("url")
        if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)) throw Exception("The plugin gave no stream")
        val live = if (r.has("live")) r.optBoolean("live") else meta.optBoolean("live")
        val media = JSONObject().put("plugin", pluginId).put("id", id)
            .put("kind", r.opt("kind") ?: meta.opt("kind") ?: JSONObject.NULL)
            .put("title", text(r.opt("title")).ifEmpty { text(meta.opt("title")) }.ifEmpty { id })
            .put("subtitle", text(r.opt("subtitle")).ifEmpty { text(meta.opt("subtitle")) }.ifEmpty { null } ?: JSONObject.NULL)
            .put("image", r.opt("image") ?: meta.opt("image") ?: JSONObject.NULL)
            .put("live", live).put("url", url).put("type", r.optString("type").ifEmpty { if (url.contains(".m3u8")) "hls" else "file" })
            .put("audio", false).put("captions", false).put("chat", false)
            .put("player", playerSpec(r.optJSONObject("player")))
        synchronized(this) {
            for (o in clients) if (o.name != null) o.watching = true
            mutate(c.name, "load") {
                state.put("preparedNext", JSONObject.NULL).put("media", media).put("refTime", now())
                if (live) state.put("position", 0.0).put("paused", false).put("waiting", false)
                else state.put("position", maxOf(0.0, position)).put("paused", true).put("waiting", true)
            }
            broadcastMembers()
        }
    }

    @Synchronized fun handle(ws: NanoWSD.WebSocket, msg: JSONObject) {
        val c = clients.firstOrNull { it.ws === ws } ?: return
        when (msg.optString("type")) {
            "hello" -> {
                c.name = msg.optString("name").ifEmpty { "Guest" }
                send(c, stateMsg())
                send(c, favoritesMsg())
                send(c, JSONObject().put("type", "reminders").put("reminders", JSONArray()))
                broadcastMembers()
            }
            "lang" -> send(c, stateMsg())
            "ping" -> send(c, JSONObject().put("type", "pong").put("t", msg.opt("t")).put("s", now()))
            "watching" -> { c.watching = msg.optBoolean("value"); broadcastMembers(); checkReady() }
            "ready" -> {
                msg.optDouble("duration", 0.0).takeIf { it > 0 }?.let { setDuration(it) }
                if (msg.optInt("version", -2) == state.optInt("version")) { c.readyVersion = msg.optInt("version"); checkReady() }
            }
            "duration" -> setDuration(msg.optDouble("value", 0.0))
            "load" -> {
                val id = msg.optString("id")
                val pos = msg.optDouble("position", 0.0)
                val meta = msg.optJSONObject("meta") ?: JSONObject()
                val plugin = msg.optString("plugin").ifEmpty { defaultPlugin() }
                // Asking the plugin takes a moment – not while holding the room.
                Thread {
                    runCatching { load(c, plugin, id, pos, meta) }.onFailure { e -> send(c, JSONObject().put("type", "error").put("text", e.message ?: "Error")) }
                }.start()
            }
            "toggle" -> if (media() != null) { if (state.optBoolean("paused") && !state.optBoolean("waiting")) play(c.name) else pause(c.name) }
            "play" -> play(c.name)
            "pause" -> pause(c.name)
            "seek" -> seek(c.name, msg.optDouble("position", 0.0))
            "stop" -> if (media() != null) mutate(c.name, "stop") { state.put("media", JSONObject.NULL).put("paused", true).put("waiting", false).put("position", 0.0) }
            "fav_add" -> msg.optJSONObject("item")?.let { addFavorite(c, it) }
            "fav_remove" -> { val i = store.find(store.favorites, msg.optString("key")); if (i >= 0) { store.favorites.remove(i); store.saveFavorites(); broadcast(favoritesMsg()) } }
            "history_remove" -> { val i = store.find(store.history, msg.optString("key")); if (i >= 0) { store.history.remove(i); store.saveHistory() }; broadcast(JSONObject().put("type", "history_changed")) }
            "history_clear" -> { while (store.history.length() > 0) store.history.remove(0); store.saveHistory(); broadcast(JSONObject().put("type", "history_changed")) }
        }
    }

    private fun play(by: String?) {
        val m = media() ?: return
        if (m.optBoolean("live")) { if (state.optBoolean("paused")) mutate(by, "play") { state.put("paused", false).put("refTime", now()) } }
        else if (state.optBoolean("paused") && !state.optBoolean("waiting")) mutate(by, "play") { state.put("waiting", true) }
    }

    private fun pause(by: String?) {
        if (media() == null || (state.optBoolean("paused") && !state.optBoolean("waiting"))) return
        mutate(by, "pause") { state.put("position", position()).put("paused", true).put("waiting", false) }
    }

    private fun seek(by: String?, p: Double) {
        val m = media() ?: return
        if (m.optBoolean("live")) return
        val wasPlaying = !state.optBoolean("paused") || state.optBoolean("waiting")
        mutate(by, "seek") { state.put("position", maxOf(0.0, p)).put("paused", true).put("waiting", wasPlaying) }
    }

    private fun addFavorite(c: Client, it: JSONObject) {
        val p = it.optString("plugin").ifEmpty { defaultPlugin() }
        val id = it.optString("id").ifEmpty { return }
        val key = "$p:$id"
        val i = store.find(store.favorites, key)
        if (i >= 0) return
        store.favorites.put(JSONObject().put("key", key).put("plugin", p).put("id", id).put("kind", it.opt("kind") ?: JSONObject.NULL)
            .put("title", text(it.opt("title"))).put("subtitle", it.opt("subtitle") ?: JSONObject.NULL).put("image", it.opt("image") ?: JSONObject.NULL)
            .put("live", it.optBoolean("live")).put("action", if (it.optString("action") == "open") "open" else "play").put("view", it.opt("view") ?: JSONObject.NULL)
            .put("addedBy", c.name ?: JSONObject.NULL).put("addedAt", System.currentTimeMillis()).put("newCount", 0))
        store.saveFavorites()
        broadcast(favoritesMsg())
    }
}
