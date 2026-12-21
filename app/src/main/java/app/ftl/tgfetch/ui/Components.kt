@file:OptIn(ExperimentalFoundationApi::class)

package app.ftl.tgfetch.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.ftl.tgfetch.ChatItem
import app.ftl.tgfetch.ChatKind
import app.ftl.tgfetch.DlJob
import app.ftl.tgfetch.Kind
import app.ftl.tgfetch.Media
import app.ftl.tgfetch.Stats
import app.ftl.tgfetch.Status
import app.ftl.tgfetch.fmtBytes
import app.ftl.tgfetch.fmtDate
import app.ftl.tgfetch.fmtEta
import app.ftl.tgfetch.fmtSpeed
import app.ftl.tgfetch.speedParts
import java.io.File

fun kindIcon(k: Kind): ImageVector = when (k) {
    Kind.VIDEO, Kind.ANIM -> Icons.Rounded.Movie
    Kind.AUDIO, Kind.VOICE -> Icons.Rounded.MusicNote
    Kind.PHOTO -> Icons.Rounded.Image
    Kind.DOC -> Icons.Rounded.InsertDriveFile
}

fun openSaved(ctx: Context, uriStr: String, mime: String) {
    runCatching {
        val uri = if (uriStr.startsWith("content://")) Uri.parse(uriStr)
        else FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(uriStr))
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }.onFailure { Toast.makeText(ctx, "No app found to open this file", Toast.LENGTH_SHORT).show() }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Green,
    unfocusedBorderColor = Line,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    cursorColor = Green,
)

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    pad: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        color = color,
        border = if (color == Color.White) BorderStroke(1.dp, Line) else null,
    ) { Column(Modifier.padding(pad), content = content) }
}

@Composable
fun Pills(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .padding(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Green else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Color.White else Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun Thumb(mini: ByteArray?, icon: ImageVector, size: Dp = 52.dp, round: Boolean = false, fileId: Int = 0) {
    val bmp = remember(mini) {
        mini?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    val px = with(LocalDensity.current) { size.roundToPx() }
    val real by rememberRemoteImage(fileId, px)
    Box(
        Modifier
            .size(size)
            .clip(if (round) CircleShape else RoundedCornerShape(16.dp))
            .background(Tint),
        contentAlignment = Alignment.Center,
    ) {
        val img = real ?: bmp
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(icon, null, tint = Green)
    }
}

/** Round profile picture with an initial as fallback. */
@Composable
fun Avatar(fileId: Int, name: String, size: Dp) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val real by rememberRemoteImage(fileId, px)
    Box(
        Modifier.size(size).clip(CircleShape).background(Green),
        contentAlignment = Alignment.Center,
    ) {
        val img = real
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(
            name.trim().take(1).uppercase().ifBlank { "?" },
            color = Lime, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.42f).sp,
        )
    }
}

class NavTab(val label: String, val icon: ImageVector, val badge: Int = 0)

/** Floating pill bar: selected tab gets a tinted rounded highlight. */
@Composable
fun FloatingNavBar(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit) {
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
            shape = RoundedCornerShape(34.dp), color = Color.White,
            shadowElevation = 12.dp, border = BorderStroke(1.dp, Line),
        ) {
            Row(
                Modifier.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { i, t ->
                    val on = i == selected
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(26.dp))
                            .background(if (on) LimeSoft else Color.Transparent)
                            .clickable { onSelect(i) }
                            .padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BadgedBox(badge = { if (t.badge > 0) Badge { Text("${t.badge}") } }) {
                            Icon(t.icon, t.label, tint = if (on) Green else Muted, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            t.label, fontSize = 11.sp, maxLines = 1, softWrap = false,
                            color = if (on) Green else Muted,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActionButton(
    j: DlJob?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
    size: Dp = 44.dp,
) {
    val st = j?.status
    val bg = when (st) {
        null -> Lime
        Status.DONE -> Green
        Status.FAILED -> DangerSoft
        else -> Tint
    }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .clickable {
                when (st) {
                    null -> onStart()
                    Status.QUEUED, Status.DOWNLOADING -> onPause()
                    Status.PAUSED, Status.FAILED -> onResume()
                    Status.DONE -> onOpen()
                    Status.SAVING -> {}
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when (st) {
            null -> Icon(Icons.Rounded.Download, "Download", tint = Green)
            Status.QUEUED -> Icon(Icons.Rounded.HourglassTop, "Queued", tint = Muted)
            Status.DOWNLOADING, Status.PAUSED -> if (j != null) {
                if (j.size > 0) CircularProgressIndicator(
                    progress = { j.progress }, modifier = Modifier.size(size), color = Green,
                    trackColor = Line, strokeWidth = 3.dp,
                ) else if (st == Status.DOWNLOADING) CircularProgressIndicator(
                    modifier = Modifier.size(size), color = Green, strokeWidth = 3.dp,
                )
                Icon(
                    if (st == Status.DOWNLOADING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    null, tint = Green, modifier = Modifier.size(20.dp),
                )
            } else Unit
            Status.SAVING -> CircularProgressIndicator(modifier = Modifier.size(size - 14.dp), color = Green, strokeWidth = 3.dp)
            Status.DONE -> Icon(Icons.Rounded.Check, "Open", tint = Color.White)
            Status.FAILED -> Icon(Icons.Rounded.Refresh, "Retry", tint = Danger)
        }
    }
}

@Composable
fun MediaRow(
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
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (selected) LimeSoft else Color.White,
        border = BorderStroke(1.dp, if (selected) Green else Line),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(m.mini, kindIcon(m.kind), fileId = m.thumbId)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Ink)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${m.kind.label} · ${if (m.size > 0) fmtBytes(m.size) else "?"} · ${fmtDate(m.date)}",
                    fontSize = 12.sp, color = Muted, maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (selectMode) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape)
                        .background(if (selected) Green else Tint),
                    contentAlignment = Alignment.Center,
                ) { if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            } else {
                ActionButton(job, onStart, onPause, onResume, onOpen)
            }
        }
    }
}

@Composable
fun JobRow(
    j: DlJob,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
) {
    Panel(Modifier.fillMaxWidth(), pad = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(j.mini, kindIcon(j.kind), 48.dp, fileId = j.thumbId)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Ink)
                Spacer(Modifier.height(2.dp))
                val line = when (j.status) {
                    Status.DOWNLOADING -> "${fmtBytes(j.downloaded)} / ${fmtBytes(j.size)} · ${fmtSpeed(j.speed)}"
                    Status.QUEUED -> "Queued · ${fmtBytes(j.size)}"
                    Status.PAUSED -> "Paused · ${(j.progress * 100).toInt()}% of ${fmtBytes(j.size)}"
                    Status.SAVING -> "Saving to Downloads…"
                    Status.DONE -> "Saved · ${fmtBytes(j.size)}"
                    Status.FAILED -> j.error ?: "Failed"
                }
                Text(line, fontSize = 12.sp, color = if (j.status == Status.FAILED) Danger else Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(6.dp))
            ActionButton(j, {}, onPause, onResume, onOpen)
            if (j.status != Status.SAVING) {
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.size(34.dp).clip(CircleShape).clickable { onCancel() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Close, "Remove", tint = Muted, modifier = Modifier.size(18.dp)) }
            }
        }
        if (j.status == Status.DOWNLOADING || j.status == Status.PAUSED) {
            Spacer(Modifier.height(10.dp))
            if (j.size > 0) LinearProgressIndicator(
                progress = { j.progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = Green, trackColor = Tint,
            ) else LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = Green, trackColor = Tint,
            )
        }
    }
}

@Composable
fun Hero(s: Stats, conn: String, modifier: Modifier = Modifier) {
    val (num, unit) = speedParts(s.speed)
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(30.dp), color = GreenDark) {
        Column(Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("LIVE SPEED", color = Color.White.copy(alpha = .6f), fontSize = 12.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (conn == "Connected") Lime else Amber))
                Spacer(Modifier.width(6.dp))
                Text(conn, color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (s.speed == 0L) "0" else num, color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(6.dp))
                Text(if (s.speed == 0L) "MB/s" else unit, color = Lime, fontSize = 18.sp, modifier = Modifier.padding(bottom = 10.dp))
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { s.progress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = Lime, trackColor = Color.White.copy(alpha = .15f),
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                HeroStat("ACTIVE", "${s.active}")
                HeroStat("QUEUE", "${s.queued}")
                HeroStat("LEFT", if (s.remaining > 0) fmtBytes(s.remaining) else "--")
                HeroStat("ETA", fmtEta(s.eta))
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String) {
    Column {
        Text(label, color = Color.White.copy(alpha = .55f), fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ChatRow(c: ChatItem, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp), color = Color.White, border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable { onClick() },
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(c.mini, when (c.kind) {
                ChatKind.CHANNEL -> Icons.Rounded.Campaign
                ChatKind.GROUP -> Icons.Rounded.Groups
                ChatKind.USER -> Icons.Rounded.Person
            }, 46.dp, round = true, fileId = c.photoId)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title.ifBlank { "Chat" }, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink)
                Text(
                    when (c.kind) { ChatKind.CHANNEL -> "Channel"; ChatKind.GROUP -> "Group"; ChatKind.USER -> "Chat" },
                    fontSize = 12.sp, color = Muted,
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun Empty(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 14.sp)
    }
}
