@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.couchmate.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import app.couchmate.APP_NAME
import app.couchmate.Api
import app.couchmate.I18n
import app.couchmate.Prefs
import app.couchmate.normalizeUrl
import app.couchmate.tr

/**
 * The first start: logo on the left, the settings form on the right. After that, Settings opens as a popup
 * on top of the menu instead ([SettingsDialog]), so the app stays connected to the room.
 */
@Composable
fun SetupScreen(prefs: Prefs, onDone: () -> Unit) {
    // The text on the left follows the mode chosen in the form.
    var standalone by remember { mutableStateOf(prefs.standalone) }
    Row(
        Modifier.fillMaxSize().background(Palette.Bg).padding(horizontal = 56.dp, vertical = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
    ) {
        Column(Modifier.width(300.dp).fillMaxHeight()) {
            Row {
                Text("Couch", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Palette.Text)
                Text("mate", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Palette.Accent)
            }
            Spacer(Modifier.height(6.dp))
            Text(tr("Settings"), fontSize = 20.sp, color = Palette.Dim)
            Spacer(Modifier.height(28.dp))
            Text(
                if (standalone) tr("Live TV, movies and series from your IPTV provider – right on this TV, no server needed.")
                else tr("Watch together with your friends, perfectly in sync. Everyone connected to the same server ends up in the same room."),
                fontSize = 15.sp, color = Palette.Dim, lineHeight = 22.sp,
            )
        }
        SettingsForm(
            prefs, onSaved = { onDone() }, onCancel = null, onMode = { standalone = it == "standalone" },
            modifier = Modifier.weight(1f).fillMaxHeight().background(Palette.Panel, RoundedCornerShape(16.dp)),
        )
    }
}

/**
 * Settings as a panel that slides in from the right, over the dimmed menu (like the player's own panels).
 * Changing the server, PIN, name or playlists reconnects ([onReconnect]); the language changes straight away.
 * Back or Cancel slides it out again.
 */
@Composable
fun SettingsDialog(prefs: Prefs, onClose: () -> Unit, onReconnect: () -> Unit, onLanguage: () -> Unit) {
    val shown = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
    val scope = rememberCoroutineScope()
    // Slides out first, then leaves.
    fun leave(then: () -> Unit) {
        if (!shown.targetState) return
        shown.targetState = false
        scope.launch { delay(220); then() }
    }
    BackHandler { leave(onClose) }
    Box(Modifier.fillMaxSize()) {
        androidx.compose.animation.AnimatedVisibility(shown, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)))
        }
        androidx.compose.animation.AnimatedVisibility(
            shown,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = androidx.compose.animation.slideInHorizontally { it } + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.slideOutHorizontally { it } + androidx.compose.animation.fadeOut(),
        ) {
            Row(Modifier.fillMaxHeight()) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.Line))
                SettingsForm(
                    prefs,
                    onSaved = { changed -> leave(if (changed) onReconnect else onClose) },
                    onCancel = { leave(onClose) },
                    onLanguage = onLanguage,
                    title = tr("Settings"),
                    modifier = Modifier.width(520.dp).fillMaxHeight()
                        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF0D1015), Color(0xFF0A0C10))))
                        // Focus stays in the panel (it never wanders to the menu behind it); Back closes it.
                        .focusProperties { exit = { androidx.compose.ui.focus.FocusRequester.Cancel } }
                        .focusGroup(),
                )
            }
        }
    }
}

/**
 * The form itself: server or standalone (and then the IPTV source), name and language. [onSaved] gets whether the
 * connection changed. Both modes keep their own settings, so switching back and forth needs nothing filled in again.
 */
@Composable
private fun SettingsForm(
    prefs: Prefs,
    onSaved: (connectionChanged: Boolean) -> Unit,
    onCancel: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLanguage: () -> Unit = {},
    title: String? = null,
    onMode: (String) -> Unit = {},
) {
    var mode by remember { mutableStateOf(prefs.mode) }
    LaunchedEffect(mode) { onMode(mode) }
    var server by remember { mutableStateOf(prefs.serverUrl) }
    var pin by remember { mutableStateOf(prefs.pin) }
    // Standalone: the playlists (saved as soon as one is added, changed, turned on/off or removed).
    var playlists by remember { mutableStateOf(prefs.playlists) }
    var playlistsChanged by remember { mutableStateOf(false) }
    // The playlist being added ("") or changed (its id) – null: none – and its fields.
    var editId by remember { mutableStateOf<String?>(null) }
    var eName by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("xtream") }
    var xtreamUrl by remember { mutableStateOf("") }
    var xtreamUser by remember { mutableStateOf("") }
    var xtreamPass by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<String?>(null) }
    // While a playlist loads nothing else can be done – this is what the cover over everything says.
    var loading by remember { mutableStateOf<String?>(null) }
    val loadingFocus = remember { FocusRequester() }
    // The button pressed disappears (the editor opens, a card is removed) – focus is put back by hand.
    val nameFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    var refocus by remember { mutableStateOf(0) }
    LaunchedEffect(refocus) {
        if (refocus == 0) return@LaunchedEffect
        delay(80)
        runCatching { if (editId != null) nameFocus.requestFocus() else addFocus.requestFocus() }
    }
    val standalone = mode == "standalone"
    var name by remember { mutableStateOf(prefs.name) }
    var language by remember { mutableStateOf(prefs.language) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val firstFocus = remember { FocusRequester() }
    val context = LocalContext.current

    // Start on "Save" if everything is filled in (so the keyboard does not pop up), otherwise on the server address.
    LaunchedEffect(Unit) { delay(120); runCatching { firstFocus.requestFocus() } }

    fun persist(list: List<app.couchmate.Playlist>) {
        playlists = list
        prefs.playlists = list
        playlistsChanged = true
    }

    /** Loads a playlist's whole catalogue while the cover keeps everything else out of reach. */
    fun loadPlaylist(p: app.couchmate.Playlist, force: Boolean) {
        status = null
        loading = tr("Loading {name}…", "name" to p.name)
        scope.launch {
            val problem = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                app.couchmate.standalone.Standalone.load(context, prefs, p.id, force) { done, total ->
                    loading = if (total > 0) tr("Loading {name}… {done} of {total}", "name" to p.name, "done" to done, "total" to total)
                        else tr("Loading {name}…", "name" to p.name)
                }
            }
            loading = null
            if (problem != null) status = tr("Could not load {name}: {message}", "name" to p.name, "message" to problem)
        }
    }

    fun editPlaylist(p: app.couchmate.Playlist?) {
        editId = p?.id ?: ""
        eName = p?.name ?: ""
        source = p?.source ?: "xtream"
        xtreamUrl = p?.xtreamUrl ?: ""; xtreamUser = p?.user ?: ""; xtreamPass = p?.pass ?: ""
        m3uUrl = p?.m3uUrl ?: ""
        status = null
        refocus++
    }

    /** Saves the playlist being edited (Xtream: the login is checked first), then loads it. */
    fun savePlaylist() {
        val id = editId ?: return
        testing = true
        status = null
        scope.launch {
            try {
                if (source == "xtream") kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val base = xtreamUrl.trim().trimEnd('/').let { if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(it)) it else "http://$it" }
                    val enc = { v: String -> java.net.URLEncoder.encode(v.trim(), "UTF-8") }
                    val req = okhttp3.Request.Builder().url("$base/player_api.php?username=${enc(xtreamUser)}&password=${enc(xtreamPass)}").build()
                    okhttp3.OkHttpClient.Builder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build().newCall(req).execute().use { r ->
                        val o = runCatching { org.json.JSONObject(r.body?.string() ?: "") }.getOrNull()
                        if (!r.isSuccessful || o?.optJSONObject("user_info")?.optInt("auth", 0) != 1) throw Exception(tr("The provider did not accept the username or password"))
                    }
                }
                val old = playlists.firstOrNull { it.id == id }
                // The first playlist is "iptv" (favourites and history from before keep working).
                val newId = if (playlists.isEmpty()) "iptv" else app.couchmate.Playlist.newId(playlists.map { it.id } + "iptv")
                val p = app.couchmate.Playlist(
                    id = old?.id ?: newId,
                    name = eName.trim(), source = source,
                    xtreamUrl = if (source == "xtream") xtreamUrl.trim() else "", user = if (source == "xtream") xtreamUser.trim() else "",
                    pass = if (source == "xtream") xtreamPass.trim() else "", m3uUrl = if (source == "m3u") m3uUrl.trim() else "",
                    enabled = old?.enabled ?: true,
                )
                persist(if (old != null) playlists.map { if (it.id == id) p else it } else playlists + p)
                editId = null
                refocus++
                if (p.enabled && (old == null || old.pluginSettings() != p.pluginSettings())) loadPlaylist(p, force = true)
            } catch (e: Exception) {
                status = tr("Could not connect: {message}", "message" to e.message)
            } finally {
                testing = false
            }
        }
    }

    fun togglePlaylist(p: app.couchmate.Playlist) {
        val q = p.copy(enabled = !p.enabled)
        persist(playlists.map { if (it.id == p.id) q else it })
        if (q.enabled) loadPlaylist(q, force = false)
        else scope.launch(kotlinx.coroutines.Dispatchers.IO) { app.couchmate.standalone.Standalone.ensure(context, prefs) }
    }

    fun removePlaylist(p: app.couchmate.Playlist) {
        if (confirmRemove != p.id) { confirmRemove = p.id; return }
        confirmRemove = null
        persist(playlists.filter { it.id != p.id })
        refocus++
        scope.launch(kotlinx.coroutines.Dispatchers.IO) { app.couchmate.standalone.Standalone.ensure(context, prefs) }
    }

    fun saveStandalone() {
        val changed = !prefs.standalone || playlistsChanged || name.trim() != prefs.name
        if (!changed && prefs.isConfigured) { onSaved(false); return }
        prefs.mode = "standalone"
        prefs.name = name.trim()
        onSaved(true)
    }

    fun save() {
        if (standalone) { saveStandalone(); return }
        val url = normalizeUrl(server)
        val changed = prefs.standalone || url != prefs.serverUrl || pin.trim() != prefs.pin || name.trim() != prefs.name
        if (!changed && prefs.isConfigured) { onSaved(false); return }
        testing = true
        status = null
        scope.launch {
            try {
                val api = Api(url, pin.trim())
                val info = api.info()
                if (!info.ready) throw Exception(tr("The server is not set up yet. Set a PIN code in the admin panel."))
                api.auth()
                prefs.mode = "server"
                prefs.serverUrl = url
                prefs.pin = pin.trim()
                prefs.name = name.trim()
                onSaved(true)
            } catch (e: Exception) {
                status = tr("Could not connect: {message}", "message" to e.message)
            } finally {
                testing = false
            }
        }
    }

    // Back does nothing while a playlist loads.
    BackHandler(enabled = loading != null) {}
    LaunchedEffect(loading != null) { if (loading != null) { delay(50); runCatching { loadingFocus.requestFocus() } } }

    androidx.compose.foundation.layout.Box(modifier) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (title != null) Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Palette.Text)

        SettingsSection(tr("Profile"), if (standalone) tr("Your name on this TV.") else tr("The name the others see when you join.")) {
            Field(tr("Your name"), name, tr("e.g. Bob"), KeyboardType.Text,
                Modifier.widthIn(max = 560.dp).fillMaxWidth().then(if (!prefs.isConfigured) Modifier.focusRequester(firstFocus) else Modifier)) { name = it }
        }

        SettingsSection(tr("Language"), tr("Menus and buttons in the TV's language. Applies only on this TV.")) {
            val system = java.util.Locale.getDefault().let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.uppercase(it) } }
            // The TV's language, English, and every language the app carries – each named in its own language.
            val languages = listOf(SelectOption("auto", tr("Same as the TV ({language})", "language" to system)), SelectOption("en", "English")) +
                I18n.bundled.map { code -> SelectOption(code, java.util.Locale(code).let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.uppercase(it) } }) }
            SelectField(languages, language, Modifier.widthIn(max = 560.dp).fillMaxWidth()) { code ->
                language = code
                prefs.language = code
                I18n.configure(context, code)
                onLanguage()
            }
        }


        SettingsSection(
            tr("Mode"),
            if (standalone) tr("Watch your IPTV provider on this TV – no server needed.")
            else tr("Connect to a {app} server and watch together with others, perfectly in sync.", "app" to APP_NAME),
        ) {
            SelectField(
                listOf(
                    SelectOption("standalone", tr("Standalone"), tr("Watch your IPTV provider on this TV – no server needed.")),
                    SelectOption("server", tr("Server"), tr("Connect to a {app} server and watch together with others, perfectly in sync.", "app" to APP_NAME)),
                ),
                mode, Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            ) { mode = it }
        }

        if (!standalone) SettingsSection(
            tr("Connection"),
            tr("The address of your {app} server and the PIN code you were given.", "app" to APP_NAME),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Field(tr("Server address"), server, tr("e.g. 192.168.1.10:8787"), KeyboardType.Uri, Modifier.weight(2f)) { server = it }
                Field(tr("PIN code"), pin, "••••", KeyboardType.Password, Modifier.weight(1f), password = true) { pin = it }
            }
        }

        if (standalone) SettingsSection(
            tr("Playlists"),
            tr("Your IPTV providers: Xtream codes (server, username and password) or an M3U playlist. Each one gets rows of its own in the menu. Only add a provider you have the right to use."),
        ) {
            if (editId != null) {
                Field(tr("Name"), eName, tr("e.g. My provider"), KeyboardType.Text, Modifier.widthIn(max = 560.dp).fillMaxWidth().focusRequester(nameFocus)) { eName = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Xtream", selected = source == "xtream", onClick = { source = "xtream" })
                    Pill("M3U", selected = source == "m3u", onClick = { source = "m3u" })
                }
                if (source == "xtream") {
                    Field(tr("Server address"), xtreamUrl, tr("e.g. http://provider.com:8080"), KeyboardType.Uri, Modifier.fillMaxWidth()) { xtreamUrl = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Field(tr("Username"), xtreamUser, "", KeyboardType.Text, Modifier.weight(1f)) { xtreamUser = it }
                        Field(tr("Password"), xtreamPass, "••••", KeyboardType.Password, Modifier.weight(1f), password = true) { xtreamPass = it }
                    }
                } else {
                    Field(tr("Playlist address (M3U)"), m3uUrl, tr("e.g. http://provider.com/get.php?…"), KeyboardType.Uri, Modifier.fillMaxWidth()) { m3uUrl = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton(
                        text = if (testing) tr("Connecting…") else tr("Save playlist"), primary = true,
                        enabled = !testing && eName.isNotBlank() &&
                            (if (source == "xtream") xtreamUrl.isNotBlank() && xtreamUser.isNotBlank() && xtreamPass.isNotBlank() else m3uUrl.isNotBlank()),
                        onClick = { savePlaylist() },
                    )
                    ActionButton(tr("Cancel"), primary = false, onClick = { editId = null; status = null; refocus++ })
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    playlists.forEach { p ->
                        PlaylistCard(
                            p,
                            confirmingRemove = confirmRemove == p.id,
                            onToggle = { togglePlaylist(p) },
                            onUpdate = { loadPlaylist(p, force = true) },
                            onEdit = { editPlaylist(p) },
                            onRemove = { removePlaylist(p) },
                        )
                    }
                    AddPlaylistCard(Modifier.focusRequester(addFocus), onClick = { editPlaylist(null) })
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionButton(
                    text = if (testing) tr("Connecting…") else if (prefs.isConfigured) tr("Save") else if (standalone) tr("Start") else tr("Connect"),
                    primary = true,
                    enabled = !testing && name.isNotBlank() && (if (!standalone) server.isNotBlank() else playlists.isNotEmpty() && editId == null),
                    onClick = { save() },
                    modifier = if (prefs.isConfigured) Modifier.focusRequester(firstFocus) else Modifier,
                )
                // Playlists are saved at once – closing still has to show what changed.
                onCancel?.let { ActionButton(tr("Cancel"), primary = false, onClick = { if (playlistsChanged) onSaved(true) else it() }) }
            }
            status?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 15.sp) }
        }
    }
    loading?.let { text ->
        // Covers everything and takes every key until the playlist has loaded.
        androidx.compose.foundation.layout.Box(
            Modifier.matchParentSize().background(Palette.Panel.copy(alpha = 0.97f))
                .focusRequester(loadingFocus).focusable()
                .onPreviewKeyEvent { true },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Palette.Text)
                Text(tr("The whole playlist is fetched once – after that it opens at once."), fontSize = 14.sp, color = Palette.Faint)
            }
        }
    }
    }
}

/** One playlist: its kind, name and state – a switch to turn it on or off, and round buttons to update, change or remove it. */
@Composable
private fun PlaylistCard(
    p: app.couchmate.Playlist,
    confirmingRemove: Boolean,
    onToggle: () -> Unit,
    onUpdate: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        // The same box as the fields and drop-downs above it.
        Modifier.widthIn(max = 560.dp).fillMaxWidth().background(Palette.Bg, RoundedCornerShape(12.dp))
            .border(1.dp, Palette.Line, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The kind as a small tile: blue when on, grey when off.
        androidx.compose.foundation.layout.Box(
            Modifier.size(36.dp).background(if (p.enabled) Palette.AccentSoft else Palette.Line, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (p.source == "m3u") "M3U" else "XC", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                color = if (p.enabled) Palette.Accent else Palette.Faint)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (p.enabled) Palette.Text else Palette.Dim, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(Modifier.size(7.dp).background(if (p.enabled) Color(0xFF3FB950) else Palette.Faint, RoundedCornerShape(50)))
                Text((if (p.source == "m3u") "M3U" else "Xtream") + "  ·  " + (if (p.enabled) tr("On") else tr("Off")), fontSize = 12.sp, color = Palette.Faint)
            }
        }
        ToggleSwitch(p.enabled, onToggle)
        if (p.enabled) RoundIconButton(androidx.compose.material.icons.Icons.Filled.Refresh, tr("Update"), onUpdate)
        RoundIconButton(androidx.compose.material.icons.Icons.Filled.Edit, tr("Edit"), onEdit)
        if (confirmingRemove) {
            // A second press removes it – the button says so.
            Surface(
                onClick = onRemove,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                colors = ClickableSurfaceDefaults.colors(containerColor = Palette.Live, contentColor = Color.White,
                    focusedContainerColor = Color(0xFFFF6B6F), focusedContentColor = Color.White),
            ) {
                Text(tr("Remove? Press again"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        } else RoundIconButton(androidx.compose.material.icons.Icons.Filled.Delete, tr("Remove"), onRemove)
    }
}

/** An on/off switch for the remote: a track with a knob, white ring when focused. */
@Composable
private fun ToggleSwitch(on: Boolean, onClick: () -> Unit) {
    val knob by androidx.compose.animation.core.animateDpAsState(if (on) 18.dp else 0.dp, label = "knob")
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White))),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (on) Palette.Accent else Palette.Line, focusedContainerColor = if (on) Palette.Accent else Color(0x33FFFFFF),
        ),
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(width = 42.dp, height = 24.dp).padding(3.dp)) {
            androidx.compose.foundation.layout.Box(Modifier.padding(start = knob).size(18.dp).background(Color.White, RoundedCornerShape(50)))
        }
    }
}

/** A round button with an icon; white when focused. */
@Composable
private fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Palette.Line, contentColor = Palette.Dim,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black),
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            androidx.tv.material3.Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        }
    }
}

/** "Add playlist" as a card of its own, below the others. */
@Composable
private fun AddPlaylistCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.widthIn(max = 560.dp).fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        // Like the drop-downs: a thin frame, a white one when focused.
        border = ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, Palette.Line), shape = RoundedCornerShape(12.dp)),
            focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), shape = RoundedCornerShape(12.dp)),
        ),
        colors = ClickableSurfaceDefaults.colors(containerColor = Palette.Bg, contentColor = Palette.Dim,
            focusedContainerColor = Palette.PanelHi, focusedContentColor = Palette.Text),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(tr("Add playlist"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** One choice in a [SelectField]: its value, name and (optionally) a line explaining it. */
private data class SelectOption(val value: String, val label: String, val description: String? = null)

/**
 * A drop-down for the remote: a box showing the choice with an arrow; OK folds the list out below it (focus on the
 * current choice), OK on another picks it and folds it back. Back folds it without changing anything.
 */
@Composable
private fun SelectField(options: List<SelectOption>, selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val currentFocus = remember { FocusRequester() }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        delay(60)
        if (open) { wasOpen = true; runCatching { currentFocus.requestFocus() } }
        else if (wasOpen) runCatching { fieldFocus.requestFocus() }
    }
    BackHandler(enabled = open) { open = false }
    val current = options.firstOrNull { it.value == selected } ?: options.first()
    val shape = RoundedCornerShape(12.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            onClick = { open = !open },
            modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            border = ClickableSurfaceDefaults.border(
                border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, Palette.Line), shape = shape),
                focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), shape = shape),
            ),
            colors = ClickableSurfaceDefaults.colors(containerColor = Palette.Bg, contentColor = Palette.Text,
                focusedContainerColor = Palette.PanelHi, focusedContentColor = Palette.Text),
        ) {
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(current.label, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "arrow")
                androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.Filled.ArrowDropDown, contentDescription = null,
                    tint = Palette.Dim, modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = turn })
            }
        }
        androidx.compose.animation.AnimatedVisibility(open, enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()) {
            Column(
                Modifier.fillMaxWidth().background(Palette.PanelHi, shape).border(1.dp, Palette.Line, shape).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                options.forEach { o ->
                    val isCurrent = o.value == current.value
                    Surface(
                        onClick = { open = false; if (!isCurrent) onSelect(o.value) },
                        modifier = Modifier.fillMaxWidth().then(if (isCurrent) Modifier.focusRequester(currentFocus) else Modifier),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = if (isCurrent) Palette.Text else Palette.Dim,
                            focusedContainerColor = Color.White, focusedContentColor = Color.Black),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(o.label, fontSize = 16.sp, fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal)
                                o.description?.let { Text(it, fontSize = 13.sp, color = androidx.compose.ui.graphics.Color.Unspecified, modifier = Modifier.graphicsLayer { alpha = 0.7f }) }
                            }
                            if (isCurrent) androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, description: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Palette.Text)
            Text(description, fontSize = 14.sp, color = Palette.Faint)
        }
        content()
    }
}

@Composable
private fun ActionButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) Palette.Accent else Palette.PanelHi,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
            disabledContainerColor = Palette.PanelHi,
            disabledContentColor = Palette.Faint,
        ),
    ) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    hint: String,
    keyboardType: KeyboardType,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    onChange: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // Typing only after OK on the field – moving past it does not bring up the keyboard.
    var editing by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // The keyboard closed (Back, or done): typing ends, so the arrows move between the fields again.
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val imeVisible = androidx.compose.foundation.layout.WindowInsets.Companion.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeVisible) imeWasVisible = true
        else if (imeWasVisible) { imeWasVisible = false; editing = false }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (focused) Palette.Text else Palette.Dim)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            readOnly = !editing,
            singleLine = true,
            textStyle = TextStyle(color = Palette.Text, fontSize = 18.sp),
            cursorBrush = SolidColor(Palette.Accent),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { editing = false; keyboard?.hide(); focusManager.moveFocus(FocusDirection.Next) }),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused; if (!it.isFocused) editing = false }
                // OK starts typing; up/down/left/right move between the fields (left/right move the cursor while typing).
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val ok = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
                    if (ok && !editing) { editing = true; keyboard?.show(); return@onPreviewKeyEvent true }
                    when (ev.key) {
                        Key.DirectionDown -> { editing = false; focusManager.moveFocus(FocusDirection.Down) }
                        Key.DirectionUp -> { editing = false; focusManager.moveFocus(FocusDirection.Up) }
                        Key.DirectionRight -> if (!editing || value.isEmpty()) focusManager.moveFocus(FocusDirection.Right) else false
                        Key.DirectionLeft -> if (!editing || value.isEmpty()) focusManager.moveFocus(FocusDirection.Left) else false
                        else -> false
                    }
                }
                .background(if (focused) Palette.PanelHi else Palette.Bg, RoundedCornerShape(10.dp))
                .border(2.dp, if (focused) Color.White else Palette.Line, RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(hint, color = Palette.Faint, fontSize = 18.sp)
                    inner()
                }
            },
        )
    }
}
