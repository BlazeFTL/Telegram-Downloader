package com.blazeftl.tgdownloader

import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

enum class Status { QUEUED, DOWNLOADING, PAUSED, SAVING, DONE, FAILED }

data class DlJob(
    val key: String,
    val chatId: Long,
    val messageId: Long,
    val name: String,
    val size: Long,
    val kind: Kind,
    val mime: String,
    val status: Status = Status.QUEUED,
    val fileId: Int = 0,
    val downloaded: Long = 0,
    val speed: Long = 0,
    val error: String? = null,
    val savedUri: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val lastProgressAt: Long = 0,
    val mini: ByteArray? = null,
    val thumbId: Int = 0,
) {
    val progress: Float get() = if (size > 0) (downloaded.toFloat() / size).coerceIn(0f, 1f) else 0f
}

data class Stats(
    val speed: Long = 0,
    val active: Int = 0,
    val queued: Int = 0,
    val saving: Int = 0,
    val remaining: Long = 0,
    val total: Long = 0,
    val done: Long = 0,
) {
    val busy: Boolean get() = active + queued + saving > 0
    val eta: Long get() = if (speed > 0) remaining / speed else -1
    val progress: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/**
 * Queue + engine. Every mutation runs on one single thread dispatcher.
 * Downloads are plain TDLib downloadFile calls (TDLib itself pipelines parts over several
 * connections); we add a queue, pause/resume, stall watchdog, reconnect re-send and saving.
 */
object Downloads {
    private const val TAG = "TgDownloaderDL"
    private const val STALL_MS = 15_000L

    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "dl-engine") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val jobs = MutableStateFlow<List<DlJob>>(emptyList())
    val stats: StateFlow<Stats> = jobs.map { computeStats(it) }.stateIn(uiScope, SharingStarted.Eagerly, Stats())

    private val byFile = HashMap<Int, String>()
    private val lastSample = HashMap<String, Long>()
    private val lastEmit = HashMap<String, Long>()
    private var lastTick = System.nanoTime()
    private lateinit var app: Context

    fun init(c: Context) {
        app = c.applicationContext
        restore()
        scope.launch {
            while (true) {
                delay(1000)
                tick()
            }
        }
    }

    // ---- public API (any thread) ---------------------------------------

    fun enqueue(m: Media) = scope.launch {
        val ex = find(m.key)
        if (ex != null && ex.status in setOf(Status.QUEUED, Status.DOWNLOADING, Status.PAUSED, Status.SAVING)) return@launch
        val job = DlJob(
            key = m.key, chatId = m.chatId, messageId = m.messageId, name = m.name, size = m.size,
            kind = m.kind, mime = m.mime, fileId = m.fileId, mini = m.mini, thumbId = m.thumbId,
        )
        jobs.value = listOf(job) + jobs.value.filter { it.key != m.key }
        save()
        ensureService()
        pump()
    }

    fun enqueueAll(list: List<Media>) = list.forEach { enqueue(it) }

    /** True while any download is queued, running, paused, saving or failed (partial data may exist). */
    fun hasUnfinished(): Boolean = jobs.value.any { it.status != Status.DONE }

    fun isSaving(): Boolean = jobs.value.any { it.status == Status.SAVING || it.status == Status.DOWNLOADING }

    fun pause(key: String) = scope.launch {
        val j = find(key) ?: return@launch
        if (j.status != Status.DOWNLOADING && j.status != Status.QUEUED) return@launch
        if (j.fileId != 0) {
            runCatching { Tg.send(TdApi.CancelDownloadFile().apply { fileId = j.fileId; onlyIfPending = false }) }
            byFile.remove(j.fileId)
        }
        mutate(key) { it.copy(status = Status.PAUSED, speed = 0) }
        save()
        pump()
    }

    fun resume(key: String) = scope.launch {
        val j = find(key) ?: return@launch
        if (j.status != Status.PAUSED && j.status != Status.FAILED) return@launch
        mutate(key) { it.copy(status = Status.QUEUED, error = null) }
        save()
        ensureService()
        pump()
    }

    fun cancel(key: String) = removeMany(setOf(key), false)

    fun pauseMany(keys: Set<String>) = scope.launch {
        val hit = jobs.value.filter { it.key in keys && (it.status == Status.DOWNLOADING || it.status == Status.QUEUED) }
        if (hit.isEmpty()) return@launch
        val ids = hit.mapTo(HashSet()) { it.key }
        jobs.value = jobs.value.map { if (it.key in ids) it.copy(status = Status.PAUSED, speed = 0) else it }
        save()
        for (j in hit) if (j.fileId != 0) {
            byFile.remove(j.fileId)
            runCatching { Tg.send(TdApi.CancelDownloadFile().apply { fileId = j.fileId; onlyIfPending = false }) }
        }
        pump()
    }

    fun resumeMany(keys: Set<String>) = scope.launch {
        jobs.value = jobs.value.map {
            if (it.key in keys && (it.status == Status.PAUSED || it.status == Status.FAILED))
                it.copy(status = Status.QUEUED, error = null)
            else it
        }
        save()
        if (jobs.value.any { it.status == Status.QUEUED }) ensureService()
        pump()
    }

    fun removeMany(keys: Set<String>, deleteFiles: Boolean) = scope.launch {
        val hit = jobs.value.filter { it.key in keys && it.status != Status.SAVING }
        val ids = hit.mapTo(HashSet()) { it.key }
        jobs.value = jobs.value.filter { it.key !in ids }
        save()
        for (j in hit) {
            if (j.status == Status.DONE) {
                if (deleteFiles) j.savedUri?.let { Saver.delete(it) }
            } else {
                // fileId is not persisted, so look it up again for jobs restored after a restart
                val fid = if (j.fileId != 0) j.fileId
                else runCatching { Tg.fetchMedia(j.chatId, j.messageId)?.fileId }.getOrNull() ?: 0
                if (fid != 0) {
                    byFile.remove(fid)
                    runCatching { Tg.send(TdApi.CancelDownloadFile().apply { fileId = fid; onlyIfPending = false }) }
                    runCatching { Tg.send(TdApi.DeleteFile().apply { fileId = fid }) }
                }
            }
        }
        pump()
    }

    fun setMaxParallel(n: Int) {
        Prefs.maxParallel = n.coerceIn(1, 6)
        scope.launch { pump() }
    }

    // ---- TDLib callbacks ------------------------------------------------

    fun onFile(f: TdApi.File) {
        scope.launch { handleFile(f) }
    }

    fun onReady() {
        scope.launch {
            if (jobs.value.any { it.status == Status.QUEUED }) ensureService()
            pump()
        }
    }

    fun onReconnected() {
        scope.launch {
            for (j in jobs.value.filter { it.status == Status.DOWNLOADING && it.fileId != 0 }) {
                Log.i(TAG, "reconnect: re-send ${j.key}")
                runCatching { sendDownload(j.fileId) }
            }
        }
    }

    fun onLoggedOut() {
        Prefs.askedAllFiles = false
        scope.launch {
            byFile.clear()
            jobs.value = emptyList()
            save()
        }
    }

    // ---- engine ---------------------------------------------------------

    private fun find(key: String) = jobs.value.firstOrNull { it.key == key }

    private fun mutate(key: String, f: (DlJob) -> DlJob) {
        jobs.value = jobs.value.map { if (it.key == key) f(it) else it }
    }

    private fun pump() {
        if (Tg.auth.value != Auth.Ready) return
        var active = jobs.value.count { it.status == Status.DOWNLOADING }
        val limit = Prefs.maxParallel
        for (j in jobs.value.filter { it.status == Status.QUEUED }.sortedBy { it.addedAt }) {
            if (active >= limit) break
            active++
            mutate(j.key) { it.copy(status = Status.DOWNLOADING, lastProgressAt = System.currentTimeMillis(), error = null) }
            lastSample.remove(j.key)
            scope.launch { begin(j.key) }
        }
    }

    private suspend fun begin(key: String) {
        val j = find(key) ?: return
        try {
            val fid = if (j.fileId != 0) j.fileId
            else (Tg.fetchMedia(j.chatId, j.messageId) ?: throw TdError(404, "File is no longer available")).fileId
            val f = Tg.send(TdApi.GetFile().apply { fileId = fid })
            if (find(key)?.status != Status.DOWNLOADING) return
            byFile[f.id] = key
            mutate(key) { it.copy(fileId = f.id, size = if (f.size > 0) f.size else it.size) }
            if (f.local.isDownloadingCompleted && File(f.local.path).exists()) {
                finish(key, f)
                return
            }
            sendDownload(f.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(key, e.message ?: "Download failed")
        }
    }

    private suspend fun sendDownload(fileId: Int) {
        Tg.send(TdApi.DownloadFile().apply {
            this.fileId = fileId
            // 30, so avatars and thumbnails (priority 32) never wait behind a big file
            priority = 30
            offset = 0
            limit = 0
            synchronous = false
        })
    }

    private fun handleFile(f: TdApi.File) {
        val key = byFile[f.id] ?: return
        val j = find(key) ?: return
        if (j.status != Status.DOWNLOADING) return
        if (f.local.isDownloadingCompleted) {
            scope.launch { finish(key, f) }
            return
        }
        val d = f.local.downloadedSize
        val now = System.currentTimeMillis()
        if (d != j.downloaded && now - (lastEmit[key] ?: 0L) >= 200) {
            lastEmit[key] = now
            mutate(key) { it.copy(downloaded = d, lastProgressAt = now) }
        } else if (d > j.downloaded) {
            // keep progress timestamp fresh for the watchdog even when UI emit is throttled
            mutate(key) { it.copy(lastProgressAt = now) }
        }
    }

    private suspend fun finish(key: String, f: TdApi.File) {
        val j = find(key) ?: return
        if (j.status == Status.SAVING || j.status == Status.DONE) return
        byFile.remove(f.id)
        mutate(key) { it.copy(status = Status.SAVING, downloaded = if (f.size > 0) f.size else it.downloaded, speed = 0) }
        pump()
        try {
            val res = withContext(Dispatchers.IO) { Saver.save(File(f.local.path), j.name, j.mime) }
            mutate(key) { it.copy(status = Status.DONE, savedUri = res.uri, speed = 0) }
            runCatching { Tg.send(TdApi.DeleteFile().apply { fileId = f.id }) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(key, "Save failed: ${e.message}")
        }
        save()
        pump()
    }

    private fun fail(key: String, msg: String) {
        Log.w(TAG, "fail $key: $msg")
        mutate(key) { it.copy(status = Status.FAILED, error = msg, speed = 0) }
        save()
        pump()
    }

    private suspend fun tick() {
        val nowNs = System.nanoTime()
        val dtMs = ((nowNs - lastTick) / 1_000_000L).coerceAtLeast(1)
        lastTick = nowNs
        val now = System.currentTimeMillis()
        val resend = ArrayList<Int>()
        jobs.value = jobs.value.map { j ->
            if (j.status == Status.DOWNLOADING) {
                val prev = lastSample[j.key] ?: j.downloaded
                lastSample[j.key] = j.downloaded
                val inst = ((j.downloaded - prev) * 1000 / dtMs).coerceAtLeast(0)
                val sp = if (j.speed == 0L) inst else (j.speed + inst) / 2
                var last = j.lastProgressAt
                if (j.fileId != 0 && Tg.connectionReady && now - last > STALL_MS) {
                    Log.i(TAG, "stalled ${j.key}, re-sending DownloadFile")
                    resend.add(j.fileId)
                    last = now
                }
                j.copy(speed = sp, lastProgressAt = last)
            } else if (j.speed != 0L) j.copy(speed = 0) else j
        }
        for (id in resend) runCatching { sendDownload(id) }
    }

    private fun computeStats(list: List<DlJob>): Stats {
        var speed = 0L; var a = 0; var q = 0; var s = 0; var rem = 0L; var tot = 0L; var done = 0L
        for (j in list) {
            when (j.status) {
                Status.DOWNLOADING -> { a++; speed += j.speed }
                Status.QUEUED -> q++
                Status.SAVING -> s++
                else -> {}
            }
            if (j.status == Status.DOWNLOADING || j.status == Status.QUEUED || j.status == Status.SAVING) {
                tot += j.size
                done += j.downloaded
                rem += (j.size - j.downloaded).coerceAtLeast(0)
            }
        }
        return Stats(speed, a, q, s, rem, tot, done)
    }

    private fun ensureService() {
        runCatching {
            ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        }.onFailure { Log.w(TAG, "cannot start service: ${it.message}") }
    }

    // ---- persistence ----------------------------------------------------

    private fun save() {
        val arr = JSONArray()
        for (j in jobs.value.take(300)) {
            arr.put(JSONObject().apply {
                put("key", j.key); put("chatId", j.chatId); put("messageId", j.messageId)
                put("name", j.name); put("size", j.size); put("kind", j.kind.name); put("mime", j.mime)
                put("status", j.status.name); put("downloaded", j.downloaded)
                put("error", j.error ?: ""); put("uri", j.savedUri ?: ""); put("addedAt", j.addedAt)
                put("mini", j.mini?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: "")
                put("thumb", j.thumbId)
            })
        }
        Prefs.jobs = arr.toString()
    }

    private fun restore() {
        val list = ArrayList<DlJob>()
        runCatching {
            val arr = JSONArray(Prefs.jobs)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                var st = Status.valueOf(o.getString("status"))
                if (st == Status.DOWNLOADING || st == Status.SAVING) st = Status.QUEUED
                list.add(
                    DlJob(
                        key = o.getString("key"), chatId = o.getLong("chatId"), messageId = o.getLong("messageId"),
                        name = o.getString("name"), size = o.getLong("size"), kind = Kind.valueOf(o.getString("kind")),
                        mime = o.getString("mime"), status = st, downloaded = o.optLong("downloaded"),
                        error = o.optString("error").ifBlank { null }, savedUri = o.optString("uri").ifBlank { null },
                        addedAt = o.optLong("addedAt"),
                        mini = o.optString("mini").takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.NO_WRAP) },
                        thumbId = o.optInt("thumb", 0),
                    )
                )
            }
        }
        jobs.value = list
    }
}
