package com.blazeftl.tgdownloader

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.PowerManager
import android.provider.DocumentsContract
import com.blazeftl.tgdownloader.ui.ImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Sizes and cleaning of cache, temporary files and the download folder. */
object Storage {
    fun tdFiles(): File = File(Tg.app.getExternalFilesDir(null) ?: Tg.app.filesDir, "td_files")

    private fun tempDir(): File = File(tdFiles(), "temp")

    fun size(f: File): Long {
        if (!f.exists()) return 0L
        if (f.isFile) return f.length()
        var t = 0L
        f.listFiles()?.forEach { t += size(it) }
        return t
    }

    /** Thumbnails, avatars and other cached media (everything except partial downloads). */
    fun cacheBytes(): Long {
        var t = 0L
        tdFiles().listFiles()?.forEach { if (it.name != "temp") t += size(it) }
        t += size(Tg.app.cacheDir)
        Tg.app.externalCacheDir?.let { t += size(it) }
        return t
    }

    /** Partial downloads and TDLib scratch files. */
    fun tempBytes(): Long = size(tempDir())

    fun folderBytes(): Long = size(Saver.targetDir())

    private fun clearChildren(dir: File?) {
        dir?.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Returns a message to show, or null when nothing needs saying. */
    suspend fun cleanCache(): String = withContext(Dispatchers.IO) {
        if (Downloads.isSaving()) return@withContext "Wait for the running downloads to finish first."
        val before = cacheBytes()
        runCatching { Tg.optimizeStorage() }
        tdFiles().listFiles()?.forEach { if (it.name != "temp") it.deleteRecursively() }
        clearChildren(Tg.app.cacheDir)
        clearChildren(Tg.app.externalCacheDir)
        ImageLoader.clear()
        "Cache cleaned. Freed ${fmtBytes((before - cacheBytes()).coerceAtLeast(0))}."
    }

    suspend fun cleanTemp(): String = withContext(Dispatchers.IO) {
        if (Downloads.hasUnfinished()) {
            return@withContext "Finish or remove unfinished downloads first. Their partial data lives in temporary files."
        }
        val before = tempBytes()
        clearChildren(tempDir())
        "Temporary files cleaned. Freed ${fmtBytes((before - tempBytes()).coerceAtLeast(0))}."
    }

    /** Content tree URI from the folder picker -> real path (needs all-files access to write). */
    fun treeUriToPath(uri: Uri): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val parts = docId.split(":", limit = 2)
        val vol = parts[0]
        val rel = parts.getOrElse(1) { "" }
        val base = if (vol.equals("primary", ignoreCase = true)) Environment.getExternalStorageDirectory().absolutePath
        else if (vol.isNotBlank()) "/storage/$vol" else return null
        return if (rel.isEmpty()) base else "$base/$rel"
    }

    fun batteryExempt(c: Context): Boolean =
        c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) ?: false
}
