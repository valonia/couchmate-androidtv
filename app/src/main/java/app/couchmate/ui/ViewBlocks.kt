@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package app.couchmate.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.couchmate.Api
import app.couchmate.I18n
import app.couchmate.SyncClient
import app.couchmate.tr
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

// The second half of the view renderer: children of rows/columns/boxes, text, lists and the screens.

internal fun JSONObject.weight(): Float? = (opt("weight") as? Number)?.toFloat()?.takeIf { it > 0 }

internal fun JSONObject.children(): List<JSONObject> =
    optJSONArray("children")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

@Composable
internal fun RowScope.RowChildren(ctx: ViewContext, node: JSONObject) {
    for (c in node.children()) {
        val w = c.weight()
        with(ctx) { Block(c, if (w != null) Modifier.weight(w) else Modifier) }
    }
}

@Composable
internal fun ColumnScope.ColumnChildren(ctx: ViewContext, node: JSONObject) {
    for (c in node.children()) {
        val w = c.weight()
        with(ctx) { Block(c, if (w != null) Modifier.weight(w) else Modifier) }
    }
}

@Composable
internal fun BoxScope.BoxChildren(ctx: ViewContext, node: JSONObject) {
    for (c in node.children()) {
        with(ctx) { Block(c, if (c.has("align")) Modifier.align(alignOf(c.optString("align"))) else Modifier) }
    }
}

/** Text: "text", or "join" (parts with an empty binding are left out) with a "separator". */
@Composable
internal fun ViewContext.TextBlock(node: JSONObject, modifier: Modifier) {
    val content = node.optJSONArray("join")?.let { parts ->
        (0 until parts.length()).mapNotNull { i ->
            val part = parts.opt(i) as? String ?: return@mapNotNull null
            val bindings = BIND.findAll(part).map { expr(it.groupValues[1]) }.toList()
            if (bindings.isNotEmpty() && bindings.any { text(it).isEmpty() }) null else string(part).takeIf { it.isNotBlank() }
        }.joinToString(node.optString("separator").ifEmpty { "  ·  " })
    } ?: string(node.opt("text"))
    StyledText(node, content.ifEmpty { string(node.opt("fallback")) }, modifier)
}

/** A time: "time" (21:30, default), "day" (Today, Tomorrow, Tuesday 10 November) or "datetime". */
@Composable
internal fun ViewContext.TimeBlock(node: JSONObject, modifier: Modifier) {
    val sec = text(value(node.opt("value"))).toDoubleOrNull()?.toLong() ?: return
    val t = when (node.optString("format")) {
        "day" -> dayLabel(sec)
        "datetime" -> "${dayLabel(sec)} ${hhmm(sec)}"
        else -> hhmm(sec)
    }
    StyledText(node, t, modifier)
}

@Composable
internal fun ViewContext.StyledText(node: JSONObject, t: String, modifier: Modifier) {
    if (t.isEmpty()) return
    val style = node.optString("style")
    val st = styleOf(style)
    val explicit = string(node.opt("color")).ifEmpty { null }
    val color = explicit?.let { colorOf(it) } ?: st.color ?: if (style == "soft") LocalContentColor.current.copy(alpha = 0.7f) else LocalContentColor.current
    // One line in a focused card or row: scrolls sideways when it doesn't fit.
    val scroll = LocalFocused.current && node.optInt("maxLines", Int.MAX_VALUE) == 1
    Text(
        if (st.upper) t.uppercase(I18n.locale) else t,
        fontSize = (node.opt("size") as? Number)?.toFloat()?.sp ?: st.size,
        fontWeight = if (node.optBoolean("bold")) FontWeight.Bold else st.weight,
        color = color,
        letterSpacing = st.spacing,
        maxLines = node.optInt("maxLines", Int.MAX_VALUE),
        overflow = if (scroll) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = base(node, modifier).scrollWhen(scroll),
    )
}

internal fun toList(v: Any?): List<Any?> = when (v) {
    is JSONArray -> (0 until v.length()).map { v.opt(it) }
    is List<*> -> v
    else -> emptyList()
}

/** Extra data for a list's items ({ name, as, refresh }), fetched with ?ids=… and merged into each item as [as]. */
@Composable
internal fun ViewContext.rememberEnrich(spec: JSONObject, items: List<Any?>): Map<String, Any?> {
    val ids = items.mapNotNull { (it as? JSONObject)?.optString("id")?.takeIf { s -> s.isNotEmpty() } }.take(200)
    var extra by remember { mutableStateOf<Map<String, Any?>>(emptyMap()) }
    LaunchedEffect(ids) {
        if (ids.isEmpty()) return@LaunchedEffect
        while (true) {
            runCatching { api.data(plugin, spec.optString("name"), params(spec.optJSONObject("params")) + ("ids" to ids.joinToString(","))) }
                .getOrNull()?.let { r -> if (r is JSONObject) extra = r.keys().asSequence().associateWith { r.opt(it) } }
            val refresh = spec.optLong("refresh", 0)
            if (refresh <= 0) break
            delay(refresh * 1000)
        }
    }
    return extra
}

internal data class Heading(val text: String)

/**
 * A list or grid of items. Items come from "items" (a binding) or "data" (an array, or an object with "items").
 * focus: row | card | poster | pill | none – how an item looks and is focused. Actions: onFocus, onClick, onLongClick.
 */
@Composable
internal fun ViewContext.ListBlock(node: JSONObject, modifier: Modifier, grid: Boolean) {
    val spec = node.optJSONObject("data")
    val loaded = spec?.let { rememberData(it) }
    val raw: Any? = if (spec != null) loaded?.value?.let { if (it is JSONObject) it.opt("items") else it } else value(node.opt("items"))
    val items = toList(raw)
    val enrich = node.optJSONObject("enrich")
    val extra = if (enrich != null) rememberEnrich(enrich, items) else emptyMap()
    val shown = remember(items, extra) {
        if (extra.isEmpty()) items else items.map { o ->
            val obj = o as? JSONObject ?: return@map o
            val add = extra[obj.optString("id")] ?: return@map o
            JSONObject(obj.toString()).put(enrich!!.optString("as").ifEmpty { "extra" }, add)
        }
    }
    val template = node.optJSONObject("item") ?: return
    val style = node.optString("focus").ifEmpty { "row" }
    val channel = value(node.opt("channel")) as? JSONObject
    val listId = string(node.opt("id")).ifEmpty { "list" }
    val selected = string(node.opt("selected")).ifEmpty { null }
    // "initial" is only needed when focus enters the list – read then, so changing it does not redraw the list.
    val initial = { string(node.opt("initial")).ifEmpty { null } }
    val gap = dpOf(node.opt("gap")) ?: 2.dp
    val content = paddingOf(node.opt("padding")) ?: PaddingValues(0.dp)
    // Lists and grids fill the width unless the view says otherwise.
    val m = base(node, if (node.has("width")) modifier else modifier.fillMaxWidth(), skipPadding = true)

    when {
        spec != null && loaded?.value == null && loaded?.error != null -> { Message(tr("Error: {message}", "message" to loaded.error), error = true); return }
        // On its way: grey shapes like what is coming (rows, cards or posters).
        spec != null && loaded?.value == null -> {
            Box(m) {
                when {
                    grid -> SkeletonGrid(aspect = node.optDouble("aspect", 2.0 / 3.0).toFloat())
                    node.optString("direction") == "horizontal" -> SkeletonCards(
                        width = dpOf(node.opt("itemWidth")) ?: if (style == "poster") 140.dp else 240.dp,
                        aspect = if (style == "poster") node.optDouble("aspect", 2.0 / 3.0).toFloat() else 16f / 9f,
                    )
                    else -> SkeletonRows(height = dpOf(node.opt("itemHeight")) ?: 64.dp)
                }
            }
            return
        }
        shown.isEmpty() -> { Box(m) { node.optString("empty").takeIf { it.isNotEmpty() }?.let { Message(string(it)) } }; return }
    }

    // Stable keys: the item's id (the index if ids repeat or are missing).
    val keys = remember(shown) {
        val seen = HashSet<String>()
        shown.mapIndexed { i, o -> val id = (o as? JSONObject)?.optString("id").orEmpty(); if (id.isNotEmpty() && seen.add(id)) id else "#$i" }
    }
    val ctxFor = { o: Any? -> with(o, channel) }
    val isSelected = { o: Any? -> selected != null && (o as? JSONObject)?.optString("id") == selected }
    val longClick = node.has("onLongClick")

    if (grid) {
        val state = rememberLazyGridState()
        val entry = rememberFocusEntry(state, listId)
        entry.selected = { keys.indexOfFirst { it == selected }.takeIf { it >= 0 } }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(dpOf(node.opt("minWidth")) ?: 120.dp),
            state = state,
            modifier = m.focusEntry(entry) { val i = initial(); arrayOf<Any?>(entry.last, keys.indexOfFirst { it == i || it == selected }.takeIf { it >= 0 }) },
            contentPadding = content,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(dpOf(node.opt("rowGap")) ?: 16.dp),
        ) {
            itemsIndexed(shown, key = { i, _ -> keys[i] }) { i, o ->
                val c = ctxFor(o)
                ItemBox(
                    node, template, c, style, entry.item(i), isSelected(o),
                    onFocus = { entry.last = i; c.run(node.opt("onFocus")) },
                    onClick = { c.run(node.opt("onClick")) },
                    onLongClick = if (longClick) ({ c.run(node.opt("onLongClick")) }) else null,
                )
            }
        }
        Autofocus(node, entry, if (keys.isNotEmpty()) 0 else null)
        return
    }

    // Day headings between items ("sectionBy": "day", by their "start").
    val entries: List<Any?> = remember(shown, I18n.lang) {
        if (node.optString("sectionBy") != "day") shown else buildList {
            var last: String? = null
            for (o in shown) {
                val start = (o as? JSONObject)?.optLong("start") ?: 0
                val d = if (start > 0) dayLabel(start) else null
                if (d != null && d != last) { add(Heading(d)); last = d }
                add(o)
            }
        }
    }
    val indexOf = remember(shown) { shown.withIndex().associate { (i, o) -> System.identityHashCode(o) to i } }
    val state = rememberLazyListState()
    val entry = rememberFocusEntryByKey(state, listId)
    entry.selected = { keys.firstOrNull { it == selected } }
    val body: LazyListScope.() -> Unit = {
        itemsIndexed(entries, key = { n, o -> if (o is Heading) "h:${o.text}:$n" else keys[indexOf[System.identityHashCode(o)] ?: 0] }) { _, o ->
            if (o is Heading) {
                Text(o.text.uppercase(I18n.locale), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Faint, letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp))
            } else {
                val k = keys[indexOf[System.identityHashCode(o)] ?: 0]
                val c = ctxFor(o)
                ItemBox(
                    node, template, c, style, entry.item(k), isSelected(o),
                    onFocus = { entry.last = k; c.run(node.opt("onFocus")) },
                    onClick = { c.run(node.opt("onClick")) },
                    onLongClick = if (longClick) ({ c.run(node.opt("onLongClick")) }) else null,
                )
            }
        }
    }
    // The focused item went away (e.g. removed from the history): focus moves to the one now in its place instead
    // of falling out of the list to the menu.
    var hadFocus by remember { mutableStateOf(false) }
    var lostAt by remember { mutableStateOf(0L) }
    var prevKeys by remember { mutableStateOf(keys) }
    LaunchedEffect(keys) {
        val last = entry.last as? String
        val old = prevKeys
        prevKeys = keys
        if (last == null || last in keys || keys.isEmpty()) return@LaunchedEffect
        if (!hadFocus && android.os.SystemClock.elapsedRealtime() - lostAt > 1500) return@LaunchedEffect
        // A whole other list (e.g. the next season's episodes while browsing the seasons above): nothing was
        // removed – focus stays where it was moved to.
        if (!hadFocus && old.none { it in keys }) return@LaunchedEffect
        val at = old.indexOf(last).coerceAtLeast(0).coerceAtMost(keys.size - 1)
        entry.last = keys[at]
        // Twice: the row may not be laid out yet the first time.
        for (wait in longArrayOf(120, 350)) {
            delay(wait)
            entry.focus()
        }
    }
    val listMod = m.onFocusChanged { f ->
        if (hadFocus && !f.hasFocus) lostAt = android.os.SystemClock.elapsedRealtime()
        hadFocus = f.hasFocus
    }.focusEntry(entry) { val i = initial(); arrayOf<Any?>(entry.last, keys.firstOrNull { it == i } ?: keys.firstOrNull { it == selected }) }
    if (node.optString("direction") == "horizontal") {
        LazyRow(state = state, modifier = listMod, contentPadding = content, horizontalArrangement = Arrangement.spacedBy(gap), content = body)
    } else {
        LazyColumn(state = state, modifier = listMod, contentPadding = content, verticalArrangement = Arrangement.spacedBy(gap), content = body)
    }
    // "initial": the item to start on when the view opens (e.g. the episode to carry on with) – scrolled to first.
    val startKey = remember(keys) { initial()?.let { i -> keys.firstOrNull { it == i } } }
    Autofocus(node, entry, keys.firstOrNull(), startKey) { key ->
        val pos = entries.indexOfFirst { o -> o !is Heading && keys[indexOf[System.identityHashCode(o)] ?: 0] == key }
        if (pos >= 0) state.scrollToItem((pos - 1).coerceAtLeast(0))
    }
}

/**
 * "autofocus": true – the list takes focus when the view opens (unless coming back from the player): on its
 * "initial" item when it has one, else the one you were on, else the first.
 */
@Composable
internal fun Autofocus(node: JSONObject, entry: FocusEntry, first: Any?, start: Any? = null, scrollTo: suspend (Any) -> Unit = {}) {
    if (!node.optBoolean("autofocus") || first == null) return
    LaunchedEffect(Unit) {
        delay(120)
        if (entry.shouldRestore) return@LaunchedEffect
        if (start != null) { scrollTo(start); delay(80) }
        runCatching { entry.requester(start ?: entry.last ?: first).requestFocus() }
    }
}

/** One item, drawn and focused the way the list's "focus" says. */
@Composable
internal fun ItemBox(
    node: JSONObject, template: JSONObject, ctx: ViewContext, style: String, focusMod: Modifier, selected: Boolean,
    onFocus: () -> Unit, onClick: () -> Unit, onLongClick: (() -> Unit)?,
) {
    val width = dpOf(node.opt("itemWidth"))
    val height = dpOf(node.opt("itemHeight"))
    var focused by remember { mutableStateOf(false) }
    when (style) {
        "row" -> Row(verticalAlignment = Alignment.CenterVertically) {
            FocusRow(onClick = onClick, onLongClick = onLongClick, selected = selected, height = height ?: 56.dp, onFocus = onFocus, modifier = Modifier.weight(1f).then(focusMod)) {
                with(ctx) { Block(template, Modifier.weight(1f)) }
            }
            // "buttons": buttons of the row's own next to it (each with "text", "onClick", "when"), e.g. "Start over".
            val buttons = node.optJSONArray("buttons")
            if (buttons != null) with(ctx) {
                for (i in 0 until buttons.length()) {
                    val b = buttons.optJSONObject(i) ?: continue
                    if (!visible(b)) continue
                    Spacer(Modifier.width(8.dp))
                    // A button counts as being on its row (e.g. focus comes back to the row after "Remove").
                    Pill(string(b.opt("text")), selected = false, onClick = { run(b.opt("onClick")) }, onFocus = onFocus)
                }
            }
        }
        "card" -> Surface(
            onClick = onClick, onLongClick = onLongClick,
            modifier = focusMod.then(if (width != null) Modifier.width(width) else Modifier).then(if (height != null) Modifier.height(height) else Modifier)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (selected) Palette.AccentSoft else Palette.Panel, contentColor = Palette.Text,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            ),
        ) { CompositionLocalProvider(LocalFocused provides focused) { with(ctx) { Block(template) } } }
        "poster" -> Column(if (width != null) Modifier.width(width) else Modifier) {
            Surface(
                onClick = onClick, onLongClick = onLongClick,
                modifier = focusMod.fillMaxWidth().aspectRatio(node.optDouble("aspect", 2.0 / 3.0).toFloat()).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(8.dp))),
                colors = ClickableSurfaceDefaults.colors(containerColor = Palette.PanelHi, focusedContainerColor = Palette.PanelHi),
            ) { with(ctx) { Block(template, Modifier.fillMaxSize()) } }
            with(ctx) {
                val sub = string(node.opt("sublabel"))
                string(node.opt("sublabel")).takeIf { it.isNotEmpty() }?.let {
                    Text(it, fontSize = 12.sp, color = Palette.Accent, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 14.dp, start = 2.dp))
                }
                string(node.opt("label")).takeIf { it.isNotEmpty() }?.let {
                    Text(cleanTitle(it), fontSize = 13.sp, color = if (focused) Palette.Text else Palette.Dim, maxLines = 1, overflow = overflowWhen(focused), modifier = Modifier.padding(top = if (sub.isNotEmpty()) 2.dp else 14.dp, start = 2.dp, end = 2.dp).scrollWhen(focused))
                }
            }
        }
        "pill" -> Surface(
            onClick = onClick, onLongClick = onLongClick,
            modifier = focusMod.onFocusChanged { if (it.isFocused) onFocus() },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (selected) Palette.PanelHi else Color.Transparent, contentColor = if (selected) Palette.Text else Palette.Dim,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            ),
        ) { Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { with(ctx) { Block(template) } } }
        else -> Box(focusMod.then(if (width != null) Modifier.width(width) else Modifier)) { with(ctx) { Block(template) } }
    }
}

// ---------------------------------------------------------------------------------------------- screens

@Composable
internal fun rememberEnv(sync: SyncClient, nowPeriodMs: Long = 30_000, topbar: (@Composable () -> Unit)? = null): ViewEnv {
    val favorites by sync.favorites.collectAsState()
    val reminders by sync.reminders.collectAsState()
    val state by sync.state.collectAsState()
    val now = rememberNowSec(nowPeriodMs)
    val favMap = remember(favorites) { favorites.associateBy { it.key } }
    val remMap = remember(reminders) { reminders.associateBy { it.key } }
    return ViewEnv(favMap, state?.media?.key, remMap, now, topbar)
}

private fun unwrap(v: Any?): Any? = if (v == JSONObject.NULL) null else v

/**
 * One plugin view: loaded from the server, with its own state ("state" in the view, changed by "set" actions).
 * The state is kept while the player shows, so you come back to the same channel, group or season.
 */
@Composable
fun ViewScreen(sync: SyncClient, api: Api, ref: ViewRef, open: (ViewRef) -> Unit, back: () -> Unit, modifier: Modifier = Modifier) {
    // The last answer for this view is shown straight away (e.g. going back to it) while it is fetched again.
    val cacheKey = "${app.couchmate.I18n.lang}|${ref.key}"
    var root by remember(ref.key) { mutableStateOf(synchronized(viewCache) { viewCache[cacheKey] }) }
    var error by remember(ref.key) { mutableStateOf<String?>(null) }
    val saved = rememberSaveable(ref.key) { mutableStateOf<String?>(null) }
    val state = remember(ref.key) {
        ViewState().also { m ->
            saved.value?.let { s -> runCatching { JSONObject(s).let { o -> for (k in o.keys()) m[k] = unwrap(o.opt(k)) } } }
        }
    }
    val restored = remember(ref.key) { state.isNotEmpty() }
    // New translations on the server, or the plugin says its views changed: fetch the view again (state is kept).
    val texts by sync.textsVersion.collectAsState()
    val views by sync.viewVersions.collectAsState()
    val changed = views[ref.plugin] ?: 0
    var firstLoad by remember(ref.key) { mutableStateOf(true) }
    LaunchedEffect(ref.key, texts, changed) {
        var first = firstLoad
        firstLoad = false
        while (true) {
            try {
                val v = api.view(ref.plugin, ref.id, ref.params)
                if (first && !restored) v.optJSONObject("state")?.let { s -> for (k in s.keys()) state[k] = unwrap(s.opt(k)) }
                root = v
                synchronized(viewCache) { viewCache[cacheKey] = v }
                error = null
            } catch (e: Exception) { error = e.message }
            first = false
            val refresh = root?.optLong("refresh", 0) ?: 0
            if (refresh <= 0) break
            delay(refresh * 1000)
        }
    }
    LaunchedEffect(ref.key) {
        snapshotFlow { state.toMap() }.collect { snap ->
            saved.value = JSONObject().apply { for ((k, v) in snap) put(k, v ?: JSONObject.NULL) }.toString()
        }
    }
    val env = rememberEnv(sync)
    val r = root
    when {
        r == null && error != null -> Message(tr("Error: {message}", "message" to error), error = true)
        r == null -> SkeletonPage()
        else -> {
            val viewRoot = JSONObject((r.optJSONObject("view") ?: JSONObject()).toString()).apply { for ((k, v) in ref.params) if (!has(k)) put(k, v) }
            val ctx = ViewContext(ref.plugin, api, sync, state, mapOf("view" to viewRoot), env, open, back)
            ctx.Block(r, modifier.fillMaxSize())
        }
    }
}

/** The latest answer for the last views shown (in memory only). */
private val viewCache = object : LinkedHashMap<String, JSONObject>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONObject>?) = size > 12
}

/**
 * A stack of plugin views starting at [root]: "open" pushes a view, Back pops it. At the root, Back calls
 * [onExit] (if given) – otherwise the screen around it handles Back.
 */
@Composable
fun ViewHost(sync: SyncClient, api: Api, root: ViewRef, onExit: (() -> Unit)? = null) {
    var stack by rememberSaveable(root.key) { mutableStateOf(listOf(root.encode())) }
    val current = ViewRef.decode(stack.last())
    // Each view keeps its saved state (scroll position, the item you were on) while another view is on top,
    // and gets focus back on that item when you come back to it.
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val memory = LocalFocusMemory.current ?: remember { mutableStateOf<String?>(null) }
    val leftFrom = remember { HashMap<String, String?>() }
    // While one view is swapped for another, focus waits here (invisible) – otherwise it falls back to the
    // menu on the left, which then slides out until the new view takes focus.
    val parking = remember { FocusRequester() }
    var parked by remember { mutableStateOf(false) }
    val park = { parked = true; runCatching { parking.requestFocus() } }
    val open = { ref: ViewRef ->
        leftFrom[stack.last()] = memory.value
        park()
        stack = stack + ref.encode()
    }
    val back = {
        if (stack.size > 1) {
            val gone = stack.last()
            park()
            stack = stack.dropLast(1)
            // The item you were on gets focus back (the lists look for this name when they appear).
            memory.value = leftFrom.remove(stack.last())
            holder.removeState(gone)
        } else onExit?.invoke()
    }
    BackHandler(enabled = stack.size > 1 || onExit != null) { back() }
    androidx.compose.runtime.CompositionLocalProvider(LocalFocusMemory provides memory) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.size(1.dp)
                    .focusRequester(parking)
                    .onFocusChanged { if (!it.isFocused) parked = false }
                    .focusProperties { canFocus = parked }
                    .focusable(),
            )
            val k = stack.last()
            key(k) {
                holder.SaveableStateProvider(k) {
                    ViewScreen(sync, api, current, open = open, back = { back() })
                }
            }
        }
    }
}

/** A plugin's overlay on top of the video, bound to {{media}}, {{player}} and the app's top strip ("topbar"). */
@Composable
fun PluginOverlay(sync: SyncClient, api: Api, plugin: String, node: JSONObject, media: JSONObject, player: JSONObject, topbar: @Composable () -> Unit) {
    val state = remember { ViewState() }
    val env = rememberEnv(sync, 15_000, topbar)
    val ctx = ViewContext(plugin, api, sync, state, mapOf("media" to media, "player" to player), env, open = {}, back = {})
    ctx.Block(node, Modifier.fillMaxSize())
}

