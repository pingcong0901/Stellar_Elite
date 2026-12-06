package com.transitpulse.designsystem.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.ChatStrings
import com.transitpulse.core.model.ChatMessage
import com.transitpulse.core.model.MessageKind
import com.transitpulse.designsystem.AppPrefs
import com.transitpulse.designsystem.LocalBackupStore
import com.transitpulse.designsystem.LocalFlags
import com.transitpulse.designsystem.dateText
import com.transitpulse.designsystem.shortText
import com.transitpulse.designsystem.timeText
import com.transitpulse.core.i18n.chat
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.compose.koinInject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * 聊天本机备份（像 WhatsApp）：把本人参与的全部会话导出成一个文字文件，存在本机 App 私有目录，
 * 不上传到任何服务器。附件只记类型与文件名（原文件仍在服务器，可在聊天里打开）。
 * 每个账号一个文件（`chat_backup_<用户>.txt`），每次覆盖为最新一份。
 */
object ChatBackup {
    private val lock = Mutex()
    private const val MAX_PER_CHAT = 5_000

    fun fileName(userId: String) = "chat_backup_${userId.take(8)}.txt"
    private fun lastKey(userId: String) = "chat_backup_last_$userId"

    /** 上次备份时间（本机）。 */
    fun lastBackupAt(userId: String): Instant? =
        LocalFlags.getString(lastKey(userId))?.toLongOrNull()?.let { Instant.fromEpochMilliseconds(it) }

    fun isDue(userId: String): Boolean {
        val last = lastBackupAt(userId) ?: return true
        return Clock.System.now() - last >= AppPrefs.backupFrequency.days.days
    }

    /** 立即备份，返回保存位置。 */
    suspend fun run(repo: ChatRepository, c: ChatStrings): String = lock.withLock {
        val me = repo.myId ?: error("not_authenticated")
        val out = StringBuilder()
        out.appendLine(c.backupFileTitle)
        out.appendLine("${c.backupCreatedAt}: ${Clock.System.now().shortText()}")
        out.appendLine()
        for (conv in repo.conversations()) {
            val names = runCatching { repo.people(conv.id) }.getOrDefault(emptyList()).associate { it.userId to (it.fullName ?: "?") }
            // 从新到旧分页取，最多 MAX_PER_CHAT 条
            val all = ArrayDeque<ChatMessage>()
            var before: Instant? = null
            while (all.size < MAX_PER_CHAT) {
                val page = repo.messages(conv.id, before, 500)
                if (page.isEmpty()) break
                page.asReversed().forEach { all.addFirst(it) }
                before = page.first().createdAt ?: break
                if (page.size < 500) break
            }
            out.appendLine("==== ${conv.displayName.ifBlank { c.support }} ====")
            var day: String? = null
            for (m in all) {
                val at = m.createdAt ?: continue
                val d = at.dateText()
                if (d != day) { out.appendLine("-- $d --"); day = d }
                val who = if (m.senderId == me) c.you else names[m.senderId] ?: c.backupUnknownSender
                out.appendLine("[${at.timeText()}] $who: ${describe(m, c)}")
            }
            out.appendLine()
        }
        val path = LocalBackupStore.write(fileName(me), out.toString().encodeToByteArray()) ?: error(c.backupFailed)
        LocalFlags.setString(lastKey(me), Clock.System.now().toEpochMilliseconds().toString())
        path
    }

    fun read(userId: String): ByteArray? = LocalBackupStore.read(fileName(userId))

    private fun describe(m: ChatMessage, c: ChatStrings): String = when (m.kind) {
        MessageKind.FILE -> c.previewFile + " " + (m.attachmentName ?: m.body.orEmpty())
        MessageKind.LOCATION, MessageKind.LIVE_LOCATION ->
            c.preview(m.kind, null) + " " + (m.placeName ?: listOfNotNull(m.lat, m.lng).joinToString(","))
        else -> c.preview(m.kind, m.body)
    }.trim()
}

/** 登录后检查：开了聊天备份且到期（每天 / 每周 / 每月）就在后台自动备份一次。 */
@Composable
internal fun ChatAutoBackup() {
    val repo: ChatRepository = koinInject()
    val c = com.transitpulse.designsystem.strings.chat
    LaunchedEffect(AppPrefs.chatBackup, AppPrefs.backupFrequency) {
        val me = repo.myId ?: return@LaunchedEffect
        if (AppPrefs.chatBackup && ChatBackup.isDue(me)) runCatching { ChatBackup.run(repo, c) }
    }
}
