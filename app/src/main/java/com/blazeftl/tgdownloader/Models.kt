package com.blazeftl.tgdownloader

import android.webkit.MimeTypeMap
import org.drinkless.tdlib.TdApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Kind(val label: String) {
    VIDEO("Video"), AUDIO("Audio"), PHOTO("Photo"), DOC("File"), VOICE("Voice"), ANIM("GIF")
}

enum class Filter(val label: String) {
    DOCS("Files"), VIDEO("Videos"), AUDIO("Audio"), PHOTO("Photos")
}

enum class ChatKind { CHANNEL, GROUP, USER }

class ChatItem(val id: Long, val title: String, val kind: ChatKind, val mini: ByteArray?, val photoId: Int = 0)

class Media(
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val name: String,
    val size: Long,
    val kind: Kind,
    val mime: String,
    val date: Int,
    val mini: ByteArray?,
    val caption: String,
    val thumbId: Int = 0,
) {
    val key: String get() = "$chatId:$messageId"
}

class Page(val items: List<Media>, val next: Long)

/** New media message or deleted messages in a chat, pushed by TDLib updates. */
class MediaEvent(val chatId: Long, val media: Media?, val deleted: List<Long>)

enum class SortMode(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    NAME_AZ("Name A-Z"),
    NAME_ZA("Name Z-A"),
    SIZE_DESC("Largest first"),
    SIZE_ASC("Smallest first");

    fun sort(list: List<Media>): List<Media> = when (this) {
        NEWEST -> list.sortedWith(compareByDescending<Media> { it.date }.thenByDescending { it.messageId })
        OLDEST -> list.sortedWith(compareBy<Media> { it.date }.thenBy { it.messageId })
        NAME_AZ -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        NAME_ZA -> list.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name })
        SIZE_DESC -> list.sortedByDescending { it.size }
        SIZE_ASC -> list.sortedBy { it.size }
    }

    companion object {
        fun parse(s: String): SortMode = values().firstOrNull { it.name == s } ?: NEWEST
    }
}

private fun extFor(kind: Kind, mime: String?): String {
    val fromMime = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
    if (!fromMime.isNullOrBlank()) return ".$fromMime"
    return when (kind) {
        Kind.VIDEO, Kind.ANIM -> ".mp4"
        Kind.AUDIO -> ".mp3"
        Kind.PHOTO -> ".jpg"
        Kind.VOICE -> ".ogg"
        Kind.DOC -> ""
    }
}

fun mimeOf(name: String, mime: String?): String {
    if (!mime.isNullOrBlank()) return mime
    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
}

/** Works with old (selfDestructTime) and new (selfDestructType) TDLib APIs. */
fun TdApi.Message.isSelfDestructing(): Boolean = runCatching {
    val c = javaClass
    val nf = runCatching { c.getField("selfDestructType").get(this) }.getOrNull()
    if (nf != null) return@runCatching true
    val tf = runCatching { c.getField("selfDestructTime").getInt(this) }.getOrDefault(0)
    tf > 0
}.getOrDefault(false)

private fun thumbOf(t: TdApi.Thumbnail?): Int {
    if (t == null) return 0
    val f = t.format
    val ok = f is TdApi.ThumbnailFormatJpeg || f is TdApi.ThumbnailFormatPng ||
        f is TdApi.ThumbnailFormatWebp || f is TdApi.ThumbnailFormatGif
    return if (ok) t.file.id else 0
}

private fun photoThumb(sizes: Array<TdApi.PhotoSize>): Int {
    val sorted = sizes.sortedBy { maxOf(it.width, it.height) }
    val pick = sorted.firstOrNull { maxOf(it.width, it.height) >= 160 } ?: sorted.lastOrNull()
    return pick?.photo?.id ?: 0
}

fun TdApi.Message.toMedia(): Media? {
    if (isSelfDestructing()) return null
    fun build(
        file: TdApi.File, name: String?, kind: Kind, mime: String?,
        mini: TdApi.Minithumbnail?, cap: TdApi.FormattedText?, thumb: Int,
    ): Media {
        val nm = name?.takeIf { it.isNotBlank() }
            ?: "${kind.label.lowercase(Locale.ROOT)}_${id}${extFor(kind, mime)}"
        val size = if (file.size > 0) file.size else file.expectedSize
        return Media(chatId, id, file.id, nm, size, kind, mimeOf(nm, mime), date, mini?.data, cap?.text ?: "", thumb)
    }
    return when (val c = content) {
        is TdApi.MessageDocument -> c.document.let {
            build(it.document, it.fileName, Kind.DOC, it.mimeType, it.minithumbnail, c.caption, thumbOf(it.thumbnail))
        }
        is TdApi.MessageVideo -> c.video.let {
            build(it.video, it.fileName, Kind.VIDEO, it.mimeType, it.minithumbnail, c.caption, thumbOf(it.thumbnail))
        }
        is TdApi.MessageAudio -> c.audio.let {
            val title = listOf(it.performer, it.title).filter { s -> s.isNotBlank() }.joinToString(" - ")
            build(it.audio, it.fileName.ifBlank { title }, Kind.AUDIO, it.mimeType, null, c.caption, thumbOf(it.albumCoverThumbnail))
        }
        is TdApi.MessageAnimation -> c.animation.let {
            build(it.animation, it.fileName, Kind.ANIM, it.mimeType, it.minithumbnail, c.caption, thumbOf(it.thumbnail))
        }
        is TdApi.MessageVoiceNote -> c.voiceNote.let {
            build(it.voice, null, Kind.VOICE, it.mimeType, null, c.caption, 0)
        }
        is TdApi.MessageVideoNote -> c.videoNote.let {
            build(it.video, null, Kind.VIDEO, "video/mp4", it.minithumbnail, null, thumbOf(it.thumbnail))
        }
        is TdApi.MessagePhoto -> {
            val best = c.photo.sizes.maxByOrNull { s -> s.width * s.height }
            if (best == null) null
            else build(best.photo, null, Kind.PHOTO, "image/jpeg", c.photo.minithumbnail, c.caption, photoThumb(c.photo.sizes))
        }
        else -> null
    }
}

private val linkRe = Regex("""(?:https?://)?(?:t\.me|telegram\.me|telegram\.dog)/[^\s<>"']+|tg://[^\s<>"']+""", RegexOption.IGNORE_CASE)

fun extractLinks(text: String): List<String> =
    linkRe.findAll(text).map { m ->
        val u = m.value.trimEnd('.', ',', ')', ']')
        if (u.startsWith("http", true) || u.startsWith("tg://", true)) u else "https://$u"
    }.distinct().toList()

fun fmtBytes(b: Long): String {
    if (b < 1024) return "$b B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = b.toDouble()
    var i = -1
    do {
        v /= 1024.0
        i++
    } while (v >= 1024.0 && i < units.lastIndex)
    return String.format(Locale.US, if (v >= 100) "%.0f %s" else "%.1f %s", v, units[i])
}

fun speedParts(bps: Long): Pair<String, String> {
    val s = fmtBytes(bps)
    val sp = s.indexOf(' ')
    return s.substring(0, sp) to s.substring(sp + 1) + "/s"
}

fun fmtSpeed(bps: Long): String = fmtBytes(bps) + "/s"

fun fmtEta(sec: Long): String = when {
    sec < 0 -> "--"
    sec < 60 -> "${sec}s"
    sec < 3600 -> "${sec / 60}m ${sec % 60}s"
    else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
}

fun fmtDate(sec: Int): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(sec * 1000L))
