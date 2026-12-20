@file:OptIn(ExperimentalMaterial3Api::class)

package app.ftl.tgfetch.ui

import androidx.activity.ComponentActivity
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
import app.ftl.tgfetch.Status
import app.ftl.tgfetch.Tg
import app.ftl.tgfetch.extractLinks
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

sealed interface LinkRes {
    data class Ok(val m: Media) : LinkRes
    data class Err(val url: String, val msg: String) : LinkRes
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
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(greeting, color = Muted, fontSize = 14.sp)
                Text(me?.firstName?.ifBlank { null } ?: "Welcome", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink)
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

    LaunchedEffect(chatId, state.filter, state.query) {
        if (state.loadedKey != null && state.loadedKey != state.currentKey) delay(350)
        state.ensure()
    }
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= state.items.size - 6
        }
    }
    LaunchedEffect(nearEnd, state.items.size, state.loadedKey, state.error) {
        if (nearEnd && state.loadedKey != null) scope.launch { state.loadMore() }
    }

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query, onValueChange = { state.query = it },
            placeholder = { Text("Search in this chat") }, singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = RoundedCornerShape(50), colors = fieldColors(),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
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
        Box(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (selectMode) 96.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.items, key = { it.key }) { m ->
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
fun SettingsScreen() {
    val me by Tg.me.collectAsState()
    val ctx = LocalContext.current
    val activity = ctx as ComponentActivity
    val scope = rememberCoroutineScope()
    var allFiles by remember { mutableStateOf(Saver.hasAllFilesAccess()) }
    var parallel by remember { mutableIntStateOf(Prefs.maxParallel) }
    var confirm by remember { mutableStateOf(false) }
    var keysDialog by remember { mutableStateOf(false) }
    var keysSaved by remember { mutableStateOf(false) }
    var customOn by remember { mutableStateOf(Tg.usingCustomKeys) }

    DisposableEffect(activity) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) allFiles = Saver.hasAllFilesAccess()
        }
        activity.lifecycle.addObserver(obs)
        onDispose { activity.lifecycle.removeObserver(obs) }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.padding(horizontal = 4.dp)) }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Text("Account", fontSize = 13.sp, color = Muted, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                val u = me
                Text(
                    listOfNotNull(u?.firstName, u?.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Telegram user" },
                    fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink,
                )
                if (!u?.phoneNumber.isNullOrBlank()) Text("+${u?.phoneNumber}", color = Muted, fontSize = 14.sp)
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
            Panel(Modifier.fillMaxWidth()) {
                Text("Parallel downloads", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Ink)
                Text("How many files download at once. Each file already uses several connections inside TDLib.", fontSize = 13.sp, color = Muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..5).forEach { n ->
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
                Text("Downloads/Telegram Downloader", color = Green, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (allFiles) "All-files access is on: finished files are moved instantly, no copy."
                    else "Without all-files access, finished files are copied to Downloads (slow for multi-GB files). Turn it on for instant save.",
                    fontSize = 13.sp, color = Muted,
                )
                if (!allFiles) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                            runCatching { ctx.startActivity(i) }
                                .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
                        },
                        shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = Green),
                    ) { Text("Allow all-files access") }
                }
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
            Text("Telegram Downloader ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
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
