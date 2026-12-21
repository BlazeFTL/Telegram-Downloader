package com.blazeftl.tgdownloader

import android.content.ContentValues
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Moves a finished TDLib file into public Downloads/TG Downloader. */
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

    private fun copyFast(src: File, out: FileOutputStream) {
        FileInputStream(src).use { fin ->
            val inc = fin.channel
            val size = inc.size()
            val oc = out.channel
            var pos = 0L
            while (pos < size) {
                val n = inc.transferTo(pos, size - pos, oc)
                if (n <= 0L) break
                pos += n
            }
            if (pos < size) {
                inc.position(pos)
                val buf = ByteArray(1 shl 20)
                while (true) {
                    val r = fin.read(buf)
                    if (r < 0) break
                    out.write(buf, 0, r)
                }
            }
        }
    }

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    fun defaultDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "TG Downloader")

    /** Folder chosen in Settings, or Download/TG Downloader. */
    fun targetDir(): File = Prefs.downloadDir.takeIf { it.isNotBlank() }?.let { File(it) } ?: defaultDir()

    fun isDefaultDir(): Boolean = Prefs.downloadDir.isBlank()

    fun displayPath(): String {
        val p = targetDir().absolutePath
        val root = Environment.getExternalStorageDirectory().absolutePath
        return if (p == root) "Internal storage"
        else if (p.startsWith("$root/")) "Internal storage/" + p.removePrefix("$root/")
        else p
    }

    /** Without all-files access MediaStore only accepts folders under Download/. */
    private fun mediaStorePath(): String {
        val root = Environment.getExternalStorageDirectory().absolutePath
        val p = targetDir().absolutePath
        if (p.startsWith("$root/")) {
            val rel = p.removePrefix("$root/")
            if (rel == "Download" || rel.startsWith("Download/")) return rel
        }
        return "Download/TG Downloader"
    }

    fun delete(saved: String) {
        runCatching {
            if (saved.startsWith("content://")) Tg.app.contentResolver.delete(Uri.parse(saved), null, null)
            else if (File(saved).delete()) MediaScannerConnection.scanFile(Tg.app, arrayOf(saved), null, null)
        }
    }

    fun save(src: File, name: String, mime: String): Result {
        require(src.exists()) { "Downloaded file is missing" }
        val safe = sanitize(name)
        if (hasAllFilesAccess()) {
            val dir = targetDir()
            dir.mkdirs()
            if (!dir.isDirectory) error("Cannot create folder ${dir.absolutePath}")
            val dst = unique(dir, safe)
            val moved = src.renameTo(dst)
            if (!moved) {
                FileOutputStream(dst).use { copyFast(src, it) }
                src.delete()
            }
            MediaScannerConnection.scanFile(Tg.app, arrayOf(dst.path), arrayOf(mime), null)
            return Result(dst.absolutePath, true)
        }
        val resolver = Tg.app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safe)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, mediaStorePath())
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore insert failed")
        try {
            val pfd = resolver.openFileDescriptor(uri, "w") ?: error("Cannot open output stream")
            pfd.use { p -> FileOutputStream(p.fileDescriptor).use { copyFast(src, it) } }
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
