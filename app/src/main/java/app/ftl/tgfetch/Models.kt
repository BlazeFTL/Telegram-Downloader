package app.ftl.tgfetch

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

class ChatItem(val id: Long, val title: String, val kind: ChatKind, val mini: ByteArray?)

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
) {
    val key: String get() = "$chatId:$messageId"
}

class Page(val items: List<Media>, val next: Long)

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

fun TdApi.Message.toMedia(): Media? {
    if (selfDestructType != null) return null
    fun build(
        file: TdApi.File, name: String?, kind: Kind, mime: String?,
        mini: TdApi.Minithumbnail?, cap: TdApi.FormattedText?,
    ): Media {
        val nm = name?.takeIf { it.isNotBlank() }
            ?: "${kind.label.lowercase(Locale.ROOT)}_${id}${extFor(kind, mime)}"
        val size = if (file.size > 0) file.size else file.expectedSize
        return Media(chatId, id, file.id, nm, size, kind, mimeOf(nm, mime), date, mini?.data, cap?.text ?: "")
    }
    return when (val c = content) {
        is TdApi.MessageDocument -> c.document.let {
            build(it.document, it.fileName, Kind.DOC, it.mimeType, it.minithumbnail, c.caption)
        }
        is TdApi.MessageVideo -> c.video.let {
            build(it.video, it.fileName, Kind.VIDEO, it.mimeType, it.minithumbnail, c.caption)
        }
        is TdApi.MessageAudio -> c.audio.let {
            val title = listOf(it.performer, it.title).filter { s -> s.isNotBlank() }.joinToString(" - ")
            build(it.audio, it.fileName.ifBlank { title }, Kind.AUDIO, it.mimeType, null, c.caption)
        }
        is TdApi.MessageAnimation -> c.animation.let {
            build(it.animation, it.fileName, Kind.ANIM, it.mimeType, it.minithumbnail, c.caption)
        }
        is TdApi.MessageVoiceNote -> c.voiceNote.let {
            build(it.voice, null, Kind.VOICE, it.mimeType, null, c.caption)
        }
        is TdApi.MessageVideoNote -> c.videoNote.let {
            build(it.video, null, Kind.VIDEO, "video/mp4", it.minithumbnail, null)
        }
        is TdApi.MessagePhoto -> {
            val best = c.photo.sizes.maxByOrNull { s -> s.width * s.height }
            if (best == null) null
            else build(best.photo, null, Kind.PHOTO, "image/jpeg", c.photo.minithumbnail, c.caption)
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
