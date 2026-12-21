@file:OptIn(ExperimentalMaterial3Api::class)

package app.ftl.tgfetch.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.ftl.tgfetch.BuildConfig
import app.ftl.tgfetch.ChatItem
import app.ftl.tgfetch.ChatKind
import app.ftl.tgfetch.DlJob
import app.ftl.tgfetch.Downloads
import app.ftl.tgfetch.Filter
import app.ftl.tgfetch.Media
import app.ftl.tgfetch.Prefs
import app.ftl.tgfetch.Saver
import app.ftl.tgfetch.Shared
import app.ftl.tgfetch.SortMode
import app.ftl.tgfetch.Storage
import app.ftl.tgfetch.fmtBytes
import app.ftl.tgfetch.Status
import app.ftl.tgfetch.Tg
import app.ftl.tgfetch.extractLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.util.Calendar

sealed interface LinkRes {
    data class Ok(val m: Media) : LinkRes
    data class Err(val url: String, val msg: String) : LinkRes
}

private fun openAllFilesSettings(ctx: android.content.Context) {
    val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
    runCatching { ctx.startActivity(i) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
}

@Composable
fun MediaItemRow(
    m: Media,
    job: DlJob?,
    selected: Boolean = false,
    selectMode: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val open: () -> Unit = { job?.let { j -> j.savedUri?.let { u -> openSaved(ctx, u, j.mime) } } }
    MediaRow(
        m = m, job = job, selected = selected, selectMode = selectMode,
        onClick = {
            when {
                selectMode -> onToggleSelect()
                job == null -> Downloads.enqueue(m)
                job.status == Status.DONE -> open()
                job.status == Status.FAILED || job.status == Status.PAUSED -> Downloads.resume(m.key)
            }
        },
        onLongClick = onToggleSelect,
        onStart = { Downloads.enqueue(m) },
        onPause = { Downloads.pause(m.key) },
        onResume = { Downloads.resume(m.key) },
        onOpen = { open() },
    )
}

// ------------------------------------------------------------------ Home

@Composable
fun HomeScreen(goBrowse: (Int) -> Unit, goDownloads: () -> Unit) {
    val me by Tg.me.collectAsState()
    val stats by Downloads.stats.collectAsState()
    val jobs by Downloads.jobs.collectAsState()
    val conn by Tg.connection.collectAsState()
    val shared by Shared.text.collectAsState()
    var input by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<LinkRes>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    val byKey = remember(jobs) { jobs.associateBy { it.key } }
    val recent = remember(jobs) { jobs.filter { it.status == Status.DONE }.take(3) }

    LaunchedEffect(shared) {
        shared?.let { input = it; Shared.text.value = null }
    }

    fun resolve() {
        val urls = extractLinks(input)
        if (urls.isEmpty()) {
            results = listOf(LinkRes.Err(input.take(60), "No Telegram link found in the text"))
            return
        }
        busy = true
        scope.launch {
            results = urls.map { u ->
                async<LinkRes> {
                    try {
                        LinkRes.Ok(Tg.resolveLink(u))
                    } catch (e: Exception) {
                        LinkRes.Err(u, e.message ?: "Failed to resolve")
                    }
                }
            }.awaitAll()
            busy = false
        }
    }

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when {
        hour < 5 -> "Good night"
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            val shownName = me?.firstName?.ifBlank { null } ?: "Welcome"
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, color = Muted, fontSize = 14.sp)
                    Text(shownName, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(12.dp))
                Avatar(me?.profilePhoto?.small?.id ?: 0, shownName, 52.dp)
            }
        }
        item { Hero(stats, conn) }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Download from link", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
                Text("Paste one or more t.me message links", fontSize = 13.sp, color = Muted)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    placeholder = { Text("https://t.me/channel/123") },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    colors = fieldColors(), maxLines = 3,
                    trailingIcon = {
                        IconButton(onClick = { clip.getText()?.text?.let { input = it } }) {
                            Icon(Icons.Rounded.ContentPaste, "Paste", tint = Green)
                        }
                    },
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { resolve() }, enabled = !busy && input.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(50.dp), shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Green),
                ) { Text(if (busy) "Looking up…" else "Find file", fontWeight = FontWeight.SemiBold) }
            }
        }
        val oks = results.filterIsInstance<LinkRes.Ok>()
        if (oks.size > 1) {
            item {
                Button(
                    onClick = { Downloads.enqueueAll(oks.map { it.m }) },
                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink),
                ) { Text("Download all ${oks.size} files", fontWeight = FontWeight.SemiBold) }
            }
        }
        items(results) { r ->
            when (r) {
                is LinkRes.Ok -> MediaItemRow(r.m, byKey[r.m.key])
                is LinkRes.Err -> Panel(Modifier.fillMaxWidth(), color = DangerSoft, pad = 14.dp) {
                    Text(r.msg, color = Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(r.url, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickTile("Saved Messages", Icons.Rounded.Bookmark, Modifier.weight(1f)) { goBrowse(0) }
                QuickTile("Chats & Channels", Icons.Rounded.Campaign, Modifier.weight(1f)) { goBrowse(1) }
            }
        }
        if (recent.isNotEmpty()) {
            item {
                SectionTitle("Recent downloads") {
                    TextButton(onClick = goDownloads) { Text("See all", color = Green) }
                }
            }
            items(recent, key = { it.key }) { j ->
                JobRow(
                    j, { Downloads.pause(j.key) }, { Downloads.resume(j.key) },
                    { j.savedUri?.let { openSaved(ctx, it, j.mime) } }, { Downloads.cancel(j.key) },
                )
            }
        }
    }
}

@Composable
private fun QuickTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(24.dp)).clickable { onClick() },
        shape = RoundedCornerShape(24.dp), color = Color.White, border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(LimeSoft), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Green)
            }
            Spacer(Modifier.height(12.dp))
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Ink)
        }
    }
}

// ------------------------------------------------------------------ Browse

@Composable
fun BrowseScreen(mode: Int, setMode: (Int) -> Unit, open: ChatItem?, setOpen: (ChatItem?) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (open != null) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { setOpen(null) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Text(open.title.ifBlank { "Chat" }, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MediaBrowser(open.id, Modifier.weight(1f))
        } else {
            Text("Browse", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 12.dp))
            Pills(listOf("Saved Messages", "Chats & Channels"), mode, setMode, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(12.dp))
            if (mode == 0) SavedBrowser(Modifier.weight(1f)) else ChatList(setOpen, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SavedBrowser(modifier: Modifier) {
    var id by remember { mutableStateOf<Long?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try { id = Tg.savedChatId() } catch (e: Exception) { err = e.message }
    }
    val cid = id
    if (cid != null) MediaBrowser(cid, modifier)
    else Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (err != null) Text(err ?: "", color = Danger) else CircularProgressIndicator(color = Green)
    }
}

@Composable
fun MediaBrowser(chatId: Long, modifier: Modifier = Modifier) {
    val state = remember(chatId) { BrowseStore.get(chatId) }
    val jobs by Downloads.jobs.collectAsState()
    val byKey = remember(jobs) { jobs.associateBy { it.key } }
    var selected by remember(chatId) { mutableStateOf(setOf<String>()) }
    val selectMode = selected.isNotEmpty()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val sort = BrowseStore.sort
    val shown by remember(state) { derivedStateOf { BrowseStore.sort.sort(state.items) } }
    var syncing by remember(chatId) { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val syncTick by Tg.syncTick.collectAsState()
    val auto = remember { Prefs.autoSync }

    suspend fun syncNow() {
        if (syncing) return
        syncing = true
        try {
            Tg.syncChat(chatId)
            state.refreshTop()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // keep the list as it is; the sync button can be tried again
        } finally {
            syncing = false
        }
    }

    DisposableEffect(chatId) {
        Tg.openChat(chatId)
        onDispose { Tg.closeChat(chatId) }
    }
    LaunchedEffect(chatId, state.filter, state.query) {
        if (state.loadedKey != null && state.loadedKey != state.currentKey) delay(350)
        state.ensure()
    }
    // sync when the list opens and after every reconnect
    LaunchedEffect(chatId, syncTick) { syncNow() }
    // auto sync: live updates and a periodic pull
    LaunchedEffect(chatId) { if (auto) Tg.mediaEvents.collect { state.onEvent(it) } }
    LaunchedEffect(chatId) {
        if (auto) while (true) {
            delay(30_000)
            syncNow()
        }
    }
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= shown.size - 6
        }
    }
    LaunchedEffect(nearEnd, shown.size, state.loadedKey, state.error) {
        if (nearEnd && state.loadedKey != null) scope.launch { state.loadMore() }
    }
    // sorting by name or size needs the whole list, so keep loading in the background
    LaunchedEffect(sort, state.items.size, state.end, state.loadedKey) {
        if (sort != SortMode.NEWEST && state.loadedKey != null && !state.end && state.items.size < 1500) state.loadMore()
    }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.query, onValueChange = { state.query = it },
                placeholder = { Text("Search in this chat") }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(50), colors = fieldColors(),
            )
            IconButton(onClick = { scope.launch { syncNow() } }) {
                if (syncing) CircularProgressIndicator(Modifier.size(22.dp), color = Green, strokeWidth = 2.5.dp)
                else Icon(Icons.Rounded.Refresh, "Sync", tint = Green)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 16.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Filter.values().forEach { f ->
                    FilterChip(
                        selected = state.filter == f, onClick = { state.filter = f }, label = { Text(f.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White, selectedContainerColor = Green,
                            selectedLabelColor = Color.White, labelColor = Ink,
                        ),
                    )
                }
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, "Sort by", tint = Green)
                }
                DropdownMenu(
                    expanded = sortMenu, onDismissRequest = { sortMenu = false },
                    modifier = Modifier.background(Color.White),
                ) {
                    SortMode.values().forEach { m ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    m.label, color = if (m == sort) Green else Ink,
                                    fontWeight = if (m == sort) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = { BrowseStore.sort = m; sortMenu = false },
                            trailingIcon = if (m == sort) {
                                { Icon(Icons.Rounded.Check, null, tint = Green) }
                            } else null,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (selectMode) 96.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(shown, key = { it.key }) { m ->
                    MediaItemRow(
                        m, byKey[m.key], selected = m.key in selected, selectMode = selectMode,
                        onToggleSelect = { selected = if (m.key in selected) selected - m.key else selected + m.key },
                    )
                }
                item {
                    when {
                        state.loading -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Green, modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                        }
                        state.error != null -> Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(state.error ?: "", color = Danger, fontSize = 13.sp)
                            TextButton(onClick = { state.retry() }) { Text("Retry", color = Green) }
                        }
                        state.items.isEmpty() && state.loadedKey != null -> Empty("Nothing found here")
                    }
                }
            }
            if (selectMode) {
                Surface(
                    Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(30.dp), color = GreenDark,
                ) {
                    Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${selected.size} selected", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { selected = emptySet() }) { Text("Clear", color = Color.White.copy(alpha = .7f)) }
                        Button(
                            onClick = {
                                state.items.filter { it.key in selected && byKey[it.key] == null }.forEach { Downloads.enqueue(it) }
                                selected = emptySet()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink),
                        ) { Text("Download", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatList(onOpen: (ChatItem) -> Unit, modifier: Modifier) {
    val chats by Tg.chats.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var remote by remember { mutableStateOf<List<ChatItem>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val auto = remember { Prefs.autoSync }

    LaunchedEffect(Unit) {
        runCatching { Tg.refreshChats() }
        if (auto) while (true) {
            delay(60_000)
            runCatching { Tg.refreshChats() }
        }
    }
    LaunchedEffect(q) {
        remote = emptyList()
        if (q.trim().length >= 3) {
            delay(500)
            remote = runCatching { Tg.searchChats(q.trim()) }.getOrDefault(emptyList())
        }
    }
    val filtered = remember(chats, q, kind) {
        chats.filter { c ->
            val k = when (kind) {
                1 -> c.kind == ChatKind.CHANNEL
                2 -> c.kind == ChatKind.GROUP
                3 -> c.kind == ChatKind.USER
                else -> true
            }
            k && (q.isBlank() || c.title.contains(q.trim(), ignoreCase = true))
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = q, onValueChange = { q = it }, placeholder = { Text("Search chats or public channels") },
                singleLine = true, leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(50), colors = fieldColors(),
            )
            IconButton(onClick = { scope.launch { runCatching { Tg.refreshChats() } } }) {
                Icon(Icons.Rounded.Refresh, "Refresh", tint = Green)
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("All", "Channels", "Groups", "Chats").forEachIndexed { i, label ->
                FilterChip(
                    selected = kind == i, onClick = { kind = i }, label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White, selectedContainerColor = Green,
                        selectedLabelColor = Color.White, labelColor = Ink,
                    ),
                )
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(filtered, key = { it.id }) { c -> ChatRow(c) { onOpen(c) } }
            if (remote.isNotEmpty()) {
                item { SectionTitle("Public results", Modifier.padding(top = 8.dp)) }
                items(remote, key = { "r${it.id}" }) { c -> ChatRow(c) { onOpen(c) } }
            }
            if (chats.isEmpty()) item { Empty("No chats loaded yet") }
        }
    }
}

// ------------------------------------------------------------------ Downloads

@Composable
fun DownloadsScreen() {
    val jobs by Downloads.jobs.collectAsState()
    val stats by Downloads.stats.collectAsState()
    val conn by Tg.connection.collectAsState()
    val ctx = LocalContext.current
    val active = remember(jobs) { jobs.filter { it.status != Status.DONE } }
    val done = remember(jobs) { jobs.filter { it.status == Status.DONE } }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Downloads", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.padding(horizontal = 4.dp)) }
        item { Hero(stats, conn) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { Downloads.pauseAll() }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("Pause all", color = Green) }
                OutlinedButton(onClick = { Downloads.resumeAll() }, shape = CircleShape, modifier = Modifier.weight(1f)) { Text("Resume all", color = Green) }
            }
        }
        item { SectionTitle("In progress (${active.size})") }
        if (active.isEmpty()) item { Empty("Nothing downloading") }
        items(active, key = { it.key }) { j ->
            JobRow(
                j, { Downloads.pause(j.key) }, { Downloads.resume(j.key) },
                { j.savedUri?.let { openSaved(ctx, it, j.mime) } }, { Downloads.cancel(j.key) },
            )
        }
        item {
            SectionTitle("Completed (${done.size})") {
                if (done.isNotEmpty()) TextButton(onClick = { Downloads.clearFinished() }) { Text("Clear list", color = Green) }
            }
        }
        items(done, key = { it.key }) { j ->
            JobRow(
                j, { }, { }, { j.savedUri?.let { openSaved(ctx, it, j.mime) } }, { Downloads.cancel(j.key) },
            )
        }
    }
}

// ------------------------------------------------------------------ Settings

@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
            Text(desc, fontSize = 13.sp, color = Muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = Green,
                uncheckedThumbColor = Color.White, uncheckedTrackColor = Line, uncheckedBorderColor = Line,
            ),
        )
    }
}

@Composable
private fun SizeRow(label: String, note: String?, bytes: Long?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Ink)
            if (note != null) Text(note, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Text(bytes?.let { fmtBytes(it) } ?: "Calculating…", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Green)
    }
}

@Composable
fun SettingsScreen() {
    val me by Tg.me.collectAsState()
    val ctx = LocalContext.current
    val activity = ctx as ComponentActivity
    val scope = rememberCoroutineScope()
    var allFiles by remember { mutableStateOf(Saver.hasAllFilesAccess()) }
    var batteryOk by remember { mutableStateOf(Storage.batteryExempt(ctx)) }
    var parallel by remember { mutableIntStateOf(Prefs.maxParallel) }
    var autoSync by remember { mutableStateOf(Prefs.autoSync) }
    var dlPath by remember { mutableStateOf(Saver.displayPath()) }
    var dlIsDefault by remember { mutableStateOf(Saver.isDefaultDir()) }
    var scale by remember { mutableFloatStateOf(Prefs.uiScale.value) }
    var confirm by remember { mutableStateOf(false) }
    var keysDialog by remember { mutableStateOf(false) }
    var keysSaved by remember { mutableStateOf(false) }
    var customOn by remember { mutableStateOf(Tg.usingCustomKeys) }
    var cacheSize by remember { mutableStateOf<Long?>(null) }
    var tempSize by remember { mutableStateOf<Long?>(null) }
    var folderSize by remember { mutableStateOf<Long?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var cleaning by remember { mutableStateOf(false) }

    DisposableEffect(activity) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                allFiles = Saver.hasAllFilesAccess()
                batteryOk = Storage.batteryExempt(ctx)
            }
        }
        activity.lifecycle.addObserver(obs)
        onDispose { activity.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(tick, dlPath) {
        cacheSize = null; tempSize = null; folderSize = null
        withContext(Dispatchers.IO) {
            cacheSize = Storage.cacheBytes()
            tempSize = Storage.tempBytes()
            folderSize = Storage.folderBytes()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val path = Storage.treeUriToPath(uri)
            if (path == null) {
                Toast.makeText(ctx, "Could not use that folder", Toast.LENGTH_SHORT).show()
            } else {
                Prefs.downloadDir = path
                dlPath = Saver.displayPath()
                dlIsDefault = false
                if (!Saver.hasAllFilesAccess()) {
                    Toast.makeText(ctx, "Allow all-files access so files can be saved in this folder", Toast.LENGTH_LONG).show()
                    openAllFilesSettings(ctx)
                }
            }
        }
    }

    val userName = listOfNotNull(me?.firstName, me?.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Telegram user" }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.padding(horizontal = 4.dp)) }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Account", fontSize = 13.sp, color = Muted, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(me?.profilePhoto?.small?.id ?: 0, userName, 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(userName, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!me?.phoneNumber.isNullOrBlank()) Text("+${me?.phoneNumber}", color = Muted, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = { confirm = true }, shape = CircleShape,
                    border = BorderStroke(1.dp, Danger),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = Danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Log out", color = Danger)
                }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                SwitchRow(
                    "Auto sync",
                    "Show new files from Saved Messages and chats as they arrive, and refresh chats in the background. Use the refresh button in Browse to sync by hand.",
                    autoSync,
                ) { autoSync = it; Prefs.autoSync = it }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Parallel downloads", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
                Text("How many files download at once. Each file already uses several connections inside TDLib.", fontSize = 13.sp, color = Muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..6).forEach { n ->
                        FilterChip(
                            selected = parallel == n,
                            onClick = { parallel = n; Downloads.setMaxParallel(n) },
                            label = { Text("$n") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color.White, selectedContainerColor = Green,
                                selectedLabelColor = Color.White, labelColor = Ink,
                            ),
                        )
                    }
                }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Save location", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
                Text(dlPath, color = Green, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (allFiles) "All-files access is on: finished files are moved instantly, no copy."
                    else "Without all-files access, finished files are copied to Downloads (slow for multi-GB files). Turn it on for instant save and custom folders.",
                    fontSize = 13.sp, color = Muted,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { picker.launch(null) },
                        shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = Green),
                    ) { Text("Change folder") }
                    if (!dlIsDefault) OutlinedButton(
                        onClick = {
                            Prefs.downloadDir = ""
                            dlPath = Saver.displayPath()
                            dlIsDefault = true
                        },
                        shape = CircleShape, border = BorderStroke(1.dp, Green),
                    ) { Text("Reset", color = Green) }
                }
                if (!allFiles) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { openAllFilesSettings(ctx) },
                        shape = CircleShape, border = BorderStroke(1.dp, Green),
                    ) { Text("Allow all-files access", color = Green) }
                }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Keep running in background", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
                Text(
                    if (batteryOk) "Battery optimization is off for this app, so Android will not stop your downloads in the background."
                    else "Android can stop downloads when the screen is off. Turn battery optimization off for this app to prevent it.",
                    fontSize = 13.sp, color = Muted,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!batteryOk) Button(
                        onClick = {
                            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                            runCatching { ctx.startActivity(i) }
                                .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                        },
                        shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = Green),
                    ) { Text("Turn off optimization") }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                            }
                        },
                        shape = CircleShape, border = BorderStroke(1.dp, Green),
                    ) { Text("App settings", color = Green) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "On some phones (Xiaomi, Oppo, Vivo, Samsung) also allow autostart or set battery to \"No restrictions\" in App settings.",
                    fontSize = 12.sp, color = Muted,
                )
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Storage", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
                Spacer(Modifier.height(4.dp))
                SizeRow("Cache", "Thumbnails, profile pictures, cached media", cacheSize)
                SizeRow("Temporary files", "Partial downloads and scratch data", tempSize)
                SizeRow("Download folder", dlPath, folderSize)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        enabled = !cleaning,
                        onClick = {
                            cleaning = true
                            scope.launch {
                                val msg = Storage.cleanCache()
                                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                cleaning = false
                                tick++
                            }
                        },
                        shape = CircleShape, border = BorderStroke(1.dp, Green),
                    ) { Text("Clean cache", color = Green) }
                    OutlinedButton(
                        enabled = !cleaning,
                        onClick = {
                            cleaning = true
                            scope.launch {
                                val msg = Storage.cleanTemp()
                                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                cleaning = false
                                tick++
                            }
                        },
                        shape = CircleShape, border = BorderStroke(1.dp, Green),
                    ) { Text("Clean temp files", color = Green) }
                }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("UI scale", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink, modifier = Modifier.weight(1f))
                    Text("${(scale * 100).roundToInt()}%", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Green)
                }
                Text("Make everything smaller or larger. Applied when you let go of the slider.", fontSize = 13.sp, color = Muted)
                Slider(
                    value = scale, onValueChange = { scale = it },
                    valueRange = 0.7f..1.3f, steps = 11,
                    onValueChangeFinished = { Prefs.setUiScale(scale) },
                    colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green, inactiveTrackColor = Line),
                )
                if ((scale * 100).roundToInt() != 100) OutlinedButton(
                    onClick = { scale = 1f; Prefs.setUiScale(1f) },
                    shape = CircleShape, border = BorderStroke(1.dp, Green),
                ) { Text("Reset to 100%", color = Green) }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("API keys (optional)", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
                Text(
                    when {
                        customOn -> "Using your custom keys."
                        Tg.hasBuiltInKeys -> "Using the keys built into this app."
                        else -> "No keys set."
                    },
                    fontSize = 13.sp, color = Muted,
                )
                if (keysSaved) {
                    Spacer(Modifier.height(4.dp))
                    Text("Saved. Log out and sign in again to apply.", fontSize = 13.sp, color = Green, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { keysDialog = true }, shape = CircleShape,
                    border = BorderStroke(1.dp, Green),
                ) { Text(if (customOn) "Edit custom keys" else "Use custom keys", color = Green) }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth(), color = LimeSoft) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, tint = Green)
                    Spacer(Modifier.width(10.dp))
                    Text("Private by design", fontWeight = FontWeight.SemiBold, color = Green)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "No ads, no analytics, no servers of ours. This app only talks to Telegram through TDLib built from the official source. " +
                        "Your session lives in this app's private storage.",
                    fontSize = 13.sp, color = Ink,
                )
            }
        }
        item {
            Text("TG Downloader ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }

    if (keysDialog) {
        var kid by remember { mutableStateOf(if (Prefs.apiId != 0) Prefs.apiId.toString() else "") }
        var khash by remember { mutableStateOf(Prefs.apiHash) }
        val ok = (kid.toIntOrNull() ?: 0) != 0 && khash.length >= 16
        AlertDialog(
            onDismissRequest = { keysDialog = false },
            containerColor = Color.White,
            title = { Text("Custom API keys") },
            text = {
                Column {
                    Text("From my.telegram.org → API development tools. Applied on next sign-in.", fontSize = 13.sp, color = Muted)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = kid, onValueChange = { kid = it.filter(Char::isDigit) }, label = { Text("api_id") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = khash, onValueChange = { khash = it.trim() }, label = { Text("api_hash") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    Tg.setCustomKeys(kid.toIntOrNull() ?: 0, khash)
                    customOn = true; keysSaved = true; keysDialog = false
                }) { Text("Save", color = if (ok) Green else Muted) }
            },
            dismissButton = {
                Row {
                    if (customOn) TextButton(onClick = {
                        Tg.clearCustomKeys()
                        customOn = false; keysSaved = true; keysDialog = false
                    }) { Text("Remove", color = Danger) }
                    TextButton(onClick = { keysDialog = false }) { Text("Cancel", color = Green) }
                }
            },
        )
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = Color.White,
            title = { Text("Log out?") },
            text = { Text("This removes your Telegram session and the download list from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    BrowseStore.clear()
                    scope.launch { runCatching { Tg.logout() } }
                }) { Text("Log out", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = Green) } },
        )
    }
}
