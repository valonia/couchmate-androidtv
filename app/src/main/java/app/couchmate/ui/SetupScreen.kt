@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.couchmate.ui

import androidx.activity.compose.BackHandler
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
 * Settings as a popup on top of the menu. Changing the server, PIN or name reconnects ([onReconnect]);
 * the language changes straight away. Back or Cancel closes it.
 */
@Composable
fun SettingsDialog(prefs: Prefs, onClose: () -> Unit, onReconnect: () -> Unit, onLanguage: () -> Unit) {
    BackHandler { onClose() }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        SettingsForm(
            prefs,
            onSaved = { changed -> if (changed) onReconnect() else onClose() },
            onCancel = onClose,
            onLanguage = onLanguage,
            title = tr("Settings"),
            modifier = Modifier.width(900.dp).heightIn(max = 640.dp)
                .background(Palette.Panel, RoundedCornerShape(18.dp))
                .border(1.dp, Palette.Line, RoundedCornerShape(18.dp))
                // Focus stays in the popup (it never wanders to the menu behind it); Back closes it.
                .focusProperties { exit = { androidx.compose.ui.focus.FocusRequester.Cancel } }
                .focusGroup(),
        )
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
    var source by remember { mutableStateOf(prefs.iptvSource) }
    var xtreamUrl by remember { mutableStateOf(prefs.xtreamUrl) }
    var xtreamUser by remember { mutableStateOf(prefs.xtreamUser) }
    var xtreamPass by remember { mutableStateOf(prefs.xtreamPass) }
    var m3uUrl by remember { mutableStateOf(prefs.m3uUrl) }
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

    fun saveStandalone() {
        val changed = !prefs.standalone || source != prefs.iptvSource || xtreamUrl.trim() != prefs.xtreamUrl || xtreamUser.trim() != prefs.xtreamUser ||
            xtreamPass.trim() != prefs.xtreamPass || m3uUrl.trim() != prefs.m3uUrl || name.trim() != prefs.name
        if (!changed && prefs.isConfigured) { onSaved(false); return }
        testing = true
        status = null
        scope.launch {
            try {
                // Xtream: check the login with the provider before saving (M3U is read when it is used).
                if (source == "xtream") kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val base = xtreamUrl.trim().trimEnd('/').let { if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(it)) it else "http://$it" }
                    val enc = { v: String -> java.net.URLEncoder.encode(v.trim(), "UTF-8") }
                    val req = okhttp3.Request.Builder().url("$base/player_api.php?username=${enc(xtreamUser)}&password=${enc(xtreamPass)}").build()
                    okhttp3.OkHttpClient.Builder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build().newCall(req).execute().use { r ->
                        val o = runCatching { org.json.JSONObject(r.body?.string() ?: "") }.getOrNull()
                        if (!r.isSuccessful || o?.optJSONObject("user_info")?.optInt("auth", 0) != 1) throw Exception(tr("The provider did not accept the username or password"))
                    }
                }
                prefs.mode = "standalone"
                prefs.iptvSource = source
                prefs.xtreamUrl = xtreamUrl.trim()
                prefs.xtreamUser = xtreamUser.trim()
                prefs.xtreamPass = xtreamPass.trim()
                prefs.m3uUrl = m3uUrl.trim()
                prefs.name = name.trim()
                onSaved(true)
            } catch (e: Exception) {
                status = tr("Could not connect: {message}", "message" to e.message)
            } finally {
                testing = false
            }
        }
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

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 36.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        if (title != null) Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Palette.Text)

        SettingsSection(tr("Profile"), if (standalone) tr("Your name on this TV.") else tr("The name the others see when you join.")) {
            Field(tr("Your name"), name, tr("e.g. Bob"), KeyboardType.Text,
                Modifier.fillMaxWidth(0.6f).then(if (!prefs.isConfigured) Modifier.focusRequester(firstFocus) else Modifier)) { name = it }
        }

        SettingsSection(tr("Language"), tr("Menus and buttons in the TV's language. Applies only on this TV.")) {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val system = java.util.Locale.getDefault().let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.uppercase(it) } }
                // The TV's language, English, and every language the app carries – each named in its own language.
                (listOf("auto" to tr("Same as the TV ({language})", "language" to system), "en" to "English") +
                    I18n.bundled.map { code -> code to java.util.Locale(code).let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.uppercase(it) } } }
                ).forEach { (code, label) ->
                    Pill(label, selected = language == code, onClick = {
                        language = code
                        prefs.language = code
                        I18n.configure(context, code)
                        onLanguage()
                    })
                }
            }
        }


        SettingsSection(
            tr("Mode"),
            if (standalone) tr("Watch your IPTV provider on this TV – no server needed.")
            else tr("Connect to a {app} server and watch together with others, perfectly in sync.", "app" to APP_NAME),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(tr("Standalone"), selected = standalone, onClick = { mode = "standalone" })
                Pill(tr("Server"), selected = !standalone, onClick = { mode = "server" })
            }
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
            tr("IPTV"),
            tr("Your IPTV provider: Xtream codes (server, username and password) or an M3U playlist. Only add a provider you have the right to use."),
        ) {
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
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionButton(
                    text = if (testing) tr("Connecting…") else if (prefs.isConfigured) tr("Save") else if (standalone) tr("Start") else tr("Connect"),
                    primary = true,
                    enabled = !testing && name.isNotBlank() && (if (!standalone) server.isNotBlank()
                        else if (source == "xtream") xtreamUrl.isNotBlank() && xtreamUser.isNotBlank() && xtreamPass.isNotBlank() else m3uUrl.isNotBlank()),
                    onClick = { save() },
                    modifier = if (prefs.isConfigured) Modifier.focusRequester(firstFocus) else Modifier,
                )
                onCancel?.let { ActionButton(tr("Cancel"), primary = false, onClick = it) }
            }
            status?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 15.sp) }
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
