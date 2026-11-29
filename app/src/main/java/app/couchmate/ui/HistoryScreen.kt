@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package app.couchmate.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import app.couchmate.I18n
import app.couchmate.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import app.couchmate.Api
import app.couchmate.HistoryEntry
import app.couchmate.SyncClient
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale


private fun whenText(ms: Long): String {
    val then = Calendar.getInstance().apply { timeInMillis = ms }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val time = hhmm(ms / 1000)
    return when {
        same(then, today) -> tr("today {time}", "time" to time)
        same(then, yesterday) -> tr("yesterday {time}", "time" to time)
        else -> "${SimpleDateFormat("d MMM", I18n.locale).format(Date(ms))} $time"
    }
}

private fun remaining(e: HistoryEntry): String? {
    val d = e.duration ?: return null
    if (e.finished) return tr("Watched")
    val min = ((d - e.position) / 60).toInt().coerceAtLeast(1)
    return if (min >= 60) tr("{h} h {m} min remaining", "h" to min / 60, "m" to min % 60) else tr("{m} min remaining", "m" to min)
}

/** The room's shared history – what you watched, who started it and where you stopped. */
@Composable
fun HistoryScreen(sync: SyncClient, api: Api) {
    var entries by remember { mutableStateOf<List<HistoryEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val state by sync.state.collectAsState()
    val version by sync.historyVersion.collectAsState()

    // Fetched straight away, again whenever the history changes, and every half minute.
    LaunchedEffect(version) {
        while (true) {
            try {
                entries = api.history()
                error = null
            } catch (e: Exception) {
                error = e.message
            }
            delay(30_000)
        }
    }

    fun play(e: HistoryEntry, fromStart: Boolean = false) {
        val pos = if (!fromStart && e.resumable) e.position else 0.0
        sync.load(e.toItem(), position = pos, exact = fromStart)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, bottom = 14.dp)) {
            Text(tr("History"), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            val standalone = androidx.compose.ui.platform.LocalContext.current.let { remember { app.couchmate.Prefs(it).standalone } }
            Text("   " + if (standalone) tr("What you have watched on this TV") else tr("What you have watched together"), fontSize = 16.sp, color = Palette.Faint)
            Spacer(Modifier.weight(1f))
            if (!entries.isNullOrEmpty()) {
                Pill(tr("Clear history"), selected = false, onClick = {
                    sync.historyClear()
                    entries = emptyList()
                })
            }
        }

        val list = entries
        // From the menu: back to the row you were on, otherwise the top one – not the row at the same height.
        val listState = rememberLazyListState()
        val entry = rememberFocusEntryByKey(listState, "history")
        when {
            error != null && list == null -> Text(tr("Error: {message}", "message" to error), color = Color(0xFFFF8A80), modifier = Modifier.padding(12.dp))
            list == null -> SkeletonRows(height = 92.dp)
            list.isEmpty() -> Text(
                tr("Nothing here yet. Everything you start is saved here, and movies and episodes can be resumed where you left off."),
                color = Palette.Dim, fontSize = 16.sp, modifier = Modifier.padding(12.dp),
            )
            else -> LazyColumn(
                Modifier.background(Palette.Panel, RoundedCornerShape(12.dp)).focusEntry(entry),
                state = listState,
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(list, key = { it.key }) { e ->
                    HistoryRow(
                        modifier = entry.item(e.key),
                        e = e,
                        playingNow = state?.media?.key == e.key,
                        iconUrl = api.abs(e.image),
                        onPlay = { play(e) },
                        onRestart = { play(e, fromStart = true) },
                        onRemove = {
                            sync.historyRemove(e.key)
                            entries = entries?.filter { it.key != e.key }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    modifier: Modifier,
    e: HistoryEntry,
    playingNow: Boolean,
    iconUrl: String?,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FocusRow(onClick = onPlay, modifier = Modifier.weight(1f).then(modifier), height = 92.dp, selected = playingNow) {
            if (e.live) {
                Thumb(iconUrl, e.title, Modifier.width(110.dp).height(62.dp))
            } else {
                Box(Modifier.width(110.dp), contentAlignment = Alignment.Center) {
                    Thumb(iconUrl, e.title, Modifier.width(52.dp).height(78.dp), fit = false)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (e.live) { Spacer(Modifier.width(10.dp)); LiveBadge() }
                    if (playingNow) { Spacer(Modifier.width(10.dp)); Text(tr("▶ Playing now"), fontSize = 13.sp) }
                }
                e.subtitle?.let { Text(it, fontSize = 14.sp, color = Color(0xB3FFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOfNotNull(e.startedBy?.let { tr("{name} started it", "name" to it) }, whenText(e.lastAt)).joinToString("  ·  "),
                        fontSize = 13.sp,
                        color = Color(0x99FFFFFF),
                    )
                    remaining(e)?.let {
                        Spacer(Modifier.width(14.dp))
                        Text(it, fontSize = 13.sp, color = if (e.finished) Color(0xFF3DD68C) else Color(0x99FFFFFF))
                    }
                }
                if (!e.live && e.duration != null) {
                    Spacer(Modifier.height(6.dp))
                    ProgressLine(e.fraction, Modifier.fillMaxWidth(0.6f), color = if (e.finished) Color(0xFF3DD68C) else Color(0xE6FFFFFF))
                }
            }
            if (!e.live) {
                Text(if (e.resumable) tr("Resume") else tr("Play"), fontSize = 14.sp, color = Color(0xCCFFFFFF))
            }
        }
        Spacer(Modifier.width(8.dp))
        if (e.resumable) {
            Pill(tr("Start over"), selected = false, onClick = onRestart)
            Spacer(Modifier.width(4.dp))
        }
        Pill(tr("Remove"), selected = false, onClick = onRemove)
    }
}
