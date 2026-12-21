@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.blazeftl.tgdownloader.ui

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazeftl.tgdownloader.Auth
import com.blazeftl.tgdownloader.ChatItem
import com.blazeftl.tgdownloader.Downloads
import com.blazeftl.tgdownloader.Prefs
import com.blazeftl.tgdownloader.Saver
import com.blazeftl.tgdownloader.Tg
import kotlinx.coroutines.launch

@Composable
fun Root() {
    val auth by Tg.auth.collectAsState()
    Surface(Modifier.fillMaxSize(), color = Bg) {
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
        if (spin) LoadingIndicator(Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(msg, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
    }
}

@Composable
fun Logo() = ShapeIcon(Icons.Rounded.Download, 96.dp, Primary, CardBg)

@Composable
private fun AuthColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo()
        Spacer(Modifier.height(24.dp))
        content()
    }
}

@Composable
private fun AuthTitle(text: String) =
    Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

@Composable
private fun InfoBanner(text: String, icon: ImageVector = Icons.Rounded.Info) {
    SummaryCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Primary)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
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
            AuthTitle("Enter the code")
            Spacer(Modifier.height(16.dp))
            InfoBanner("We sent a code to ${a.phone}. Open Telegram on your other device to see it.", Icons.Rounded.ChatBubble)
        } else if (a is Auth.Password) {
            AuthTitle("Two-step verification")
            Spacer(Modifier.height(16.dp))
            InfoBanner(
                if (a.hint.isBlank()) "Your account has an extra password. Enter it to finish signing in." else "Password hint: ${a.hint}",
                Icons.Rounded.Lock,
            )
        }
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it }, label = { Text(if (isPw) "Password" else "Verification code") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = fieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = if (isPw) KeyboardType.Password else KeyboardType.Number),
            visualTransformation = if (isPw && !show) PasswordVisualTransformation() else VisualTransformation.None,
            leadingIcon = { Icon(if (isPw) Icons.Rounded.Password else Icons.Rounded.Pin, null) },
            trailingIcon = if (isPw) {
                { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null) } }
            } else null,
        )
        err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 13.sp) }
        Spacer(Modifier.height(18.dp))
        BigButton("Continue", Icons.AutoMirrored.Rounded.ArrowForward, { go() }, enabled = text.isNotBlank(), busy = busy)
        if (a is Auth.Code) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { Tg.changeNumber() }) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Wrong number?")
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
        AuthTitle("One-time setup")
        Spacer(Modifier.height(16.dp))
        InfoBanner("Telegram needs an api_id and api_hash for this app. Create them at my.telegram.org → API development tools. Stored only on this device.", Icons.Rounded.Key)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = id, onValueChange = { id = it.filter(Char::isDigit) }, label = { Text("api_id") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = fieldColors(),
            leadingIcon = { Icon(Icons.Rounded.Tag, null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = hash, onValueChange = { hash = it.trim() }, label = { Text("api_hash") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = fieldColors(),
            leadingIcon = { Icon(Icons.Rounded.Key, null) },
        )
        Spacer(Modifier.height(18.dp))
        BigButton("Save and continue", Icons.Rounded.Check, { Tg.saveKeys(id.toInt(), hash.trim()) }, enabled = ok)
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
        AuthTitle("Log in with Telegram")
        Spacer(Modifier.height(16.dp))
        InfoBanner("You will get a verification code in Telegram.", Icons.Rounded.ChatBubble)
        Spacer(Modifier.height(18.dp))
        Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { pick = true }, color = CardBg, shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(country.flag, fontSize = 24.sp)
                Spacer(Modifier.width(12.dp))
                Text("${country.name} (+${country.dial})", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ExpandMore, "Choose country")
            }
        }
        Spacer(Modifier.height(10.dp))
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
            label = { Text("Phone number") }, singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Phone, null) },
            prefix = { Text("+${country.dial} ") },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = fieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { go() }),
        )
        err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Danger, fontSize = 13.sp) }
        Spacer(Modifier.height(18.dp))
        BigButton("Continue", Icons.AutoMirrored.Rounded.ArrowForward, { go() }, enabled = number.length >= 4, busy = busy)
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
        "Home" to Icons.Rounded.Home,
        "Browse" to Icons.Rounded.FolderOpen,
        "Downloads" to Icons.Rounded.Download,
        "Settings" to Icons.Rounded.Settings,
    )
    val badge = stats.active + stats.queued

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavDock(tabs, tab, badge) { tab = it }
        },
    ) { pad ->
        val float = navStyle.v != 0
        CompositionLocalProvider(LocalBarPad provides if (float) pad.calculateBottomPadding() else 0.dp) {
        Box(Modifier.padding(top = if (tab == 3) 0.dp else pad.calculateTopPadding(), bottom = if (float) 0.dp else pad.calculateBottomPadding()).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(
                    goBrowse = { mode -> browseMode = mode; openChat = null; tab = 1 },
                    goDownloads = { tab = 2 },
                    goSettings = { tab = 3 },
                )
                1 -> BrowseScreen(browseMode, { browseMode = it }, openChat, { openChat = it })
                2 -> DownloadsScreen()
                else -> SettingsScreen()
            }
        }
        }
    }

    if (askFiles) {
        AlertDialog(
            onDismissRequest = { Prefs.askedAllFiles = true; askFiles = false },
            icon = { Icon(Icons.Rounded.FolderOpen, null) },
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
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { Prefs.askedAllFiles = true; askFiles = false }) { Text("Not now") }
            },
        )
    }
}

@Composable
private fun NavDock(tabs: List<Pair<String, ImageVector>>, sel: Int, badge: Int, pick: (Int) -> Unit) {
    val float = navStyle.v != 0
    val labels = navLabels.v // 0 all, 1 active, 2 none
    val row = navStyle.v == 2 && labels == 1
    val block = navStyle.v == 2 && labels == 0
    val tall = navSize.v == 0
    val cs = MaterialTheme.colorScheme
    val color = if (navColor.v == 0) CardBg else cs.primaryContainer
    val outer = if (float) Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
    else Modifier.background(color).navigationBarsPadding()
    BoxWithConstraints(Modifier.fillMaxWidth().then(outer), contentAlignment = Alignment.Center) {
        // Never narrower than the widest layout needs.
        val width = maxOf(maxWidth * (1f - navWidth.v * 0.07f), minOf(maxWidth, 240.dp))
        Surface(
            Modifier.width(width),
            shape = RoundedCornerShape(if (float) 40.dp else 0.dp),
            color = if (float) color else Color.Transparent,
            contentColor = Ink,
            shadowElevation = if (float) 6.dp else 0.dp,
        ) {
            Row(Modifier.height(if (tall) 72.dp else 60.dp).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, (label, icon) ->
                    val on = i == sel
                    val fill = if (on) cs.primary else Color.Transparent
                    val fg = if (on) cs.onPrimary else Muted
                    // background(shape) without clip, so the badge is never cut.
                    val image: @Composable () -> Unit = {
                        BadgedBox(badge = { if (i == 2 && badge > 0) Badge { Text("$badge") } }) { Icon(icon, label, tint = fg) }
                    }
                    val text: @Composable (Modifier, androidx.compose.ui.graphics.Color) -> Unit = { m, c ->
                        Text(label, m, color = c, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, softWrap = false)
                    }
                    Box(
                        (if (row && on) Modifier else Modifier.weight(1f)).fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, indication = null) { pick(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            row -> Row(
                                Modifier.height(46.dp).background(fill, RoundedCornerShape(50)).padding(horizontal = if (on) 16.dp else 0.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                image()
                                if (on) Text(label, Modifier.padding(start = 6.dp), color = fg, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge)
                            }
                            block -> Column(
                                Modifier.fillMaxWidth().height(if (tall) 58.dp else 48.dp).background(fill, RoundedCornerShape(18.dp)),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                image()
                                text(Modifier, fg)
                            }
                            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(
                                    Modifier.size(56.dp, if (labels == 2) 40.dp else 30.dp).background(fill, RoundedCornerShape(50)),
                                    contentAlignment = Alignment.Center,
                                ) { image() }
                                // Hidden labels keep their space, so all icons stay level.
                                if (labels != 2) text(Modifier.alpha(if (labels == 0 || on) 1f else 0f), if (on) Ink else Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}
