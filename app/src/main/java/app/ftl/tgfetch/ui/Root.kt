package app.ftl.tgfetch.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.material3.AlertDialog
import app.ftl.tgfetch.Saver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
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
            Auth.NeedCredentials -> KeysSetupScreen()
            Auth.Phone -> PhoneScreen()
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
private fun AuthColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo()
        Spacer(Modifier.height(24.dp))
        Panel(Modifier.fillMaxWidth(), pad = 22.dp, content = content)
    }
}

@Composable
private fun InfoBanner(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LimeSoft).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ChatBubbleOutline, null, tint = Green)
        Spacer(Modifier.width(12.dp))
        Text(text, color = Green, fontSize = 14.sp)
    }
}

@Composable
fun AuthScreen(a: Auth) {
    val scope = rememberCoroutineScope()
    var text by remember(a) { mutableStateOf("") }
    var busy by remember(a) { mutableStateOf(false) }
    var err by remember(a) { mutableStateOf<String?>(null) }
    var show by remember(a) { mutableStateOf(false) }
    val isPw = a is Auth.Password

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

    AuthColumn {
        if (a is Auth.Code) {
            Text("Enter the code", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(10.dp))
            InfoBanner("We sent a code to ${a.phone}. Open Telegram on your other device to see it.")
        } else if (a is Auth.Password) {
            Text("Two-step verification", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(10.dp))
            InfoBanner(if (a.hint.isBlank()) "Your account has an extra password. Enter it to finish signing in." else "Password hint: ${a.hint}")
        }
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it }, label = { Text(if (isPw) "Password" else "Verification code") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = if (isPw) KeyboardType.Password else KeyboardType.Number),
            visualTransformation = if (isPw && !show) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = if (isPw) {
                { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, tint = Muted) } }
            } else null,
        )
        err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 13.sp) }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { go() }, enabled = !busy && text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Green),
        ) { Text(if (busy) "Please wait…" else "Continue", fontWeight = FontWeight.SemiBold) }
        if (a is Auth.Code) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { Tg.changeNumber() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Wrong number?", color = Green)
            }
        }
    }
}

@Composable
fun KeysSetupScreen() {
    var id by remember { mutableStateOf("") }
    var hash by remember { mutableStateOf("") }
    val ok = (id.toIntOrNull() ?: 0) != 0 && hash.trim().length >= 16
    AuthColumn {
        Text("One-time setup", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(14.dp))
        InfoBanner("Telegram needs an api_id and api_hash for this app. Create them at my.telegram.org → API development tools. Stored only on this device.")
        Spacer(Modifier.height(18.dp))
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
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { Tg.saveKeys(id.toInt(), hash.trim()) }, enabled = ok,
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Green),
        ) { Text("Save and continue", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(10.dp))
        Text(
            "Add TG_API_ID and TG_API_HASH as repo secrets to skip this step in future builds.",
            fontSize = 13.sp, color = Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun PhoneScreen() {
    val ctx = LocalContext.current
    var country by remember { mutableStateOf(Countries.byIso(Tg.lastIso) ?: Countries.detect(ctx)) }
    var number by remember { mutableStateOf(Tg.lastNumber) }
    var pick by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val err by Tg.loginError.collectAsState()
    val errSeq by Tg.loginErrorSeq.collectAsState()
    LaunchedEffect(errSeq) { busy = false }

    val canGo = !busy && number.length >= 4

    fun go() {
        if (!canGo) return
        busy = true
        Tg.lastIso = country.iso
        Tg.lastNumber = number
        Tg.beginLogin("+" + country.dial + number)
    }

    AuthColumn {
        Text("Log in with Telegram", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(14.dp))
        InfoBanner("You will get a verification code in Telegram.")
        Spacer(Modifier.height(18.dp))
        Text("Telegram phone number", fontSize = 13.sp, color = Muted, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.height(56.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, Line, RoundedCornerShape(18.dp))
                    .clickable { pick = true }.padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(country.flag, fontSize = 20.sp)
                Spacer(Modifier.width(6.dp))
                Text("+${country.dial}", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Icon(Icons.Rounded.ArrowDropDown, null, tint = Muted)
            }
            Spacer(Modifier.width(10.dp))
            OutlinedTextField(
                value = number,
                onValueChange = { v ->
                    val raw = v.trim()
                    val d = raw.filter(Char::isDigit)
                    if (raw.startsWith("+")) {
                        val m = Countries.matchDial(d)
                        if (m != null) { country = m; number = d.substring(m.dial.length) } else number = d
                    } else number = d
                },
                placeholder = { Text("Phone number") }, singleLine = true,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { go() }),
            )
        }
        err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 13.sp) }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { go() }, enabled = canGo,
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Green),
        ) { Text(if (busy) "Please wait…" else "Continue", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(10.dp))
        Text(
            "Keep Telegram open to receive the code.", fontSize = 13.sp, color = Muted,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        )
    }

    if (pick) CountryPickerDialog(country, { country = it; pick = false }, { pick = false })
}

@Composable
fun MainScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var browseMode by rememberSaveable { mutableIntStateOf(0) }
    var openChat by remember { mutableStateOf<ChatItem?>(null) }
    val stats by Downloads.stats.collectAsState()
    val ctx = LocalContext.current
    var askFiles by remember {
        mutableStateOf(Build.VERSION.SDK_INT >= 30 && !Saver.hasAllFilesAccess() && !Prefs.askedAllFiles)
    }

    val tabs = listOf(
        NavTab("Home", Icons.Rounded.Home),
        NavTab("Browse", Icons.Rounded.FolderOpen),
        NavTab("Downloads", Icons.Rounded.Download, stats.active + stats.queued),
        NavTab("Settings", Icons.Rounded.Settings),
    )

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = { FloatingNavBar(tabs, tab) { tab = it } },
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

    if (askFiles) {
        AlertDialog(
            onDismissRequest = { Prefs.askedAllFiles = true; askFiles = false },
            containerColor = Color.White,
            title = { Text("Allow all-files access") },
            text = {
                Text(
                    "Finished downloads are moved straight into your folder with no copy. " +
                        "Without this, multi-GB files are copied again after downloading, and a custom save folder is not possible.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Prefs.askedAllFiles = true
                    askFiles = false
                    val i = Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    runCatching { ctx.startActivity(i) }
                        .onFailure { runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
                }) { Text("Allow", color = Green) }
            },
            dismissButton = {
                TextButton(onClick = { Prefs.askedAllFiles = true; askFiles = false }) { Text("Not now", color = Muted) }
            },
        )
    }
}
