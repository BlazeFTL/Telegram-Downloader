package app.ftl.tgfetch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ftl.tgfetch.Auth
import app.ftl.tgfetch.ChatItem
import app.ftl.tgfetch.Downloads
import app.ftl.tgfetch.Prefs
import app.ftl.tgfetch.Tg
import kotlinx.coroutines.launch

@Composable
fun Root() {
    val auth by Tg.auth.collectAsState()
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Bg1, Bg2), endY = 1500f))
    ) {
        when (val a = auth) {
            Auth.Starting -> Splash("Starting…")
            Auth.NeedCredentials, Auth.Phone -> PhoneScreen(a)
            is Auth.Code, is Auth.Password -> AuthScreen(a)
            Auth.Ready -> MainScreen()
            is Auth.Unsupported -> Splash("Unsupported step: ${a.name}", spin = false)
        }
    }
}

@Composable
fun Splash(msg: String, spin: Boolean = true) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo()
        Spacer(Modifier.height(20.dp))
        if (spin) CircularProgressIndicator(color = Green, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        Spacer(Modifier.height(12.dp))
        Text(msg, color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
    }
}

@Composable
fun Logo() {
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(Green),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Download, null, tint = Lime, modifier = Modifier.size(38.dp)) }
}

@Composable
fun AuthScreen(a: Auth) {
    val scope = rememberCoroutineScope()
    var text by remember(a) { mutableStateOf("") }
    var busy by remember(a) { mutableStateOf(false) }
    var err by remember(a) { mutableStateOf<String?>(null) }

    val title: String
    val sub: String
    val label: String
    when (a) {
        is Auth.Password -> { title = "Two-step password"; sub = if (a.hint.isBlank()) "Your account has a cloud password." else "Hint: ${a.hint}"; label = "Password" }
        is Auth.Code -> { title = "Enter the code"; sub = "Telegram sent a login code to ${a.phone} (check your Telegram app)."; label = "Login code" }
        else -> { title = ""; sub = ""; label = "" }
    }

    fun go() {
        if (busy || text.isBlank()) return
        busy = true; err = null
        scope.launch {
            try {
                when (a) {
                    is Auth.Code -> Tg.submitCode(text.trim())
                    is Auth.Password -> Tg.submitPassword(text)
                    else -> {}
                }
            } catch (e: Exception) {
                err = e.message
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo()
        Spacer(Modifier.height(24.dp))
        Panel(Modifier.fillMaxWidth(), pad = 22.dp) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(sub, fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = text, onValueChange = { text = it }, label = { Text(label) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = if (a is Auth.Password) KeyboardType.Password else KeyboardType.Number),
                visualTransformation = if (a is Auth.Password) PasswordVisualTransformation() else VisualTransformation.None,
            )
            err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 13.sp) }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { go() }, enabled = !busy && text.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Green),
            ) { Text(if (busy) "Please wait…" else "Continue", fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
fun PhoneScreen(a: Auth) {
    val needKeys = a == Auth.NeedCredentials
    var phone by remember { mutableStateOf(Tg.lastPhone) }
    var id by remember { mutableStateOf(if (Prefs.apiId != 0) Prefs.apiId.toString() else "") }
    var hash by remember { mutableStateOf(Prefs.apiHash) }
    var showKeys by remember(needKeys) { mutableStateOf(needKeys || Tg.usingCustomKeys) }
    var busy by remember { mutableStateOf(false) }
    val err by Tg.loginError.collectAsState()
    LaunchedEffect(err) { if (err != null) busy = false }

    val keysOk = (id.toIntOrNull() ?: 0) != 0 && hash.length >= 16
    val keysEmpty = id.isBlank() && hash.isBlank()
    val canGo = !busy && phone.isNotBlank() && (if (needKeys) keysOk else (keysEmpty || keysOk))

    fun go() {
        if (!canGo) return
        busy = true
        Tg.beginLogin(phone.trim(), id.toIntOrNull() ?: 0, hash)
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo()
        Spacer(Modifier.height(24.dp))
        Panel(Modifier.fillMaxWidth(), pad = 22.dp) {
            Text("Sign in to Telegram", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text("Use your phone number with country code. Your session stays on this device only.", fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = phone, onValueChange = { phone = it }, label = { Text("Phone number (+8801…)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showKeys = !showKeys }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (needKeys) "API keys (required for this build)" else "Custom API keys (optional)",
                    color = Green, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                )
                Icon(if (showKeys) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Green)
            }
            if (showKeys) {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (needKeys) "This build has no built-in keys. Create yours at my.telegram.org → API development tools. Stored only on this device."
                    else "Leave empty to use the built-in keys. Create your own at my.telegram.org → API development tools.",
                    fontSize = 13.sp, color = Muted,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = id, onValueChange = { id = it.filter(Char::isDigit) }, label = { Text("api_id") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = hash, onValueChange = { hash = it.trim() }, label = { Text("api_hash") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                )
            }
            err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 13.sp) }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { go() }, enabled = canGo,
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Green),
            ) { Text(if (busy) "Please wait…" else "Continue", fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
fun MainScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var browseMode by rememberSaveable { mutableIntStateOf(0) }
    var openChat by remember { mutableStateOf<ChatItem?>(null) }
    val stats by Downloads.stats.collectAsState()

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            NavigationBar(containerColor = Color.White.copy(alpha = .94f), tonalElevation = 0.dp) {
                val colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Green, selectedTextColor = Green,
                    indicatorColor = Lime, unselectedIconColor = Muted, unselectedTextColor = Muted,
                )
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Rounded.Home, null) }, label = { Text("Home") }, colors = colors)
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Rounded.FolderOpen, null) }, label = { Text("Browse") }, colors = colors)
                NavigationBarItem(
                    tab == 2, { tab = 2 },
                    {
                        BadgedBox(badge = { if (stats.active + stats.queued > 0) Badge { Text("${stats.active + stats.queued}") } }) {
                            Icon(Icons.Rounded.Download, null)
                        }
                    },
                    label = { Text("Downloads") }, colors = colors,
                )
                NavigationBarItem(tab == 3, { tab = 3 }, { Icon(Icons.Rounded.Settings, null) }, label = { Text("Settings") }, colors = colors)
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(
                    goBrowse = { mode -> browseMode = mode; openChat = null; tab = 1 },
                    goDownloads = { tab = 2 },
                )
                1 -> BrowseScreen(browseMode, { browseMode = it }, openChat, { openChat = it })
                2 -> DownloadsScreen()
                else -> SettingsScreen()
            }
        }
    }
}
