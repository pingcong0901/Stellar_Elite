package com.transitpulse.core.model

import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

// =====================================================================
// 站内聊天（与迁移 20261215000000_chat.sql 同步）
// =====================================================================

/** 单个附件上限（与 bucket chat 的 file_size_limit 一致）。 */
const val CHAT_MAX_FILE_BYTES = 50L * 1024 * 1024

/** 相册一次最多选几项。 */
const val CHAT_MAX_PICK = 10

/** 小视频最长 60 秒。 */
const val CHAT_MAX_VIDEO_MS = 60_000L

@Serializable
enum class MessageKind {
    @SerialName("text") TEXT,
    @SerialName("image") IMAGE,
    @SerialName("video") VIDEO,
    @SerialName("audio") AUDIO,
    @SerialName("file") FILE,
    @SerialName("location") LOCATION,
    @SerialName("live_location") LIVE_LOCATION,
    @SerialName("call") CALL;

    val hasAttachment get() = this == IMAGE || this == VIDEO || this == AUDIO || this == FILE
}

@Serializable
data class ChatMessage(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String? = null,
    val kind: MessageKind,
    val body: String? = null,
    @SerialName("attachment_path") val attachmentPath: String? = null,
    @SerialName("attachment_name") val attachmentName: String? = null,
    @SerialName("attachment_size") val attachmentSize: Long? = null,
    @SerialName("attachment_mime") val attachmentMime: String? = null,
    @SerialName("duration_ms") val durationMs: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val waveform: List<Int>? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("place_name") val placeName: String? = null,
    @SerialName("live_until") val liveUntil: Instant? = null,
    val metadata: JsonObject = JsonObject(emptyMap()),
    @SerialName("created_at") val createdAt: Instant? = null,
    @SerialName("updated_at") val updatedAt: Instant? = null,
) {
    fun meta(key: String): String? = metadata[key]?.jsonPrimitive?.contentOrNull
    fun liveActive(now: Instant) = kind == MessageKind.LIVE_LOCATION && liveUntil != null && liveUntil > now
}

/** 写入时只发这些字段（created_at 等由服务器决定）。 */
@Serializable
data class NewChatMessage(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val kind: MessageKind,
    val body: String? = null,
    @SerialName("attachment_path") val attachmentPath: String? = null,
    @SerialName("attachment_name") val attachmentName: String? = null,
    @SerialName("attachment_size") val attachmentSize: Long? = null,
    @SerialName("attachment_mime") val attachmentMime: String? = null,
    @SerialName("duration_ms") val durationMs: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val waveform: List<Int>? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("place_name") val placeName: String? = null,
    @SerialName("live_until") val liveUntil: Instant? = null,
)

fun NewChatMessage.toMessage(createdAt: Instant? = null) = ChatMessage(
    id, conversationId, senderId, kind, body, attachmentPath, attachmentName, attachmentSize, attachmentMime,
    durationMs, width, height, waveform, lat, lng, placeName, liveUntil, createdAt = createdAt,
)

@Serializable
data class ConversationMember(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("user_id") val userId: String,
    val role: String = "member",
    @SerialName("last_delivered_at") val lastDeliveredAt: Instant,
    @SerialName("last_read_at") val lastReadAt: Instant,
)

/** 聊天列表的一行（RPC my_conversations）。 */
@Serializable
data class ConversationSummary(
    val id: String,
    val kind: String,
    val title: String? = null,
    @SerialName("peer_id") val peerId: String? = null,
    @SerialName("peer_name") val peerName: String? = null,
    @SerialName("peer_avatar") val peerAvatar: String? = null,
    @SerialName("member_count") val memberCount: Int = 0,
    @SerialName("last_message_at") val lastMessageAt: Instant? = null,
    @SerialName("last_kind") val lastKind: MessageKind? = null,
    @SerialName("last_body") val lastBody: String? = null,
    @SerialName("last_sender_id") val lastSenderId: String? = null,
    @SerialName("last_sender_name") val lastSenderName: String? = null,
    val unread: Long = 0,
) {
    val isGroup get() = kind == "group"
    /** 官方客服会话：用户看到的是“官方客服”（peerId 为空）；平台管理员看到的是提问的用户。 */
    val isSupport get() = kind == "support"
    val displayName get() = (if (isGroup) title else peerName) ?: ""
}

/**
 * 可以聊天的人（RPC chat_contacts：本公司同事 + 单聊过的其他用户；find_chat_user：凭用户号 / 手机号查到的人）。
 * [memberKind]：owner / manager / driver / passenger。
 */
@Serializable
data class ChatContact(
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("member_kind") val memberKind: String? = null,
    @SerialName("company_name") val companyName: String? = null,
    val colleague: Boolean = true,
    @SerialName("user_code") val userCode: String? = null,
)

/** 我的用户号与“允许别人用手机号找到我”。 */
@Serializable
data class ChatIdentity(
    @SerialName("user_code") val userCode: String,
    @SerialName("phone_discoverable") val phoneDiscoverable: Boolean = true,
)

@Serializable
data class BlockedUser(
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String? = null,
)

/** 平台看到的聊天举报。 */
@Serializable
data class ChatReport(
    val id: String,
    @SerialName("reporter_name") val reporterName: String? = null,
    @SerialName("reported_user_id") val reportedUserId: String? = null,
    @SerialName("reported_name") val reportedName: String? = null,
    @SerialName("reported_code") val reportedCode: String? = null,
    val reason: String,
    val snapshot: kotlinx.serialization.json.JsonObject? = null,
    val status: String = "open",
    @SerialName("platform_note") val platformNote: String? = null,
    @SerialName("created_at") val createdAt: Instant? = null,
) {
    val open get() = status == "open"
    fun snapshotText(): String? = (snapshot?.get("body") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullSafe()
        ?: (snapshot?.get("attachment_name") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullSafe()
}

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? = if (this is kotlinx.serialization.json.JsonNull) null else content

@Serializable
enum class CallKind { @SerialName("voice") VOICE, @SerialName("video") VIDEO }

@Serializable
enum class CallStatus {
    @SerialName("ringing") RINGING,
    @SerialName("accepted") ACCEPTED,
    @SerialName("declined") DECLINED,
    @SerialName("missed") MISSED,
    @SerialName("cancelled") CANCELLED,
    @SerialName("ended") ENDED,
    @SerialName("busy") BUSY;

    val active get() = this == RINGING || this == ACCEPTED
}

@Serializable
data class Call(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("caller_id") val callerId: String,
    @SerialName("callee_id") val calleeId: String,
    val kind: CallKind,
    val status: CallStatus,
    @SerialName("room_id") val roomId: Long,
    @SerialName("created_at") val createdAt: Instant? = null,
    @SerialName("answered_at") val answeredAt: Instant? = null,
    @SerialName("ended_at") val endedAt: Instant? = null,
)

/** 腾讯云 TRTC 进房凭证（由 Edge Function `trtc-usersig` 签发，只给本次通话双方；房间号是别人猜不到的字符串）。 */
@Serializable
data class CallCredential(
    val sdkAppId: Int,
    val userId: String,
    val userSig: String,
    val roomId: String,
    val expiresIn: Int = 0,
)

/**
 * 讯息对发送者的状态：
 * 时钟 = 还没发出（本机待发）；1 勾 = 已到服务器、对方还没收到；2 勾 = 对方已收到未读；蓝色 2 勾 = 对方已读。
 */
enum class DeliveryState { PENDING, FAILED, SENT, DELIVERED, READ }

object ChatReceipts {
    /** 已发出的讯息：其他成员都已读 → READ；都已收到 → DELIVERED；否则 SENT。 */
    fun state(message: ChatMessage, members: List<ConversationMember>, me: String): DeliveryState {
        val created = message.createdAt ?: return DeliveryState.SENT
        val others = members.filter { it.userId != me }
        if (others.isEmpty()) return DeliveryState.SENT
        return when {
            others.all { it.lastReadAt >= created } -> DeliveryState.READ
            others.all { it.lastDeliveredAt >= created } -> DeliveryState.DELIVERED
            else -> DeliveryState.SENT
        }
    }

    /** 波形压缩到 [bars] 根柱子（0–100）。 */
    fun downsample(levels: List<Float>, bars: Int = 48): List<Int> {
        if (levels.isEmpty()) return emptyList()
        val n = minOf(bars, levels.size)
        return List(n) { i ->
            val from = i * levels.size / n
            val to = maxOf(from + 1, (i + 1) * levels.size / n)
            (levels.subList(from, to).max().coerceIn(0f, 1f) * 100).toInt()
        }
    }

    /** 时长 mm:ss（超过一小时 h:mm:ss）。 */
    fun duration(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        fun two(v: Long) = v.toString().padStart(2, '0')
        return if (h > 0) "$h:${two(m)}:${two(s)}" else "${two(m)}:${two(s)}"
    }

    /** 通话时长 时:分:秒（通话界面固定显示小时）。 */
    fun callClock(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        fun two(v: Long) = v.toString().padStart(2, '0')
        return "${two(total / 3600)}:${two((total % 3600) / 60)}:${two(total % 60)}"
    }

    /** 文件大小（KB / MB）。 */
    fun size(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> ((bytes * 10 / (1024 * 1024)) / 10.0).toString() + " MB"
        bytes >= 1024 -> (bytes / 1024).toString() + " KB"
        else -> "$bytes B"
    }

    /** 存储路径里的文件名只保留安全字符。 */
    fun safeFileName(name: String): String {
        val cleaned = name.substringAfterLast('/').substringAfterLast('\\')
            .map { c -> if (c.isLetterOrDigit() || c in "._-") c else '_' }.joinToString("")
            .trim('.').take(80)
        return cleaned.ifBlank { "file" }
    }
}
