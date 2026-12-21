package com.blazeftl.tgdownloader.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.blazeftl.tgdownloader.Tg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Loads thumbnails and avatars through TDLib, decodes them downsampled and keeps them in memory. */
object ImageLoader {
    private const val RETRY_MS = 30_000L

    private val mem = object : LruCache<Int, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }
    private val failed = ConcurrentHashMap<Int, Long>()
    private val gate = Semaphore(6)

    fun peek(id: Int): Bitmap? = if (id == 0) null else mem.get(id)

    fun clear() {
        mem.evictAll()
        failed.clear()
    }

    suspend fun load(id: Int, maxPx: Int): Bitmap? {
        if (id == 0) return null
        mem.get(id)?.let { return it }
        val t = failed[id]
        if (t != null && System.currentTimeMillis() - t < RETRY_MS) return null
        return gate.withPermit {
            val cached = mem.get(id)
            if (cached != null) {
                cached
            } else {
                val bmp = try {
                    val path = Tg.fetchFile(id)
                    if (path == null) null else withContext(Dispatchers.IO) { decode(path, maxPx) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (bmp != null) {
                    mem.put(id, bmp)
                    failed.remove(id)
                } else {
                    failed[id] = System.currentTimeMillis()
                }
                bmp
            }
        }
    }

    private fun decode(path: String, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, opts)
    }
}

/** Real image for a TDLib file id, null until loaded (or when there is none). */
@Composable
fun rememberRemoteImage(fileId: Int, maxPx: Int): State<ImageBitmap?> {
    val state = remember(fileId) { mutableStateOf(ImageLoader.peek(fileId)?.asImageBitmap()) }
    LaunchedEffect(fileId) {
        if (fileId != 0 && state.value == null) {
            state.value = ImageLoader.load(fileId, maxPx)?.asImageBitmap()
        }
    }
    return state
}
