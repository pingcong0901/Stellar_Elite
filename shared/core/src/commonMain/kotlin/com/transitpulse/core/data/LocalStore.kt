package com.transitpulse.core.data

import com.transitpulse.core.model.AppNotification
import com.transitpulse.core.model.ChatMessage
import com.transitpulse.core.model.NewChatMessage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * 设备本机存储（App 私有目录，不上传）。由各端在启动时注入（designsystem 的 LocalBackupStore）。
 * 关闭“同步讯息 / 同步数据”时，服务器只做中转，聊天记录、附件与通知保存在这里。
 */
interface LocalStore {
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray)
    fun delete(name: String)
}

object LocalStoreHolder {
    var store: LocalStore? = null
}

private val localJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

private fun safeName(s: String) = s.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")

/** 本机聊天记录：每个账号每个会话一个文件；附件按存储路径另存。 */
class ChatLocalCache(val userId: String) {
    private val lock = Mutex()
    private val memory = HashMap<String, MutableMap<String, ChatMessage>>()
    private val store get() = LocalStoreHolder.store

    private fun fileOf(conversationId: String) = "chat_store_${userId.take(8)}_${safeName(conversationId)}.json"
    private fun attachmentFile(path: String) = "chat_file_${userId.take(8)}_${safeName(path)}"

    private fun loadLocked(conversationId: String): MutableMap<String, ChatMessage> = memory.getOrPut(conversationId) {
        val bytes = store?.read(fileOf(conversationId))
        val list = bytes?.let { runCatching { localJson.decodeFromString(ListSerializer(ChatMessage.serializer()), it.decodeToString()) }.getOrNull() }
        (list ?: emptyList()).associateByTo(LinkedHashMap()) { it.id }
    }

    suspend fun save(messages: List<ChatMessage>) {
        val s = store ?: return
        if (messages.isEmpty()) return
        lock.withLock {
            messages.filter { it.createdAt != null }.groupBy { it.conversationId }.forEach { (conv, list) ->
                val map = loadLocked(conv)
                var changed = false
                list.forEach { m -> if (map[m.id] != m) { map[m.id] = m; changed = true } }
                if (changed) {
                    val sorted = map.values.sortedBy { it.createdAt }
                    runCatching { s.write(fileOf(conv), localJson.encodeToString(ListSerializer(ChatMessage.serializer()), sorted).encodeToByteArray()) }
                }
            }
        }
    }

    /** 本机保存的讯息：[before] 之前最新的 [limit] 条，按时间从旧到新。 */
    suspend fun load(conversationId: String, before: Instant?, limit: Int): List<ChatMessage> = lock.withLock {
        loadLocked(conversationId).values.filter { before == null || (it.createdAt ?: Instant.DISTANT_PAST) < before }
            .sortedBy { it.createdAt }.takeLast(limit)
    }

    suspend fun last(conversationId: String): ChatMessage? = lock.withLock { loadLocked(conversationId).values.maxByOrNull { it.createdAt ?: Instant.DISTANT_PAST } }

    fun hasFile(path: String): Boolean = store?.read(attachmentFile(path)) != null
    fun file(path: String): ByteArray? = store?.read(attachmentFile(path))
    fun saveFile(path: String, bytes: ByteArray) { runCatching { store?.write(attachmentFile(path), bytes) } }
}

/** 本机待发讯息（没网时发出的讯息）：App 被关闭后重新打开会继续补发；附件内容另存在 [ChatLocalCache]。 */
class ChatOutboxStore(private val userId: String) {
    private val store get() = LocalStoreHolder.store
    private val name get() = "chat_outbox_${userId.take(8)}.json"

    fun read(): List<NewChatMessage> = store?.read(name)?.let {
        runCatching { localJson.decodeFromString(ListSerializer(NewChatMessage.serializer()), it.decodeToString()) }.getOrNull()
    } ?: emptyList()

    fun write(list: List<NewChatMessage>) {
        val s = store ?: return
        runCatching {
            if (list.isEmpty()) s.delete(name)
            else s.write(name, localJson.encodeToString(ListSerializer(NewChatMessage.serializer()), list).encodeToByteArray())
        }
    }
}

/** 本机通知：关闭“同步数据”时服务器只保存 30 天，较早的通知留在本机。 */
class NotificationLocalCache(private val userId: String) {
    private val store get() = LocalStoreHolder.store
    private val name get() = "notifications_${userId.take(8)}.json"

    private fun read(): List<AppNotification> = store?.read(name)?.let {
        runCatching { localJson.decodeFromString(ListSerializer(AppNotification.serializer()), it.decodeToString()) }.getOrNull()
    } ?: emptyList()

    private fun write(list: List<AppNotification>) {
        runCatching { store?.write(name, localJson.encodeToString(ListSerializer(AppNotification.serializer()), list).encodeToByteArray()) }
    }

    fun merge(server: List<AppNotification>, limit: Int): List<AppNotification> {
        if (store == null) return server
        val local = read()
        val merged = (server + local.filter { l -> server.none { it.id == l.id } }).sortedByDescending { it.createdAt }.take(500)
        write(merged)
        return merged.take(limit)
    }

    /** 全部标为已读（本机较早的通知）。 */
    fun markAllRead(now: kotlinx.datetime.Instant) {
        if (store == null) return
        write(read().map { if (it.readAt == null) it.copy(readAt = now) else it })
    }
}
