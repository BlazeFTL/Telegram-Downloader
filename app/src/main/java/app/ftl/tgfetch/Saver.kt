package app.ftl.tgfetch

import android.content.ContentValues
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Moves a finished TDLib file into public Downloads/Telegram Downloader. */
object Saver {
    class Result(val uri: String, val moved: Boolean)

    private fun sanitize(n: String): String =
        n.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifBlank { "file" }.take(180)

    private fun unique(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var i = 1
        while (f.exists()) {
            f = File(dir, "$base ($i)$ext")
            i++
        }
        return f
    }

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    fun save(src: File, name: String, mime: String): Result {
        require(src.exists()) { "Downloaded file is missing" }
        val safe = sanitize(name)
        if (hasAllFilesAccess()) {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Telegram Downloader")
            dir.mkdirs()
            val dst = unique(dir, safe)
            val moved = src.renameTo(dst)
            if (!moved) {
                src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                src.delete()
            }
            MediaScannerConnection.scanFile(Tg.app, arrayOf(dst.path), arrayOf(mime), null)
            return Result(dst.absolutePath, true)
        }
        val resolver = Tg.app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safe)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/Telegram Downloader")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore insert failed")
        try {
            val out = resolver.openOutputStream(uri) ?: error("Cannot open output stream")
            out.use { o -> src.inputStream().use { i -> i.copyTo(o, 1 shl 20) } }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return Result(uri.toString(), false)
    }
}
