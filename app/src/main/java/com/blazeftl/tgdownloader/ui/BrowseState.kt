package com.blazeftl.tgdownloader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blazeftl.tgdownloader.Filter
import com.blazeftl.tgdownloader.Kind
import com.blazeftl.tgdownloader.Media
import com.blazeftl.tgdownloader.MediaEvent
import com.blazeftl.tgdownloader.Prefs
import com.blazeftl.tgdownloader.SortMode
import com.blazeftl.tgdownloader.Tg
import kotlinx.coroutines.CancellationException

class MediaListState(val chatId: Long) {
    var filter by mutableStateOf(Filter.DOCS)
    var query by mutableStateOf("")
    val items = mutableStateListOf<Media>()

    var loading by mutableStateOf(false)
        private set
    var end by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loadedKey by mutableStateOf<String?>(null)
        private set

    val currentKey: String get() = "${filter.name}|${query.trim()}"

    private var next = 0L
    private var gen = 0

    suspend fun ensure() {
        val k = currentKey
        if (k == loadedKey) return
        loadedKey = k
        gen++
        items.clear()
        next = 0L
        end = false
        error = null
        loading = false
        loadMore()
    }

    fun retry() {
        error = null
        end = false
    }

    suspend fun loadMore() {
        if (loading || end) return
        val g = gen
        loading = true
        try {
            var tries = 0
            while (tries < 5) {
                tries++
                val p = Tg.searchMedia(chatId, filter, query.trim(), next)
                if (g != gen) return
                val seen = items.mapTo(HashSet()) { it.key }
                items.addAll(p.items.filter { seen.add(it.key) })
                next = p.next
                if (next == 0L) {
                    end = true
                    break
                }
                if (p.items.isNotEmpty()) break
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (g == gen) {
                error = e.message ?: "Failed to load"
                end = true
            }
        } finally {
            if (g == gen) loading = false
        }
    }

    /** Fetches the newest page again and adds anything that is not in the list yet. */
    suspend fun refreshTop() {
        if (loadedKey == null) return
        val g = gen
        val p = Tg.searchMedia(chatId, filter, query.trim(), 0L)
        if (g != gen) return
        val have = items.mapTo(HashSet()) { it.key }
        val fresh = p.items.filter { it.key !in have }
        if (fresh.isNotEmpty()) items.addAll(0, fresh)
    }

    /** Live update from TDLib: a new file arrived or messages were deleted. */
    fun onEvent(e: MediaEvent) {
        if (e.chatId != chatId || loadedKey == null) return
        val m = e.media
        if (m != null && matches(m) && items.none { it.key == m.key }) items.add(0, m)
        if (e.deleted.isNotEmpty()) {
            val ids = e.deleted.toHashSet()
            items.removeAll { it.messageId in ids }
        }
    }

    private fun matches(m: Media): Boolean {
        val q = query.trim()
        if (q.isNotEmpty() && !m.name.contains(q, ignoreCase = true) && !m.caption.contains(q, ignoreCase = true)) return false
        return when (filter) {
            Filter.DOCS -> m.kind == Kind.DOC
            Filter.VIDEO -> m.kind == Kind.VIDEO
            Filter.AUDIO -> m.kind == Kind.AUDIO
            Filter.PHOTO -> m.kind == Kind.PHOTO
        }
    }
}

object BrowseStore {
    private val map = HashMap<Long, MediaListState>()
    fun get(chatId: Long): MediaListState = map.getOrPut(chatId) { MediaListState(chatId) }
    fun clear() = map.clear()

    private var sortState by mutableStateOf(SortMode.parse(Prefs.sortMode))

    /** One sort order for every chat, remembered between launches. */
    var sort: SortMode
        get() = sortState
        set(v) {
            sortState = v
            Prefs.sortMode = v.name
        }
}
