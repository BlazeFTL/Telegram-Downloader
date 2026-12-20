package app.ftl.tgfetch.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.ftl.tgfetch.Filter
import app.ftl.tgfetch.Media
import app.ftl.tgfetch.Tg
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
}

object BrowseStore {
    private val map = HashMap<Long, MediaListState>()
    fun get(chatId: Long): MediaListState = map.getOrPut(chatId) { MediaListState(chatId) }
    fun clear() = map.clear()
}
