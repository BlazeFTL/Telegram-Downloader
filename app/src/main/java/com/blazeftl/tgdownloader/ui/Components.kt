@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.blazeftl.tgdownloader.ui

import androidx.compose.foundation.clickable
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.blazeftl.tgdownloader.ChatItem
import com.blazeftl.tgdownloader.ChatKind
import com.blazeftl.tgdownloader.DlJob
import com.blazeftl.tgdownloader.Downloads
import com.blazeftl.tgdownloader.Kind
import com.blazeftl.tgdownloader.Media
import com.blazeftl.tgdownloader.Stats
import com.blazeftl.tgdownloader.Status
import com.blazeftl.tgdownloader.fmtBytes
import com.blazeftl.tgdownloader.fmtDate
import com.blazeftl.tgdownloader.fmtEta
import com.blazeftl.tgdownloader.fmtSpeed
import com.blazeftl.tgdownloader.speedParts
import java.io.File
import java.util.Locale

// ------------------------------------------------------------------ Files

class Look(val icon: ImageVector, val bg: Color, val fg: Color)

private val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "xz", "zst", "001", "002", "003")
private val apkExt = setOf("apk", "apks", "apkm", "xapk")
private val videoExt = setOf("mp4", "mkv", "webm", "avi", "mov")

fun lookOf(kind: Kind, name: String): Look {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val pink = Color(0xFFFFDCE8)
    val onPink = Color(0xFF8E2455)
    return when {
        ext in archiveExt -> Look(Icons.Rounded.FolderZip, Color(0xFFFFEABD), Color(0xFF805000))
        ext == "pdf" -> Look(Icons.Rounded.PictureAsPdf, DangerSoft, Danger)
        ext in apkExt -> Look(Icons.Rounded.Android, Color(0xFFDCF3DD), Color(0xFF1B6B2A))
        kind == Kind.VIDEO || ext in videoExt -> Look(Icons.Rounded.Movie, Lavender, Primary)
        kind == Kind.ANIM -> Look(Icons.Rounded.Gif, Lavender, Primary)
        kind == Kind.AUDIO -> Look(Icons.Rounded.Headphones, pink, onPink)
        kind == Kind.VOICE -> Look(Icons.Rounded.Mic, pink, onPink)
        kind == Kind.PHOTO -> Look(Icons.Rounded.Image, Color(0xFFD6ECFF), Color(0xFF0F5784))
        else -> Look(Icons.Rounded.Description, TrackBg, Muted)
    }
}

private fun fileUri(ctx: Context, s: String): Uri =
    if (s.startsWith("content://")) Uri.parse(s)
    else FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(s))

fun openSaved(ctx: Context, uriStr: String, mime: String) {
    runCatching {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(fileUri(ctx, uriStr), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }.onFailure { Toast.makeText(ctx, "No app found to open this file", Toast.LENGTH_SHORT).show() }
}

fun shareSaved(ctx: Context, uriStr: String, mime: String) {
    runCatching {
        val i = Intent(Intent.ACTION_SEND).setType(mime)
            .putExtra(Intent.EXTRA_STREAM, fileUri(ctx, uriStr))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Share file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(ctx, "Could not share this file", Toast.LENGTH_SHORT).show() }
}

// ------------------------------------------------------------------ Basics

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = CardBg,
    unfocusedContainerColor = CardBg,
)

@Composable
fun AppBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        },
        actions = actions,
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg, scrolledContainerColor = Bg),
    )
}

/** Large scrolling page header. Bleeds to the screen edges and under the status bar. */
@Composable
fun PageHeader(icon: ImageVector, title: String, subtitle: String, onBack: (() -> Unit)? = null) {
    val shape = MaterialShapes.Clover4Leaf.toShape()
    Box(
        Modifier
            .layout { measurable, c ->
                val side = 16.dp.roundToPx()
                val w = c.maxWidth + side * 2
                val p = measurable.measure(c.copy(minWidth = w, maxWidth = w))
                layout(c.maxWidth, p.height) { p.place(-side, 0) }
            }
            .clipToBounds()
            .background(Brush.verticalGradient(listOf(Lavender.copy(alpha = 0.6f), Bg))),
    ) {
        Box(Modifier.align(Alignment.TopEnd).offset(56.dp, (-36).dp).size(220.dp).clip(shape).background(Lavender.copy(alpha = 0.6f)))
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp)) {
            Box(Modifier.offset(x = (-12).dp).size(48.dp)) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            }
            Box(Modifier.size(68.dp).clip(shape).background(Lavender), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(30.dp), tint = Primary)
            }
            Spacer(Modifier.height(18.dp))
            Text(title, style = MaterialTheme.typography.displaySmall, color = Ink)
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = Muted)
        }
    }
}

@Composable
fun SectionHeader(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** One row of a segmented list group. */
@Composable
fun Entry(
    index: Int,
    count: Int,
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    supporting: String? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
) {
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val colors = ListItemDefaults.segmentedColors(containerColor = CardBg)
    val lead: (@Composable () -> Unit)? = when {
        leading != null -> leading
        icon != null -> {
            {
                Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.let { listOf(it.primary, it.secondary, it.tertiary)[index % 3] }), Alignment.Center) {
                    Icon(icon, null, tint = Color.White)
                }
            }
        }
        else -> null
    }
    val sub: (@Composable () -> Unit)? = if (supporting == null && below == null) null else {
        {
            Column {
                if (supporting != null) Text(supporting)
                below?.invoke()
            }
        }
    }
    val head: @Composable () -> Unit = {
        Text(title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (onClick != null) SegmentedListItem(
        onClick = onClick, shapes = shapes, modifier = modifier, leadingContent = lead, trailingContent = trailing,
        supportingContent = sub, verticalAlignment = Alignment.CenterVertically, colors = colors, content = head,
    ) else SegmentedListItem(
        shapes = shapes, modifier = modifier, leadingContent = lead, trailingContent = trailing,
        supportingContent = sub, verticalAlignment = Alignment.CenterVertically, colors = colors, content = head,
    )
}

@Composable
fun Chevron() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)

@Composable
fun SummaryCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = Lavender, contentColor = Ink) {
        Column(Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Lavender, MaterialTheme.colorScheme.tertiaryContainer))).padding(20.dp), content = content)
    }
}

@Composable
fun Pill(text: String, icon: ImageVector, color: Color = CardBg) {
    Surface(shape = CircleShape, color = color) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(16.dp), tint = Primary)
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = Ink, maxLines = 1)
        }
    }
}

@Composable
fun ShapeIcon(icon: ImageVector, size: Dp, bg: Color = Lavender, fg: Color = Primary) {
    Box(
        Modifier.size(size).clip(MaterialShapes.Cookie9Sided.toShape()).background(bg),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(size * 0.45f), tint = fg) }
}

@Composable
fun EmptyState(icon: ImageVector, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ShapeIcon(icon, 88.dp)
        Spacer(Modifier.height(12.dp))
        Text(text, color = Muted)
    }
}

@Composable
fun BigButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    Button(
        onClick = onClick, shapes = ButtonDefaults.shapes(), enabled = enabled && !busy,
        modifier = modifier.fillMaxWidth().height(56.dp),
    ) {
        if (busy) LoadingIndicator(Modifier.size(24.dp)) else Icon(icon, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

/** Connected toggle button group. */
@Composable
fun Segments(
    options: List<Pair<String, ImageVector?>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    val row = if (fill) modifier.fillMaxWidth() else modifier.horizontalScroll(rememberScrollState())
    Row(row, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, (label, icon) ->
            val cell = if (fill) Modifier.weight(1f) else Modifier
            ToggleButton(
                checked = i == selected,
                onCheckedChange = { onSelect(i) },
                modifier = cell.semantics { role = Role.RadioButton },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(containerColor = CardBg),
                contentPadding = PaddingValues(horizontal = if (fill) 4.dp else 16.dp),
            ) {
                if (icon != null) {
                    Icon(icon, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(label, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun Thumb(
    mini: ByteArray?,
    fileId: Int,
    look: Look,
    size: Dp = 52.dp,
    shape: Shape = RoundedCornerShape(16.dp),
    play: Boolean = false,
) {
    val bmp = remember(mini) {
        mini?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    val px = with(LocalDensity.current) { size.roundToPx() }
    val real by rememberRemoteImage(fileId, px)
    Box(Modifier.size(size).clip(shape).background(look.bg), contentAlignment = Alignment.Center) {
        val img = real ?: bmp
        if (img != null) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (play) Icon(Icons.Rounded.PlayArrow, null, tint = Color.White)
        } else Icon(look.icon, null, tint = look.fg)
    }
}

/** Round profile picture with an initial as fallback. */
@Composable
fun Avatar(fileId: Int, name: String, size: Dp) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val real by rememberRemoteImage(fileId, px)
    Box(Modifier.size(size).clip(CircleShape).background(Primary), contentAlignment = Alignment.Center) {
        val img = real
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(
            name.trim().take(1).uppercase().ifBlank { "?" },
            color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.42f).sp,
        )
    }
}

// ------------------------------------------------------------------ Progress

/** Wavy bar. A null progress means indeterminate; the wave is flat when not running. */
@Composable
fun WavyBar(progress: Float?, running: Boolean, modifier: Modifier = Modifier) {
    val m = modifier.fillMaxWidth()
    if (progress == null) {
        LinearWavyProgressIndicator(modifier = m)
    } else {
        val p by animateFloatAsState(progress, WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "progress")
        LinearWavyProgressIndicator(progress = { p }, modifier = m, amplitude = { if (running) 1f else 0f })
    }
}

fun jobLine(j: DlJob): String = when (j.status) {
    Status.DOWNLOADING -> "${(j.progress * 100).toInt()}% · ${fmtBytes(j.downloaded)} of ${fmtBytes(j.size)} · ${fmtSpeed(j.speed)}"
    Status.QUEUED -> "Queued · ${fmtBytes(j.size)}"
    Status.PAUSED -> "Paused · ${fmtBytes(j.downloaded)} of ${fmtBytes(j.size)}"
    Status.SAVING -> "Saving to Downloads…"
    Status.DONE -> "Saved · ${fmtBytes(j.size)}"
    Status.FAILED -> j.error ?: "Failed"
}

@Composable
fun JobProgress(j: DlJob) {
    Column {
        if (j.status == Status.DOWNLOADING || j.status == Status.PAUSED || j.status == Status.SAVING) {
            val progress: Float? = when {
                j.status == Status.SAVING -> null
                j.size > 0 -> j.progress
                j.status == Status.DOWNLOADING -> null
                else -> 0f
            }
            WavyBar(progress, j.status == Status.DOWNLOADING, Modifier.padding(vertical = 4.dp))
        }
        Text(
            jobLine(j), maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (j.status == Status.FAILED) Danger else Color.Unspecified,
        )
    }
}

@Composable
fun ActionButton(
    j: DlJob?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
) {
    val st = j?.status
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        if (st == Status.SAVING) {
            LoadingIndicator(Modifier.size(44.dp))
        } else {
            var ring = false
            if (j != null && (st == Status.DOWNLOADING || st == Status.PAUSED) && j.size > 0) {
                ring = true
                val value = j.progress
                CircularWavyProgressIndicator(
                    progress = { value }, modifier = Modifier.size(52.dp),
                    amplitude = { if (st == Status.DOWNLOADING) 1f else 0f },
                )
            }
            val failed = st == Status.FAILED
            FilledTonalIconButton(
                onClick = {
                    when (st) {
                        null -> onStart()
                        Status.QUEUED, Status.DOWNLOADING -> onPause()
                        Status.PAUSED, Status.FAILED -> onResume()
                        Status.DONE -> onOpen()
                        Status.SAVING -> {}
                    }
                },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(if (ring) 38.dp else 44.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (failed) DangerSoft else Lavender,
                    contentColor = if (failed) Danger else Primary,
                ),
            ) {
                val (icon, label) = when (st) {
                    null -> Icons.Rounded.Download to "Download"
                    Status.QUEUED -> Icons.Rounded.HourglassTop to "Queued"
                    Status.DOWNLOADING -> Icons.Rounded.Pause to "Pause"
                    Status.PAUSED -> Icons.Rounded.PlayArrow to "Resume"
                    Status.FAILED -> Icons.Rounded.Refresh to "Retry"
                    else -> Icons.AutoMirrored.Rounded.OpenInNew to "Open"
                }
                Icon(icon, label, Modifier.size(if (ring) 20.dp else 24.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ Rows

@Composable
fun MediaRow(
    index: Int,
    count: Int,
    m: Media,
    job: DlJob?,
    selected: Boolean,
    selectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier,
        onLongClick = onLongClick,
        colors = ListItemDefaults.segmentedColors(containerColor = CardBg),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Thumb(m.mini, m.thumbId, lookOf(m.kind, m.name), play = m.kind == Kind.VIDEO) },
        trailingContent = {
            if (selectMode) Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (selected) Primary else Muted,
            ) else ActionButton(job, onStart, onPause, onResume, onOpen)
        },
        supportingContent = {
            if (job != null && job.status != Status.DONE) JobProgress(job)
            else Text("${m.kind.label} · ${if (m.size > 0) fmtBytes(m.size) else "?"} · ${fmtDate(m.date)}", maxLines = 1)
        },
        content = { Text(m.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
fun JobRow(
    index: Int,
    count: Int,
    j: DlJob,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectMode: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onDetails: () -> Unit,
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val open: () -> Unit = { j.savedUri?.let { openSaved(ctx, it, j.mime) } }
    SegmentedListItem(
        selected = selected,
        onClick = {
            when {
                selectMode -> onToggleSelect?.invoke()
                j.status == Status.DONE -> open()
                else -> onDetails()
            }
        },
        onLongClick = onToggleSelect,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier,
        colors = ListItemDefaults.segmentedColors(containerColor = CardBg),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Thumb(j.mini, j.thumbId, lookOf(j.kind, j.name), play = j.kind == Kind.VIDEO) },
        trailingContent = {
            if (selectMode) Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (selected) Primary else Muted,
            ) else if (j.status == Status.DONE) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Open") }, onClick = { menu = false; open() },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        onClick = { menu = false; j.savedUri?.let { shareSaved(ctx, it, j.mime) } },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) },
                    )
                    DropdownMenuItem(
                        text = { Text("Details") }, onClick = { menu = false; onDetails() },
                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove from list") }, onClick = { menu = false; Downloads.cancel(j.key) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                    )
                }
            } else ActionButton(j, {}, { Downloads.pause(j.key) }, { Downloads.resume(j.key) }, open)
        },
        supportingContent = { JobProgress(j) },
        content = { Text(j.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
fun ChatRow(index: Int, count: Int, c: ChatItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (icon, label) = when (c.kind) {
        ChatKind.CHANNEL -> Icons.Rounded.Campaign to "Channel"
        ChatKind.GROUP -> Icons.Rounded.Groups to "Group"
        ChatKind.USER -> Icons.Rounded.Person to "Chat"
    }
    Entry(
        index, count, c.title.ifBlank { "Chat" }, modifier, supporting = label, onClick = onClick,
        leading = { Thumb(c.mini, c.photoId, Look(icon, Lavender, Primary), 44.dp, CircleShape) },
        trailing = { Chevron() },
    )
}

// ------------------------------------------------------------------ Summary

@Composable
fun Hero(s: Stats, conn: String) {
    val (num, unit) = speedParts(s.speed)
    SummaryCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Speed, null, tint = Primary)
            Spacer(Modifier.width(8.dp))
            Text("Live speed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Pill(
                conn, when (conn) {
                    "Connected" -> Icons.Rounded.CheckCircle
                    "Waiting for network" -> Icons.Rounded.WifiOff
                    else -> Icons.Rounded.Sync
                }
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(if (s.speed == 0L) "0" else num, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(
                if (s.speed == 0L) "MB/s" else unit, fontSize = 18.sp, color = Primary,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 9.dp),
            )
        }
        WavyBar(s.progress, s.speed > 0)
        Spacer(Modifier.height(8.dp))
        Row {
            Text(
                if (s.total > 0) "${fmtBytes(s.done)} of ${fmtBytes(s.total)}" else "Nothing in queue",
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            )
            if (s.eta >= 0 && s.remaining > 0) Text("${fmtEta(s.eta)} left", color = Muted)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("${s.active} active", Icons.Rounded.Downloading)
            Pill("${s.queued} queued", Icons.Rounded.Schedule)
            Pill("${s.saving} saving", Icons.Rounded.Save)
        }
    }
}

// ------------------------------------------------------------------ Details sheet

@Composable
private fun QuickAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(
            onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(64.dp, 48.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Lavender, contentColor = Primary),
        ) { Icon(icon, null) }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun InfoRows(rows: List<Triple<ImageVector, String, String>>) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = CardBg) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            rows.forEachIndexed { i, (icon, label, value) ->
                if (i > 0) HorizontalDivider(color = TrackBg)
                Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, Modifier.size(20.dp), tint = Muted)
                    Spacer(Modifier.width(12.dp))
                    Text(label, color = Muted, modifier = Modifier.weight(1f))
                    Text(value, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun JobSheet(key: String, onDismiss: () -> Unit) {
    val jobs by Downloads.jobs.collectAsState()
    val ctx = LocalContext.current
    val j = jobs.firstOrNull { it.key == key }
    if (j == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Bg,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumb(j.mini, j.thumbId, lookOf(j.kind, j.name))
                Spacer(Modifier.width(12.dp))
                Text(j.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                when (j.status) {
                    Status.DOWNLOADING, Status.QUEUED -> QuickAction("Pause", Icons.Rounded.Pause) { Downloads.pause(j.key) }
                    Status.PAUSED -> QuickAction("Resume", Icons.Rounded.PlayArrow) { Downloads.resume(j.key) }
                    Status.FAILED -> QuickAction("Retry", Icons.Rounded.Refresh) { Downloads.resume(j.key) }
                    Status.DONE -> {
                        QuickAction("Open", Icons.AutoMirrored.Rounded.OpenInNew) { j.savedUri?.let { openSaved(ctx, it, j.mime) } }
                        QuickAction("Share", Icons.Rounded.Share) { j.savedUri?.let { shareSaved(ctx, it, j.mime) } }
                    }
                    Status.SAVING -> {}
                }
                if (j.status != Status.SAVING) QuickAction("Remove", Icons.Rounded.Delete) { Downloads.cancel(j.key); onDismiss() }
            }
            SummaryCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${if (j.status == Status.DONE) 100 else (j.progress * 100).toInt()}%",
                        fontSize = 40.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    )
                    Text(
                        j.status.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() },
                        color = if (j.status == Status.FAILED) Danger else Primary, fontWeight = FontWeight.SemiBold,
                    )
                }
                WavyBar(if (j.status == Status.DONE) 1f else j.progress, j.status == Status.DOWNLOADING)
                Spacer(Modifier.height(8.dp))
                Text(j.error ?: "${fmtBytes(if (j.status == Status.DONE) j.size else j.downloaded)} of ${fmtBytes(j.size)}", fontWeight = FontWeight.SemiBold)
            }
            InfoRows(
                listOf(
                    Triple(Icons.Rounded.Speed, "Download speed", fmtSpeed(j.speed)),
                    Triple(Icons.Rounded.Schedule, "Time left", if (j.speed > 0) fmtEta((j.size - j.downloaded) / j.speed) else "--"),
                    Triple(Icons.Rounded.SdStorage, "Size", fmtBytes(j.size)),
                    Triple(Icons.Rounded.Category, "Type", j.kind.label),
                    Triple(Icons.Rounded.Event, "Added", fmtDate((j.addedAt / 1000).toInt())),
                )
            )
        }
    }
}

val LocalBarPad = androidx.compose.runtime.compositionLocalOf { 0.dp }

@Composable
fun Tile(title: String, sub: String, icon: ImageVector, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(modifier.height(156.dp).clip(RoundedCornerShape(32.dp)).clickable(onClick = onClick), shape = RoundedCornerShape(32.dp), color = bg, contentColor = fg) {
        Box {
            Box(Modifier.align(Alignment.BottomEnd).offset(30.dp, 30.dp).size(112.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(fg.copy(alpha = 0.12f)))
            Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                ShapeIcon(icon, 48.dp, fg.copy(alpha = 0.16f), fg)
                Column {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
        }
    }
}
