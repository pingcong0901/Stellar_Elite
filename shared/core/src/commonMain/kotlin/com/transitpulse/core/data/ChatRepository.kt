package com.transitpulse.core.data

import com.transitpulse.core.model.Call
import com.transitpulse.core.model.CallCredential
import com.transitpulse.core.model.CallKind
import com.transitpulse.core.model.BlockedUser
import com.transitpulse.core.model.ChatContact
import com.transitpulse.core.model.ChatIdentity
import com.transitpulse.core.model.ChatReport
import com.transitpulse.core.model.ChatMessage
import com.transitpulse.core.model.ChatReceipts
import com.transitpulse.core.model.ConversationMember
import com.transitpulse.core.model.ConversationSummary
import com.transitpulse.core.model.NewChatMessage
import com.transitpulse.core.model.toMessage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order as SortOrder
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.storage.storage
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** 实时事件：新讯息 / 讯息更新（实时位置）、回执变化、通话变化。 */
sealed interface ChatEvent {
    data class Message(val message: ChatMessage) : ChatEvent
    data class Receipt(val member: ConversationMember) : ChatEvent
    data class CallChanged(val call: Call) : ChatEvent
}

/** 本机待发讯息：没网时先显示（时钟），联网后自动补发。 */
data class OutgoingMessage(val message: NewChatMessage, val bytes: ByteArray?, val failed: Boolean = false) {
    override fun equals(other: Any?) = other is OutgoingMessage && other.message == message && other.failed == failed
    override fun hashCode() = message.hashCode() * 31 + failed.hashCode()
}

/**
 * 站内聊天：会话、讯息、回执、附件、实时位置、通话信令。
 * 只能和本公司成员聊天，全部由数据库 RLS / RPC 保证；这里不做任何权限判断。
 */
class ChatRepository(private val supabase: SupabaseClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private val sendLock = Mutex()

    val myId: String? get() = supabase.auth.currentUserOrNull()?.id

    /** 本机聊天记录（WhatsApp 式：关闭“同步讯息”时服务器送达后删除，记录与附件保存在本机）。 */
    private var local: ChatLocalCache? = null
    private fun localCache(): ChatLocalCache? {
        val me = myId ?: return null
        return local?.takeIf { it.userId == me } ?: ChatLocalCache(me).also { local = it; restoreOutbox(me, it) }
    }

    /** 收到 / 发出的讯息写进本机。 */
    suspend fun keepLocally(messages: List<ChatMessage>) { localCache()?.save(messages) }

    // ---------- 会话 ----------

    suspend fun conversations(): List<ConversationSummary> {
        val list = supabase.postgrest.rpc("my_conversations").decodeList<ConversationSummary>()
        val cache = localCache() ?: return list
        // 服务器上已删除的最后一条讯息（只剩类型）：用本机记录补上正文
        return list.map { c ->
            if (c.lastBody == null && c.lastKind != null) {
                val last = cache.last(c.id)
                if (last != null && last.createdAt == c.lastMessageAt) c.copy(lastBody = last.body) else c
            } else c
        }
    }

    // ---------- 全平台查找、官方客服、拉黑、举报 ----------

    /** 会话成员（名字、身份、公司）。 */
    suspend fun people(conversationId: String): List<ChatContact> =
        supabase.postgrest.rpc("conversation_people", buildJsonObject { put("p_conversation", conversationId) }).decodeList()

    suspend fun leaveGroup(conversationId: String) {
        supabase.postgrest.rpc("leave_group_chat", buildJsonObject { put("p_conversation", conversationId) })
    }

    /** 凭用户号或手机号精确查找（每天 30 次）；查不到返回 null。 */
    suspend fun findUser(query: String): ChatContact? =
        supabase.postgrest.rpc("find_chat_user", buildJsonObject { put("p_query", query.trim()) }).decodeList<ChatContact>().firstOrNull()

    suspend fun myIdentity(): ChatIdentity? = supabase.postgrest.rpc("my_chat_identity").decodeList<ChatIdentity>().firstOrNull()

    /** 自定义用户号（数据库校验格式、唯一与 30 天限制），返回保存后的 ID。 */
    suspend fun setUserCode(code: String): String =
        supabase.postgrest.rpc("set_user_code", buildJsonObject { put("p_code", code) }).decodeAs<String>()

    suspend fun setPhoneDiscoverable(on: Boolean) {
        supabase.postgrest.rpc("set_phone_discoverable", buildJsonObject { put("p_on", on) })
    }

    /** 我的官方客服会话（没有就新建）。 */
    suspend fun supportChat(): String = supabase.postgrest.rpc("support_chat").decodeAs()

    suspend fun block(userId: String) {
        supabase.postgrest.rpc("block_chat_user", buildJsonObject { put("p_user", userId) })
    }

    suspend fun unblock(userId: String) {
        supabase.postgrest.rpc("unblock_chat_user", buildJsonObject { put("p_user", userId) })
    }

    suspend fun blockedUsers(): List<BlockedUser> = supabase.postgrest.rpc("my_blocked_users").decodeList()

    suspend fun report(conversationId: String, userId: String?, messageId: String?, reason: String): String =
        supabase.postgrest.rpc("report_chat", buildJsonObject {
            put("p_conversation", conversationId); put("p_user", userId); put("p_message", messageId); put("p_reason", reason.trim())
        }).decodeAs()

    /** 平台管理员：全部举报。 */
    suspend fun reports(): List<ChatReport> = supabase.postgrest.rpc("chat_reports_admin").decodeList()

    suspend fun handleReport(id: String, resolved: Boolean, note: String?) {
        supabase.postgrest.rpc("handle_chat_report", buildJsonObject {
            put("p_report", id); put("p_status", if (resolved) "resolved" else "dismissed"); put("p_note", note)
        })
    }

    suspend fun contacts(): List<ChatContact> = supabase.postgrest.rpc("chat_contacts").decodeList()

    suspend fun startDirect(userId: String): String =
        supabase.postgrest.rpc("start_direct_chat", buildJsonObject { put("p_user", userId) }).decodeAs()

    suspend fun createGroup(title: String, members: List<String>): String =
        supabase.postgrest.rpc("create_group_chat", buildJsonObject {
            put("p_title", title); put("p_members", JsonArray(members.map(::JsonPrimitive)))
        }).decodeAs()

    suspend fun members(conversationId: String): List<ConversationMember> =
        supabase.from(CONVERSATION_MEMBERS).select { filter { eq("conversation_id", conversationId) } }.decodeList()

    // ---------- 讯息 ----------

    /** 最新的 [limit] 条（[before] 不为空时取更早的），按时间从旧到新返回；服务器 + 本机记录合并。 */
    suspend fun messages(conversationId: String, before: Instant? = null, limit: Long = 50): List<ChatMessage> {
        val server = supabase.from(CHAT_MESSAGES).select {
            filter {
                eq("conversation_id", conversationId)
                if (before != null) lt("created_at", before.toString())
            }
            order("created_at", SortOrder.DESCENDING)
            limit(limit)
        }.decodeList<ChatMessage>().reversed()
        val cache = localCache() ?: return server
        cache.save(server)
        val kept = cache.load(conversationId, before, limit.toInt())
        return (kept.filter { k -> server.none { it.id == k.id } } + server)
            .sortedBy { it.createdAt }.takeLast(limit.toInt())
    }

    /**
     * 把服务器上的讯息与附件全部存到本机（关闭“同步讯息”前，以及启动时补存尚未下载的附件）。
     * [attachments] 为 false 时只存文字记录。返回存下的讯息数。
     */
    suspend fun saveAllToDevice(attachments: Boolean = true, maxPerChat: Int = 5_000, onProgress: (Int) -> Unit = {}): Int {
        val cache = localCache() ?: return 0
        var total = 0
        for (conv in supabase.postgrest.rpc("my_conversations").decodeList<ConversationSummary>()) {
            var before: Instant? = null
            var n = 0
            while (n < maxPerChat) {
                val page = supabase.from(CHAT_MESSAGES).select {
                    filter {
                        eq("conversation_id", conv.id)
                        if (before != null) lt("created_at", before.toString())
                    }
                    order("created_at", SortOrder.DESCENDING)
                    limit(minOf(500, maxPerChat).toLong())
                }.decodeList<ChatMessage>()
                if (page.isEmpty()) break
                cache.save(page)
                if (attachments) page.forEach { m -> m.attachmentPath?.let { p -> if (!cache.hasFile(p)) runCatching { download(p) } } }
                n += page.size; total += page.size
                onProgress(total)
                before = page.last().createdAt ?: break
                if (page.size < minOf(500, maxPerChat)) break
            }
        }
        return total
    }

    /** 收到新讯息时立即下载附件到本机（服务器送达后 24 小时删除）。 */
    suspend fun keepAttachment(message: ChatMessage) {
        val cache = localCache() ?: return
        val p = message.attachmentPath ?: return
        if (!cache.hasFile(p)) runCatching { download(p) }
    }

    suspend fun markRead(conversationId: String) {
        supabase.postgrest.rpc("mark_conversation_read", buildJsonObject { put("p_conversation", conversationId) })
    }

    suspend fun markDelivered() {
        supabase.postgrest.rpc("mark_chats_delivered")
    }

    // ---------- 发送（离线补发） ----------

    private val _outbox = MutableStateFlow<List<OutgoingMessage>>(emptyList())
    val outbox: StateFlow<List<OutgoingMessage>>
        get() { localCache(); return _outbox.asStateFlow() }

    /** 改动待发队列，同时写进本机（App 被关闭后重新打开继续补发）。 */
    private fun updateOutbox(transform: (List<OutgoingMessage>) -> List<OutgoingMessage>) {
        val list = _outbox.updateAndGet(transform)
        val me = myId ?: return
        ChatOutboxStore(me).write(list.filter { it.message.senderId == me }.map { it.message })
    }

    /** 换账号或重新打开 App：载入这个账号上次没发出去的讯息并补发（附件从本机读回，读不到就丢弃该条）。 */
    private fun restoreOutbox(me: String, cache: ChatLocalCache) {
        val saved = ChatOutboxStore(me).read().mapNotNull { m ->
            val path = m.attachmentPath
            if (path == null) OutgoingMessage(m, null)
            else cache.file(path)?.let { OutgoingMessage(m, it) }
        }
        _outbox.value = saved
        if (saved.isNotEmpty()) scope.launch { flush() }
    }

    @OptIn(ExperimentalUuidApi::class)
    fun newId(): String = Uuid.random().toString()

    /** 附件在存储里的路径：<会话>/<讯息>/<文件名>（数据库只接受这个格式）。 */
    fun attachmentPath(conversationId: String, messageId: String, fileName: String) =
        "$conversationId/$messageId/${ChatReceipts.safeFileName(fileName)}"

    /** 放进待发队列并立即尝试发送；失败（没网）就一直重试，界面显示时钟。 */
    fun send(message: NewChatMessage, bytes: ByteArray? = null) {
        // 自己发出的讯息与附件先存本机（对方收到后服务器可能删除）
        if (bytes != null && message.attachmentPath != null) localCache()?.saveFile(message.attachmentPath, bytes)
        localCache()
        updateOutbox { it + OutgoingMessage(message, bytes) }
        scope.launch { flush() }
    }

    /** 手动重试（点按“发送失败”）。 */
    fun retry() { scope.launch { flush() } }

    private suspend fun flush() {
        sendLock.withLock {
            while (true) {
                val next = _outbox.value.firstOrNull() ?: return
                val ok = runCatching { deliver(next) }.isSuccess
                if (ok) {
                    updateOutbox { list -> list.filterNot { it.message.id == next.message.id } }
                } else {
                    _outbox.update { list -> list.map { if (it.message.id == next.message.id) it.copy(failed = true) else it } }
                    delay(5_000)
                }
            }
        }
    }

    private suspend fun deliver(item: OutgoingMessage) {
        val m = item.message
        val bytes = item.bytes
        if (bytes != null && m.attachmentPath != null) {
            try {
                supabase.storage.from(BUCKET).upload(m.attachmentPath, bytes) {
                    upsert = false
                    contentType = m.attachmentMime?.let { runCatching { ContentType.parse(it) }.getOrNull() } ?: ContentType.Application.OctetStream
                }
            } catch (e: Exception) {
                // 上次已传上去（重试时）就继续写讯息
                val msg = e.message.orEmpty()
                if ("exists" !in msg && "Duplicate" !in msg && "409" !in msg) throw e
            }
        }
        // 重复补发不会产生两条（主键冲突时忽略）
        supabase.from(CHAT_MESSAGES).upsert(m) { ignoreDuplicates = true; onConflict = "id" }
        localCache()?.save(listOf(m.toMessage(kotlin.time.Clock.System.now())))
    }

    // ---------- 附件 ----------

    private val cache = LinkedHashMap<String, ByteArray>()
    private var cacheBytes = 0L

    /** 下载附件（内存缓存最近约 60MB）。 */
    suspend fun download(path: String): ByteArray {
        cache[path]?.let { return it }
        val saved = localCache()?.file(path)
        val bytes = saved ?: supabase.storage.from(BUCKET).downloadAuthenticated(path).also { localCache()?.saveFile(path, it) }
        cache[path] = bytes
        cacheBytes += bytes.size
        while (cacheBytes > 60L * 1024 * 1024 && cache.size > 1) {
            val first = cache.keys.first()
            cacheBytes -= cache.remove(first)?.size ?: 0
        }
        return bytes
    }

    fun cached(path: String): ByteArray? = cache[path] ?: localCache()?.file(path)?.also { cache[path] = it }

    suspend fun signedUrl(path: String): String = supabase.storage.from(BUCKET).createSignedUrl(path, 1.hours)

    // ---------- 实时位置 ----------

    suspend fun updateLiveLocation(messageId: String, lat: Double, lng: Double): Boolean =
        supabase.postgrest.rpc("update_live_location", buildJsonObject {
            put("p_message", messageId); put("p_lat", lat); put("p_lng", lng)
        }).decodeAs()

    suspend fun stopLiveLocation(messageId: String) {
        supabase.postgrest.rpc("stop_live_location", buildJsonObject { put("p_message", messageId) })
    }

    // ---------- 地点（周边、静态地图） ----------

    @Serializable data class NearbyPlace(val name: String, val address: String = "", val lat: Double, val lng: Double)
    @Serializable private data class NearbyResult(val places: List<NearbyPlace> = emptyList())
    @Serializable private data class MapImage(val image: String = "")

    suspend fun nearby(lat: Double, lng: Double, language: String): List<NearbyPlace> {
        val body = supabase.functions.invoke("places", buildJsonObject {
            put("action", "nearby"); put("lat", lat); put("lng", lng); put("language", language)
        }).bodyAsText()
        return json.decodeFromString<NearbyResult>(body).places
    }

    /** 以某个坐标为中心的地图图片（PNG），用于位置讯息与发送位置页。 */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    suspend fun mapImage(lat: Double, lng: Double, width: Int, height: Int, dark: Boolean, language: String, zoom: Int = 16): ByteArray {
        val key = "map:$lat,$lng,$width,$height,$dark,$zoom"
        cache[key]?.let { return it }
        val body = supabase.functions.invoke("static-map", buildJsonObject {
            put("center", buildJsonObject { put("lat", lat); put("lng", lng) })
            put("width", width); put("height", height); put("dark", dark); put("language", language); put("zoom", zoom)
        }).bodyAsText()
        val png = kotlin.io.encoding.Base64.decode(json.decodeFromString<MapImage>(body).image)
        cache[key] = png
        cacheBytes += png.size
        return png
    }

    // ---------- 通话信令 ----------

    suspend fun startCall(conversationId: String, kind: CallKind): Call =
        supabase.postgrest.rpc("start_call", buildJsonObject {
            put("p_conversation", conversationId); put("p_kind", if (kind == CallKind.VIDEO) "video" else "voice")
        }).decodeAs()

    suspend fun answerCall(callId: String): Call =
        supabase.postgrest.rpc("answer_call", buildJsonObject { put("p_call", callId) }).decodeAs()

    suspend fun endCall(callId: String) {
        supabase.postgrest.rpc("end_call", buildJsonObject { put("p_call", callId) })
    }

    suspend fun incomingCall(): Call? =
        supabase.postgrest.rpc("my_incoming_call").decodeList<Call>().firstOrNull()

    suspend fun call(callId: String): Call? =
        supabase.from(CALLS).select { filter { eq("id", callId) } }.decodeList<Call>().firstOrNull()

    /** 音视频进房凭证；只有通话双方、且通话仍在响铃 / 已接通时才能拿到。 */
    suspend fun callCredential(callId: String): CallCredential {
        val body = supabase.functions.invoke("trtc-usersig", buildJsonObject { put("callId", callId) }).bodyAsText()
        return json.decodeFromString<CallCredential>(body)
    }

    // ---------- 实时 ----------

    /** 新讯息、实时位置更新、回执、通话（RLS 只推送我所在会话的变化）。 */
    @OptIn(ExperimentalUuidApi::class)
    fun events(): Flow<ChatEvent> {
        val channel = supabase.channel("chat-" + Uuid.random().toString().take(8))
        val messages = channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = CHAT_MESSAGES }
            .mapNotNull { a ->
                when (a) {
                    is PostgresAction.Insert -> runCatching { ChatEvent.Message(a.decodeRecord<ChatMessage>()) }.getOrNull()
                    is PostgresAction.Update -> runCatching { ChatEvent.Message(a.decodeRecord<ChatMessage>()) }.getOrNull()
                    else -> null
                }
            }
        val receipts = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") { table = CONVERSATION_MEMBERS }
            .mapNotNull { runCatching { ChatEvent.Receipt(it.decodeRecord<ConversationMember>()) }.getOrNull() }
        val calls = channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = CALLS }
            .mapNotNull { a ->
                when (a) {
                    is PostgresAction.Insert -> runCatching { ChatEvent.CallChanged(a.decodeRecord<Call>()) }.getOrNull()
                    is PostgresAction.Update -> runCatching { ChatEvent.CallChanged(a.decodeRecord<Call>()) }.getOrNull()
                    else -> null
                }
            }
        return merge(messages, receipts, calls)
            .onStart { channel.subscribe() }
            .onCompletion { runCatching { supabase.realtime.removeChannel(channel) } }
    }

    companion object {
        const val BUCKET = "chat"
        private const val CHAT_MESSAGES = "chat_messages"
        private const val CONVERSATION_MEMBERS = "conversation_members"
        private const val CALLS = "calls"
    }
}
