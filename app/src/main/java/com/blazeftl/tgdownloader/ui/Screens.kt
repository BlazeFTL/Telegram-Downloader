@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.blazeftl.tgdownloader.ui

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.blazeftl.tgdownloader.BuildConfig
import com.blazeftl.tgdownloader.ChatItem
import com.blazeftl.tgdownloader.ChatKind
import com.blazeftl.tgdownloader.DlJob
import com.blazeftl.tgdownloader.Downloads
import com.blazeftl.tgdownloader.Filter
import com.blazeftl.tgdownloader.Media
import com.blazeftl.tgdownloader.Prefs
import com.blazeftl.tgdownloader.Saver
import com.blazeftl.tgdownloader.Shared
import com.blazeftl.tgdownloader.SortMode
import com.blazeftl.tgdownloader.Status
import com.blazeftl.tgdownloader.Storage
import com.blazeftl.tgdownloader.Tg
import com.blazeftl.tgdownloader.extractLinks
import com.blazeftl.tgdownloader.fmtBytes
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
    val i = Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
    runCatching { ctx.startActivity(i) }
        .onFailure { runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
}

@Composable
fun MediaItemRow(
    index: Int,
    count: Int,
    m: Media,
    job: DlJob?,
    selected: Boolean = false,
    selectMode: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val open: () -> Unit = { job?.let { j -> j.savedUri?.let { u -> openSaved(ctx, u, j.mime) } } }
    MediaRow(
        index = index, count = count, modifier = Modifier.padding(bottom = ListItemDefaults.SegmentedGap),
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
fun HomeScreen(goBrowse: (Int) -> Unit, goDownloads: () -> Unit, goSettings: () -> Unit) {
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
    val byKey = remember(jobs) { jobs.associateBy { it.key } }
    val recent = remember(jobs) { jobs.filter { it.status == Status.DONE }.take(3) }
    var details by remember { mutableStateOf<String?>(null) }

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
            Downloads.enqueueAll(results.filterIsInstance<LinkRes.Ok>().map { it.m })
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

    val shownName = me?.firstName?.ifBlank { null } ?: "Welcome"

    Column(Modifier.fillMaxSize()) {
        AppBar("TG Downloader", subtitle = "$greeting, $shownName") {
            IconButton(onClick = goSettings) { Avatar(me?.profilePhoto?.small?.id ?: 0, shownName, 36.dp) }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp + LocalBarPad.current),
        ) {
            item { Hero(stats, conn) }
            item { SectionHeader("Download from link") }
            item {
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    label = { Text("Paste a Telegram link") },
                    placeholder = { Text("https://t.me/channel/123") },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    colors = fieldColors(), maxLines = 3,
                    leadingIcon = { Icon(Icons.Rounded.Link, null) },
                    trailingIcon = {
                        IconButton(onClick = { clip.getText()?.text?.let { input = it } }) {
                            Icon(Icons.Rounded.ContentPaste, "Paste", tint = Primary)
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                BigButton(
                    if (busy) "Starting…" else "Download File", Icons.Rounded.Download, { resolve() },
                    enabled = input.isNotBlank(), busy = busy,
                )
                Spacer(Modifier.height(10.dp))
            }
            itemsIndexed(results) { i, r ->
                when (r) {
                    is LinkRes.Ok -> MediaItemRow(i, results.size, r.m, byKey[r.m.key])
                    is LinkRes.Err -> Entry(
                        i, results.size, r.msg, Modifier.padding(bottom = ListItemDefaults.SegmentedGap),
                        supporting = r.url, leading = { Icon(Icons.Rounded.ErrorOutline, null, tint = Danger) },
                    )
                }
            }
            item { SectionHeader("Browse") }
            item {
                val c = MaterialTheme.colorScheme
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("Saved", "Files you saved", Icons.Rounded.Bookmark, c.primary, c.onPrimary, Modifier.weight(1f)) { goBrowse(0) }
                    Tile("Chats", "Browse and search media", Icons.Rounded.Forum, c.tertiaryContainer, c.onTertiaryContainer, Modifier.weight(1f)) { goBrowse(1) }
                }
            }
            if (recent.isNotEmpty()) {
                item {
                    SectionHeader("Recent downloads") {
                        TextButton(onClick = goDownloads) {
                            Text("See all")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp))
                        }
                    }
                }
                itemsIndexed(recent, key = { _, j -> j.key }) { i, j ->
                    JobRow(i, recent.size, j, Modifier.padding(bottom = ListItemDefaults.SegmentedGap)) { details = j.key }
                }
            }
        }
    }
    details?.let { key -> JobSheet(key) { details = null } }
}

// ------------------------------------------------------------------ Browse

@Composable
fun BrowseScreen(mode: Int, setMode: (Int) -> Unit, open: ChatItem?, setOpen: (ChatItem?) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (open != null) {
            AppBar(open.title.ifBlank { "Chat" }, onBack = { setOpen(null) })
            MediaBrowser(open.id, Modifier.weight(1f))
        } else {
            AppBar("Browse")
            PrimaryTabRow(selectedTabIndex = mode, containerColor = Bg) {
                LeadingIconTab(
                    selected = mode == 0, onClick = { setMode(0) },
                    text = { Text("Saved", maxLines = 1) }, icon = { Icon(Icons.Rounded.Bookmark, null) },
                )
                LeadingIconTab(
                    selected = mode == 1, onClick = { setMode(1) },
                    text = { Text("Chats", maxLines = 1) }, icon = { Icon(Icons.Rounded.Forum, null) },
                )
            }
            Spacer(Modifier.height(12.dp))
            if (mode == 0) SavedBrowser(Modifier.weight(1f)) else ChatList(setOpen, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, placeholder = { Text(hint, maxLines = 1) }, singleLine = true,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (value.isEmpty()) null else {
            { IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear") } }
        },
        modifier = modifier, shape = RoundedCornerShape(16.dp), colors = fieldColors(),
    )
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
        if (err != null) Text(err ?: "", color = Danger) else LoadingIndicator(Modifier.size(56.dp))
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

    var pulled by remember(chatId) { mutableStateOf(false) }
    val pull = rememberPullToRefreshState()

    Column(modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(state.query, { state.query = it }, "Search this chat", Modifier.weight(1f))
            IconButton(onClick = { scope.launch { syncNow() } }) {
                if (syncing) LoadingIndicator(Modifier.size(32.dp))
                else Icon(Icons.Rounded.Refresh, "Sync")
            }
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort by") }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SortMode.values().forEach { m ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    m.label, color = if (m == sort) Primary else Ink,
                                    fontWeight = if (m == sort) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = { BrowseStore.sort = m; sortMenu = false },
                            leadingIcon = {
                                Icon(
                                    when (m) {
                                        SortMode.NEWEST -> Icons.Rounded.Schedule
                                        SortMode.OLDEST -> Icons.Rounded.History
                                        SortMode.NAME_AZ, SortMode.NAME_ZA -> Icons.Rounded.SortByAlpha
                                        SortMode.SIZE_DESC -> Icons.Rounded.ArrowDownward
                                        SortMode.SIZE_ASC -> Icons.Rounded.ArrowUpward
                                    }, null,
                                )
                            },
                            trailingIcon = if (m == sort) {
                                { Icon(Icons.Rounded.Check, null, tint = Primary) }
                            } else null,
                        )
                    }
                }
            }
        }
        Segments(
            Filter.values().map { f ->
                f.label to when (f) {
                    Filter.DOCS -> Icons.Rounded.Description
                    Filter.VIDEO -> Icons.Rounded.Movie
                    Filter.AUDIO -> Icons.Rounded.Headphones
                    Filter.PHOTO -> Icons.Rounded.Image
                }
            },
            state.filter.ordinal,
            { state.filter = Filter.values()[it] },
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        PullToRefreshBox(
            isRefreshing = pulled,
            onRefresh = {
                pulled = true
                scope.launch { try { syncNow() } finally { pulled = false } }
            },
            state = pull,
            modifier = Modifier.weight(1f),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(state = pull, isRefreshing = pulled, modifier = Modifier.align(Alignment.TopCenter))
            },
        ) {
            LazyColumn(
                Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = (if (selectMode) 96.dp else 16.dp) + LocalBarPad.current),
            ) {
                itemsIndexed(shown, key = { _, m -> m.key }) { i, m ->
                    MediaItemRow(
                        i, shown.size, m, byKey[m.key], selected = m.key in selected, selectMode = selectMode,
                        onToggleSelect = { selected = if (m.key in selected) selected - m.key else selected + m.key },
                    )
                }
                item {
                    when {
                        state.loading -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator(Modifier.size(56.dp))
                        }
                        state.error != null -> Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(state.error ?: "", color = Danger, fontSize = 13.sp)
                            TextButton(onClick = { state.retry() }) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                        state.items.isEmpty() && state.loadedKey != null -> EmptyState(Icons.Rounded.SearchOff, "Nothing found here")
                    }
                }
            }
            if (selectMode) {
                Surface(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBarPad.current).padding(12.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(36.dp), color = CardBg, shadowElevation = 8.dp,
                ) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Clear") }
                        Text("${selected.size} selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { selected = shown.map { it.key }.toSet() }) { Icon(Icons.Rounded.SelectAll, "Select all") }
                        Button(
                            onClick = {
                                state.items.filter { it.key in selected && byKey[it.key] == null }.forEach { Downloads.enqueue(it) }
                                selected = emptySet()
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download")
                        }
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
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(q, { q = it }, "Search chats or channels", Modifier.weight(1f))
            IconButton(onClick = { scope.launch { runCatching { Tg.refreshChats() } } }) {
                Icon(Icons.Rounded.Refresh, "Refresh")
            }
        }
        Segments(
            listOf(
                "All" to Icons.Rounded.Apps,
                "Channels" to Icons.Rounded.Campaign,
                "Groups" to Icons.Rounded.Groups,
                "Chats" to Icons.Rounded.Person,
            ),
            kind, { kind = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp + LocalBarPad.current),
        ) {
            itemsIndexed(filtered, key = { _, c -> c.id }) { i, c ->
                ChatRow(i, filtered.size, c, Modifier.padding(bottom = ListItemDefaults.SegmentedGap)) { onOpen(c) }
            }
            if (remote.isNotEmpty()) {
                item { SectionHeader("Public results") }
                itemsIndexed(remote, key = { _, c -> "r${c.id}" }) { i, c ->
                    ChatRow(i, remote.size, c, Modifier.padding(bottom = ListItemDefaults.SegmentedGap)) { onOpen(c) }
                }
            }
            if (chats.isEmpty()) item { EmptyState(Icons.Rounded.Forum, "No chats loaded yet") }
        }
    }
}

// ------------------------------------------------------------------ Downloads

private fun LazyListScope.jobSection(
    title: String,
    list: List<DlJob>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDetails: (String) -> Unit,
) {
    if (list.isEmpty()) return
    item(key = title) { SectionHeader("$title (${list.size})") }
    itemsIndexed(list, key = { _, j -> j.key }) { i, j ->
        JobRow(
            i, list.size, j, Modifier.padding(bottom = ListItemDefaults.SegmentedGap),
            selected = j.key in selected, selectMode = selected.isNotEmpty(),
            onToggleSelect = { onToggle(j.key) },
        ) { onDetails(j.key) }
    }
}

@Composable
fun DownloadsScreen() {
    val jobs by Downloads.jobs.collectAsState()
    val stats by Downloads.stats.collectAsState()
    val conn by Tg.connection.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var details by remember { mutableStateOf<String?>(null) }
    var selection by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteFiles by remember { mutableStateOf(false) }
    val active = remember(jobs) { jobs.filter { it.status != Status.DONE && it.status != Status.FAILED } }
    val done = remember(jobs) { jobs.filter { it.status == Status.DONE } }
    val failed = remember(jobs) { jobs.filter { it.status == Status.FAILED } }
    val shown = when (tab) {
        0 -> jobs
        1 -> active
        2 -> done
        else -> failed
    }
    val picked = remember(shown, selection) { shown.filter { it.key in selection } }
    val keys = picked.mapTo(HashSet()) { it.key }
    val selectMode = keys.isNotEmpty()
    val toggle: (String) -> Unit = { selection = if (it in selection) selection - it else selection + it }
    val tabs = listOf(
        "All" to Icons.AutoMirrored.Rounded.List,
        "Active" to Icons.Rounded.Downloading,
        "Finished" to Icons.Rounded.TaskAlt,
        "Errors" to Icons.Rounded.ErrorOutline,
    )
    androidx.activity.compose.BackHandler(selectMode) { selection = emptySet() }

    Column(Modifier.fillMaxSize()) {
        AppBar("Downloads")
        PrimaryScrollableTabRow(selectedTabIndex = tab, containerColor = Bg, edgePadding = 4.dp) {
            tabs.forEachIndexed { i, (label, icon) ->
                LeadingIconTab(
                    selected = tab == i, onClick = { tab = i; selection = emptySet() },
                    text = { Text(label) }, icon = { Icon(icon, null) },
                )
            }
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 12.dp,
                    bottom = (if (selectMode) 96.dp else 24.dp) + LocalBarPad.current,
                ),
            ) {
                if (tab < 2) item(key = "hero") { Hero(stats, conn) }
                if (tab == 0 || tab == 1) jobSection("In progress", active, keys, toggle) { details = it }
                if (tab == 0 || tab == 3) jobSection("Failed", failed, keys, toggle) { details = it }
                if (tab == 0 || tab == 2) jobSection("Finished", done, keys, toggle) { details = it }
                if (shown.isEmpty()) item(key = "empty") {
                    EmptyState(if (tab == 3) Icons.Rounded.TaskAlt else Icons.Rounded.CloudDownload, if (tab == 3) "No errors" else "Nothing here yet")
                }
            }
            if (selectMode) {
                Surface(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBarPad.current).padding(12.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(36.dp), color = CardBg, shadowElevation = 8.dp,
                ) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Rounded.Close, "Clear") }
                        Text("${keys.size} selected", fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                        IconButton(onClick = { selection = shown.map { it.key }.toSet() }) { Icon(Icons.Rounded.SelectAll, "Select all") }
                        IconButton(
                            onClick = { Downloads.resumeMany(keys); selection = emptySet() },
                            enabled = picked.any { it.status == Status.PAUSED || it.status == Status.FAILED },
                        ) { Icon(Icons.Rounded.PlayArrow, "Resume") }
                        IconButton(
                            onClick = { Downloads.pauseMany(keys); selection = emptySet() },
                            enabled = picked.any { it.status == Status.DOWNLOADING || it.status == Status.QUEUED },
                        ) { Icon(Icons.Rounded.Pause, "Pause") }
                        IconButton(onClick = { deleteFiles = false; confirmDelete = true }) {
                            Icon(Icons.Rounded.Delete, "Delete", tint = Danger)
                        }
                    }
                }
            }
        }
    }
    if (confirmDelete && selectMode) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Rounded.Delete, null) },
            title = { Text("Delete ${keys.size} selected?") },
            text = {
                Column {
                    Text("They are removed from the list. Unfinished data is erased.")
                    if (picked.any { it.status == Status.DONE }) Row(
                        Modifier.fillMaxWidth().clickable { deleteFiles = !deleteFiles }.padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                        Text("Also delete saved files from this phone")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Downloads.removeMany(keys, deleteFiles)
                    selection = emptySet()
                    confirmDelete = false
                }) { Text("Delete", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    details?.let { key -> JobSheet(key) { details = null } }
}

// ------------------------------------------------------------------ Settings

@Composable
private fun CheckSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange,
        thumbContent = if (checked) {
            { Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
        } else null,
    )
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), content = content)
}

@Composable
fun SettingsScreen() {
    val me by Tg.me.collectAsState()
    val ctx = LocalContext.current
    val activity = ctx as ComponentActivity
    val scope = rememberCoroutineScope()
    var allFiles by remember { mutableStateOf(Saver.hasAllFilesAccess()) }
    var batteryOk by remember { mutableStateOf(Storage.batteryExempt(ctx)) }
    var notifOk by remember { mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled()) }
    var parallel by remember { mutableIntStateOf(Prefs.maxParallel) }
    var autoSync by remember { mutableStateOf(Prefs.autoSync) }
    var dlPath by remember { mutableStateOf(Saver.displayPath()) }
    var dlIsDefault by remember { mutableStateOf(Saver.isDefaultDir()) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    androidx.activity.compose.BackHandler(page != 0) { page = 0 }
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
                notifOk = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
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

    val disk = remember(tick, folderSize) {
        runCatching { StatFs(Environment.getExternalStorageDirectory().path).let { it.availableBytes to it.totalBytes } }
            .getOrDefault(0L to 0L)
    }
    fun sizeText(b: Long?) = b?.let { fmtBytes(it) } ?: "Calculating…"
    fun clean(action: suspend () -> String) {
        if (cleaning) return
        cleaning = true
        scope.launch {
            Toast.makeText(ctx, action(), Toast.LENGTH_LONG).show()
            cleaning = false
            tick++
        }
    }

    val listState = remember(page) { androidx.compose.foundation.lazy.LazyListState() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + LocalBarPad.current),
        ) {
            item {
                val (title, sub, icon) = when (page) {
                    1 -> Triple("Downloads", "Queue, folder and background", Icons.Rounded.Download)
                    2 -> Triple("Look & feel", "Theme, scale and bottom bar", Icons.Rounded.Palette)
                    3 -> Triple("Storage", "Space used and cleanup", Icons.Rounded.SdStorage)
                    4 -> Triple("About", "Keys, privacy and version", Icons.Rounded.Info)
                    else -> Triple("Settings", "Make TG Downloader yours", Icons.Rounded.Settings)
                }
                PageHeader(icon, title, sub, if (page == 0) null else ({ page = 0 }))
            }
            if (page == 0) {
            item {
                SummaryCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(me?.profilePhoto?.small?.id ?: 0, userName, 56.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(userName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (!me?.phoneNumber.isNullOrBlank()) Text("+${me?.phoneNumber}", color = Muted)
                        }
                        IconButton(onClick = { confirm = true }) { Icon(Icons.AutoMirrored.Rounded.Logout, "Log out", tint = Danger) }
                    }
                }
            }
            }
            if (page == 0) item {
                val c = MaterialTheme.colorScheme
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Tile("Downloads", "Queue and folder", Icons.Rounded.Download, c.primary, c.onPrimary, Modifier.weight(1f)) { page = 1 }
                        Tile("Look & feel", "Theme and bottom bar", Icons.Rounded.Palette, c.tertiaryContainer, c.onTertiaryContainer, Modifier.weight(1f)) { page = 2 }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Tile("Storage", "${fmtBytes(disk.first)} free", Icons.Rounded.SdStorage, c.primaryContainer, c.onPrimaryContainer, Modifier.weight(1f)) { page = 3 }
                        Tile("About", "BlazeFTL", Icons.Rounded.Info, c.secondary, c.onSecondary, Modifier.weight(1f)) { page = 4 }
                    }
                }
            }
            if (page == 1) {
            item { SectionHeader("Queue and folder") }
            item {
                Group {
                    val rows = 4 + if (dlIsDefault) 0 else 1
                    Entry(
                        0, rows, "Auto sync", icon = Icons.Rounded.Sync, supporting = "Show new files as they arrive",
                        trailing = { CheckSwitch(autoSync) { autoSync = it; Prefs.autoSync = it } },
                    )
                    Entry(
                        1, rows, "Parallel downloads", icon = Icons.Rounded.Layers, supporting = "Files downloading at once",
                        below = {
                            Segments(
                                (1..6).map { "$it" to null }, parallel - 1,
                                { parallel = it + 1; Downloads.setMaxParallel(it + 1) },
                                Modifier.padding(top = 8.dp), fill = true,
                            )
                        },
                    )
                    Entry(
                        2, rows, "Save location", icon = Icons.Rounded.Folder, supporting = dlPath,
                        onClick = { picker.launch(null) }, trailing = { Chevron() },
                    )
                    if (!dlIsDefault) Entry(
                        3, rows, "Reset save location", icon = Icons.Rounded.Restore,
                        onClick = {
                            Prefs.downloadDir = ""
                            dlPath = Saver.displayPath()
                            dlIsDefault = true
                        },
                    )
                    Entry(
                        rows - 1, rows, "All-files access", icon = Icons.Rounded.FolderOpen,
                        supporting = if (allFiles) "On: instant save, no copy" else "Off: large files are copied after download",
                        onClick = { openAllFilesSettings(ctx) },
                        trailing = { if (allFiles) Icon(Icons.Rounded.CheckCircle, "On", tint = Primary) else Chevron() },
                    )
                }
            }
            item { SectionHeader("Background") }
            item {
                Group {
                    Entry(
                        0, 3, "Notifications", icon = Icons.Rounded.Notifications,
                        supporting = if (notifOk) "On: download progress is shown" else "Off: tap to allow",
                        onClick = {
                            runCatching {
                                ctx.startActivity(
                                    Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName),
                                )
                            }
                        },
                        trailing = { if (notifOk) Icon(Icons.Rounded.CheckCircle, "On", tint = Primary) else Chevron() },
                    )
                    Entry(
                        1, 3, "Battery optimization", icon = Icons.Rounded.BatteryChargingFull,
                        supporting = if (batteryOk) "Off: downloads keep running" else "Tap to turn off so downloads are not stopped",
                        onClick = {
                            val i = if (batteryOk) Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            else Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                            runCatching { ctx.startActivity(i) }
                                .onFailure { runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                        },
                        trailing = { if (batteryOk) Icon(Icons.Rounded.CheckCircle, "Off", tint = Primary) else Chevron() },
                    )
                    Entry(
                        2, 3, "App settings", icon = Icons.Rounded.Tune, supporting = "Some phones also need autostart allowed",
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                            }
                        },
                        trailing = { Chevron() },
                    )
                }
            }
            }
            if (page == 3) {
            item {
                SummaryCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SdStorage, null, tint = Primary)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Internal storage", fontWeight = FontWeight.SemiBold)
                            Text("${fmtBytes(disk.first)} free of ${fmtBytes(disk.second)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("${fmtBytes(disk.second - disk.first)} used", color = Muted)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    WavyBar(if (disk.second > 0) 1f - disk.first.toFloat() / disk.second else 0f, false)
                }
                Spacer(Modifier.height(8.dp))
                Group {
                    Entry(
                        0, 3, "Cache", icon = Icons.Rounded.Cached, supporting = sizeText(cacheSize),
                        trailing = {
                            FilledTonalIconButton(onClick = { clean { Storage.cleanCache() } }, enabled = !cleaning) {
                                Icon(Icons.Rounded.CleaningServices, "Clean cache")
                            }
                        },
                    )
                    Entry(
                        1, 3, "Temporary files", icon = Icons.Rounded.AutoDelete, supporting = sizeText(tempSize),
                        trailing = {
                            FilledTonalIconButton(onClick = { clean { Storage.cleanTemp() } }, enabled = !cleaning) {
                                Icon(Icons.Rounded.CleaningServices, "Clean temporary files")
                            }
                        },
                    )
                    Entry(2, 3, "Download folder", icon = Icons.Rounded.Download, supporting = sizeText(folderSize))
                }
            }
            }
            if (page == 2) {
            item { SectionHeader("Appearance") }
            item {
                Entry(
                    0, 1, "UI scale  ${(scale * 100).roundToInt()}%", icon = Icons.Rounded.ZoomIn,
                    trailing = {
                        if ((scale * 100).roundToInt() != 100) IconButton(onClick = { scale = 1f; Prefs.setUiScale(1f) }) {
                            Icon(Icons.Rounded.Restore, "Reset to 100%")
                        }
                    },
                    below = {
                        Slider(
                            value = scale, onValueChange = { scale = it },
                            valueRange = 0.7f..1.3f, steps = 11,
                            onValueChangeFinished = { Prefs.setUiScale(scale) },
                        )
                    },
                )
            }
            item { Spacer(Modifier.height(8.dp)); ThemePicker() }
            item { SectionHeader("Bottom bar") }
            item {
                Group {
                    NavOption(0, "Style", navStyle, "Classic", "Floating", "Pill")
                    NavOption(1, "Labels", navLabels, "All", "Active", "None")
                    NavOption(2, "Height", navSize, "Tall", "Compact")
                    NavOption(3, "Background", navColor, "Surface", "Accent")
                    NavOption(4, "Width", navWidth, "Full", "L", "M", "S", "XS")
                }
            }
            }
            if (page == 4) {
            item {
                Group {
                    Entry(
                        0, 4, "API keys", icon = Icons.Rounded.Key,
                        supporting = when {
                            keysSaved -> "Saved. Log out and sign in again to apply."
                            customOn -> "Using your custom keys"
                            Tg.hasBuiltInKeys -> "Using built-in keys"
                            else -> "No keys set"
                        },
                        onClick = { keysDialog = true }, trailing = { Chevron() },
                    )
                    Entry(
                        1, 4, "Private by design", icon = Icons.Rounded.Lock,
                        supporting = "No ads, analytics or own servers. Talks only to Telegram via TDLib.",
                    )
                    Entry(
                        2, 4, "BlazeFTL", icon = Icons.Rounded.Code,
                        supporting = "github.com/BlazeFTL/Telegram-Downloader",
                        onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/BlazeFTL/Telegram-Downloader"))) } },
                        trailing = { Chevron() },
                    )
                    Entry(3, 4, "Version", icon = Icons.Rounded.Info, supporting = "TG Downloader ${BuildConfig.VERSION_NAME}")
                }
            }
            }
        }
        Box(
            Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                .background(if (listState.canScrollBackward) Bg else Color.Transparent),
        )
    }

    if (keysDialog) {
        var kid by remember { mutableStateOf(if (Prefs.apiId != 0) Prefs.apiId.toString() else "") }
        var khash by remember { mutableStateOf(Prefs.apiHash) }
        val ok = (kid.toIntOrNull() ?: 0) != 0 && khash.length >= 16
        AlertDialog(
            onDismissRequest = { keysDialog = false },
            icon = { Icon(Icons.Rounded.Key, null) },
            title = { Text("Custom API keys") },
            text = {
                Column {
                    Text("From my.telegram.org → API development tools. Applied on next sign-in.", fontSize = 13.sp, color = Muted)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = kid, onValueChange = { kid = it.filter(Char::isDigit) }, label = { Text("api_id") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = fieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = khash, onValueChange = { khash = it.trim() }, label = { Text("api_hash") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = fieldColors(),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    Tg.setCustomKeys(kid.toIntOrNull() ?: 0, khash)
                    customOn = true; keysSaved = true; keysDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (customOn) TextButton(onClick = {
                        Tg.clearCustomKeys()
                        customOn = false; keysSaved = true; keysDialog = false
                    }) { Text("Remove", color = Danger) }
                    TextButton(onClick = { keysDialog = false }) { Text("Cancel") }
                }
            },
        )
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            icon = { Icon(Icons.AutoMirrored.Rounded.Logout, null) },
            title = { Text("Log out?") },
            text = { Text("This removes your Telegram session and the download list from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    BrowseStore.clear()
                    scope.launch { runCatching { Tg.logout() } }
                }) { Text("Log out", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NavOption(i: Int, title: String, opt: Opt, vararg labels: String) =
    Entry(i, 5, title, below = {
        Segments(labels.map { it to null }, opt.v, { opt.v = it }, Modifier.padding(top = 8.dp), fill = true)
    })

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemePicker() = SummaryCard {
    Text("Theme: ${Palettes.getOrElse(themeOpt.v) { Palettes[0] }.name}", fontWeight = FontWeight.SemiBold)
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Palettes.forEachIndexed { i, x ->
            androidx.compose.foundation.Canvas(
                Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = x.name) { themeOpt.v = i },
            ) {
                val half = size / 2f
                drawRect(x.p)
                drawRect(x.s, androidx.compose.ui.geometry.Offset(0f, half.height), half)
                drawRect(x.t, androidx.compose.ui.geometry.Offset(half.width, half.height), half)
                if (i == themeOpt.v) drawCircle(androidx.compose.ui.graphics.Color.White, size.minDimension / 6)
            }
        }
    }
}
