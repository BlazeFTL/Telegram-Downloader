package com.blazeftl.tgdownloader

import android.app.Application
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TdError(val code: Int, message: String) : Exception(message)

sealed interface Auth {
    data object Starting : Auth
    data object NeedCredentials : Auth
    data object Phone : Auth
    data class Code(val phone: String) : Auth
    data class Password(val hint: String) : Auth
    data object Ready : Auth
    data class Unsupported(val name: String) : Auth
}

object Tg {
    private const val TAG = "TgDownloader"
    lateinit var app: Application
        private set

    @Volatile
    private var client: Client? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val chatCache = ConcurrentHashMap<Long, TdApi.Chat>()

    val auth = MutableStateFlow<Auth>(Auth.Starting)
    val connection = MutableStateFlow("Connecting…")
    val me = MutableStateFlow<TdApi.User?>(null)
    val chats = MutableStateFlow<List<ChatItem>>(emptyList())

    /** New / deleted media pushed by TDLib while the app runs (live sync). */
    val mediaEvents = MutableSharedFlow<MediaEvent>(extraBufferCapacity = 64)

    /** Bumped each time the connection becomes ready, so open lists re-sync. */
    val syncTick = MutableStateFlow(0)

    @Volatile
    var connectionReady = false
        private set

    @Volatile
    private var chatsLoaded = false
    private var chatRefreshJob: Job? = null

    // ---- setup ----------------------------------------------------------

    fun init(app: Application) {
        this.app = app
        start()
    }

    // Custom keys (optional, set in app) override the keys built in at compile time.
    private fun resolvedApiId(): Int = if (usingCustomKeys) Prefs.apiId else BuildConfig.TG_API_ID
    private fun resolvedApiHash(): String = if (usingCustomKeys) Prefs.apiHash else BuildConfig.TG_API_HASH
    val usingCustomKeys: Boolean get() = Prefs.apiId != 0 && Prefs.apiHash.isNotBlank()
    val hasBuiltInKeys: Boolean get() = BuildConfig.TG_API_ID != 0 && BuildConfig.TG_API_HASH.isNotBlank()

    @Volatile
    private var pendingPhone: String? = null

    @Volatile
    private var restarting = false

    @Volatile
    var lastPhone = ""
        private set

    @Volatile
    var lastIso = ""

    @Volatile
    var lastNumber = ""

    val loginError = MutableStateFlow<String?>(null)
    val loginErrorSeq = MutableStateFlow(0)

    /** "Wrong number?": drop the pending login and start over from the phone screen. */
    fun changeNumber() {
        pendingPhone = null
        loginError.value = null
        restarting = true
        auth.value = Auth.Starting
        fire(TdApi.Destroy())
    }

    fun setCustomKeys(id: Int, hash: String) {
        Prefs.apiId = id
        Prefs.apiHash = hash.trim()
    }

    fun clearCustomKeys() {
        Prefs.apiId = 0
        Prefs.apiHash = ""
    }

    /** Saves keys from the one-time setup screen and starts TDLib. */
    fun saveKeys(id: Int, hash: String) {
        setCustomKeys(id, hash)
        loginError.value = null
        auth.value = Auth.Starting
        start()
    }

    /** Phone sign-in: starts TDLib if needed, then sends the phone as soon as TDLib asks for it. */
    fun beginLogin(phone: String) {
        loginError.value = null
        lastPhone = phone
        pendingPhone = phone
        when {
            client == null -> {
                auth.value = Auth.Starting
                start()
            }
            auth.value == Auth.Phone -> sendPendingPhone()
        }
    }

    private fun sendPendingPhone() {
        val p = pendingPhone ?: return
        pendingPhone = null
        scope.launch {
            try {
                submitPhone(p)
            } catch (e: Exception) {
                loginError.value = e.message ?: "Could not send the phone number"
                loginErrorSeq.value = loginErrorSeq.value + 1
            }
        }
    }

    fun start() {
        if (client != null) return
        if (resolvedApiId() == 0 || resolvedApiHash().isBlank()) {
            auth.value = Auth.NeedCredentials
            return
        }
        Client.execute(TdApi.SetLogVerbosityLevel().apply { newVerbosityLevel = 0 })
        client = Client.create({ onUpdate(it) }, null, null)
    }

    // ---- request helpers ------------------------------------------------

    suspend fun <R : TdApi.Object> send(f: TdApi.Function<R>): R {
        val c = client ?: throw TdError(-1, "Telegram client not started")
        return suspendCancellableCoroutine { cont ->
            c.send(f, { r ->
                if (r is TdApi.Error) {
                    cont.resumeWithException(TdError(r.code, r.message))
                } else {
                    @Suppress("UNCHECKED_CAST")
                    cont.resume(r as R)
                }
            }, { e -> cont.resumeWithException(e) })
        }
    }

    fun fire(f: TdApi.Function<*>) {
        client?.send(f) { r -> if (r is TdApi.Error) Log.w(TAG, "td error ${r.code}: ${r.message}") }
    }

    // ---- updates --------------------------------------------------------

    private fun onUpdate(o: TdApi.Object) {
        when (o) {
            is TdApi.UpdateAuthorizationState -> onAuth(o.authorizationState)
            is TdApi.UpdateFile -> Downloads.onFile(o.file)
            is TdApi.UpdateConnectionState -> onConn(o.state)
            is TdApi.UpdateNewChat -> {
                chatCache[o.chat.id] = o.chat
                scheduleChatRefresh()
            }
            is TdApi.UpdateChatTitle -> {
                chatCache[o.chatId]?.title = o.title
                scheduleChatRefresh()
            }
            is TdApi.UpdateChatPhoto -> {
                chatCache[o.chatId]?.photo = o.photo
                scheduleChatRefresh()
            }
            is TdApi.UpdateUser -> if (o.user.id == me.value?.id) me.value = o.user
            is TdApi.UpdateNewMessage -> {
                val m = o.message.toMedia()
                if (m != null) mediaEvents.tryEmit(MediaEvent(m.chatId, m, emptyList()))
            }
            is TdApi.UpdateDeleteMessages -> {
                if (o.isPermanent && o.messageIds.isNotEmpty()) {
                    mediaEvents.tryEmit(MediaEvent(o.chatId, null, o.messageIds.toList()))
                }
            }
            else -> {}
        }
    }

    /** Debounced chat list refresh when TDLib reports chat changes (auto sync). */
    private fun scheduleChatRefresh() {
        if (!chatsLoaded || !Prefs.autoSync) return
        chatRefreshJob?.cancel()
        chatRefreshJob = scope.launch {
            delay(2000)
            runCatching { refreshChats() }
        }
    }

    private fun onConn(s: TdApi.ConnectionState) {
        val was = connectionReady
        connectionReady = s is TdApi.ConnectionStateReady
        connection.value = when (s) {
            is TdApi.ConnectionStateReady -> "Connected"
            is TdApi.ConnectionStateWaitingForNetwork -> "Waiting for network"
            is TdApi.ConnectionStateUpdating -> "Updating…"
            else -> "Connecting…"
        }
        if (connectionReady && !was) {
            Downloads.onReconnected()
            syncTick.value = syncTick.value + 1
        }
    }

    private fun onAuth(s: TdApi.AuthorizationState) {
        when (s) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> sendParams()
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                auth.value = Auth.Phone
                sendPendingPhone()
            }
            is TdApi.AuthorizationStateWaitCode -> auth.value = Auth.Code(s.codeInfo.phoneNumber)
            is TdApi.AuthorizationStateWaitPassword -> auth.value = Auth.Password(s.passwordHint)
            is TdApi.AuthorizationStateReady -> {
                auth.value = Auth.Ready
                onReady()
            }
            is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing -> auth.value = Auth.Starting
            is TdApi.AuthorizationStateClosed -> {
                client = null
                me.value = null
                chats.value = emptyList()
                chatCache.clear()
                chatsLoaded = false
                if (restarting) restarting = false else {
                    pendingPhone = null
                    loginError.value = null
                    Downloads.onLoggedOut()
                }
                auth.value = Auth.Starting
                start()
            }
            else -> auth.value = Auth.Unsupported(s.javaClass.simpleName)
        }
    }

    private fun sendParams() {
        val ext = app.getExternalFilesDir(null) ?: app.filesDir
        val p = TdApi.SetTdlibParameters().apply {
            useTestDc = false
            databaseDirectory = File(app.filesDir, "td").absolutePath
            filesDirectory = File(ext, "td_files").absolutePath
            databaseEncryptionKey = ByteArray(0)
            useFileDatabase = true
            useChatInfoDatabase = true
            useMessageDatabase = true
            useSecretChats = false
            apiId = resolvedApiId()
            apiHash = resolvedApiHash()
            systemLanguageCode = Locale.getDefault().language.ifBlank { "en" }
            deviceModel = Build.MODEL
            systemVersion = Build.VERSION.RELEASE
            applicationVersion = BuildConfig.VERSION_NAME
        }
        client?.send(p) { r ->
            if (r is TdApi.Error) {
                Log.e(TAG, "setTdlibParameters: ${r.message}")
                auth.value = Auth.Unsupported(r.message)
            }
        }
    }

    private fun onReady() {
        scope.launch {
            runCatching { send(TdApi.SetNetworkType().apply { type = TdApi.NetworkTypeOther() }) }
            runCatching { me.value = send(TdApi.GetMe()) }
            runCatching { refreshChats() }
            chatsLoaded = true
            Downloads.onReady()
        }
    }

    // ---- auth actions ---------------------------------------------------

    suspend fun submitPhone(p: String) {
        send(TdApi.SetAuthenticationPhoneNumber().apply { phoneNumber = p })
    }

    suspend fun submitCode(c: String) {
        send(TdApi.CheckAuthenticationCode().apply { code = c })
    }

    suspend fun submitPassword(p: String) {
        send(TdApi.CheckAuthenticationPassword().apply { password = p })
    }

    suspend fun logout() {
        send(TdApi.LogOut())
    }

    // ---- chats ----------------------------------------------------------

    private fun TdApi.Chat.toItem(): ChatItem? {
        val k = when (val t = type) {
            is TdApi.ChatTypeSupergroup -> if (t.isChannel) ChatKind.CHANNEL else ChatKind.GROUP
            is TdApi.ChatTypeBasicGroup -> ChatKind.GROUP
            is TdApi.ChatTypePrivate -> ChatKind.USER
            else -> return null
        }
        return ChatItem(id, title, k, photo?.minithumbnail?.data, photo?.small?.id ?: 0)
    }

    private suspend fun chatOf(id: Long): TdApi.Chat? =
        chatCache[id] ?: runCatching { send(TdApi.GetChat().apply { chatId = id }) }
            .getOrNull()?.also { chatCache[id] = it }

    suspend fun refreshChats() {
        runCatching { send(TdApi.LoadChats().apply { chatList = TdApi.ChatListMain(); limit = 300 }) }
        val ids = send(TdApi.GetChats().apply { chatList = TdApi.ChatListMain(); limit = 300 }).chatIds
        val myId = me.value?.id ?: 0L
        val list = coroutineScope {
            ids.toList().map { id -> async { chatOf(id) } }.awaitAll()
        }
        chats.value = list.mapNotNull { c ->
            if (c == null || c.id == myId) null else c.toItem()
        }
    }

    suspend fun searchChats(q: String): List<ChatItem> {
        val ids = LinkedHashSet<Long>()
        runCatching { send(TdApi.SearchPublicChats().apply { query = q.removePrefix("@") }).chatIds.forEach { ids.add(it) } }
        val local = chats.value.map { it.id }.toSet()
        val out = coroutineScope { ids.filter { it !in local }.map { id -> async { chatOf(id) } }.awaitAll() }
        return out.mapNotNull { it?.toItem() }
    }

    // ---- media ----------------------------------------------------------

    suspend fun savedChatId(): Long {
        val uid = me.value?.id ?: send(TdApi.GetMe()).also { me.value = it }.id
        runCatching { send(TdApi.CreatePrivateChat().apply { userId = uid; force = true }) }
        return uid
    }

    suspend fun searchMedia(chatId: Long, f: Filter, query: String, from: Long): Page {
        chatOf(chatId)
        val r = send(TdApi.SearchChatMessages().apply {
            this.chatId = chatId
            this.query = query
            this.fromMessageId = from
            this.offset = 0
            this.limit = 50
            this.filter = when (f) {
                Filter.DOCS -> TdApi.SearchMessagesFilterDocument()
                Filter.VIDEO -> TdApi.SearchMessagesFilterVideo()
                Filter.AUDIO -> TdApi.SearchMessagesFilterAudio()
                Filter.PHOTO -> TdApi.SearchMessagesFilterPhoto()
            }
        })
        return Page(r.messages.mapNotNull { it.toMedia() }, r.nextFromMessageId)
    }

    suspend fun fetchMedia(chatId: Long, messageId: Long): Media? =
        send(TdApi.GetMessage().apply {
            this.chatId = chatId
            this.messageId = messageId
        }).toMedia()

    suspend fun resolveLink(url: String): Media {
        val info = send(TdApi.GetMessageLinkInfo().apply { this.url = url })
        val msg = info.message
            ?: throw TdError(404, "Message not found. Join the chat first or check the link.")
        if (msg.isSelfDestructing()) throw TdError(403, "Self-destructing media can't be downloaded.")
        return msg.toMedia() ?: throw TdError(400, "That message has no downloadable file.")
    }

    // ---- sync / files / storage ------------------------------------------

    fun openChat(id: Long) = fire(TdApi.OpenChat().apply { chatId = id })

    fun closeChat(id: Long) = fire(TdApi.CloseChat().apply { chatId = id })

    /** Pulls the newest messages of a chat from the server so new files show up. */
    suspend fun syncChat(chatId: Long) {
        chatOf(chatId)
        runCatching {
            send(TdApi.GetChatHistory().apply {
                this.chatId = chatId
                fromMessageId = 0L
                offset = 0
                limit = 100
                onlyLocal = false
            })
        }
    }

    /** Downloads a small file (thumbnail, avatar) and returns its local path, or null. */
    suspend fun fetchFile(fileId: Int): String? {
        val f = send(TdApi.DownloadFile().apply {
            this.fileId = fileId
            priority = 32
            offset = 0
            limit = 0
            synchronous = true
        })
        val path = f.local.path
        return if (f.local.isDownloadingCompleted && !path.isNullOrBlank()) path else null
    }

    /** Asks TDLib to delete every cached file it manages (not the database). */
    suspend fun optimizeStorage() {
        send(TdApi.OptimizeStorage().apply {
            size = 0L
            ttl = 0
            count = 0
            immunityDelay = 0
            fileTypes = arrayOf<TdApi.FileType>()
            chatIds = LongArray(0)
            excludeChatIds = LongArray(0)
            returnDeletedFileStatistics = false
            chatLimit = 0
        })
    }
}
