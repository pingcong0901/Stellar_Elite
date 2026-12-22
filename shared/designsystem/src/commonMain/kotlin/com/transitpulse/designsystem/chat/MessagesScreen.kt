package com.transitpulse.designsystem.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.ChatStrings
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.ConversationSummary
import com.transitpulse.core.model.MessageKind
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.Avatar
import com.transitpulse.designsystem.BottomBarSpacer
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.LocalBottomBarInset
import com.transitpulse.designsystem.MenuAction
import com.transitpulse.designsystem.NotificationsScreen
import com.transitpulse.designsystem.PageHeader
import com.transitpulse.designsystem.PlatformMenuButton
import com.transitpulse.designsystem.PlatformIconButton
import com.transitpulse.designsystem.PlatformSegmented
import com.transitpulse.designsystem.RowDivider
import com.transitpulse.designsystem.SearchField
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import org.koin.compose.koinInject

/** 列表与气泡里的时间：今天 = 时:分，昨天，其余 = 月/日（跨年加年份）。 */
internal fun ChatStrings.timeLabel(at: Instant?): String {
    if (at == null) return ""
    val tz = TimeZone.currentSystemDefault()
    val t = at.toLocalDateTime(tz)
    val today = Clock.System.now().toLocalDateTime(tz).date
    fun two(v: Int) = v.toString().padStart(2, '0')
    return when {
        t.date == today -> "${two(t.hour)}:${two(t.minute)}"
        t.date.toEpochDays() == today.toEpochDays() - 1 -> yesterday
        t.year == today.year -> "${t.month.ordinal + 1}/${t.day}"
        else -> "${t.year}/${t.month.ordinal + 1}/${t.day}"
    }
}

internal fun ChatStrings.preview(kind: MessageKind?, body: String?, callKind: String? = null): String = when (kind) {
    null -> ""
    MessageKind.TEXT -> body.orEmpty()
    MessageKind.IMAGE -> previewPhoto + (body?.let { " $it" } ?: "")
    MessageKind.VIDEO -> previewVideo + (body?.let { " $it" } ?: "")
    MessageKind.AUDIO -> previewVoice
    MessageKind.FILE -> previewFile + (body?.let { " $it" } ?: "")
    MessageKind.LOCATION -> previewLocation
    MessageKind.LIVE_LOCATION -> previewLiveLocation
    MessageKind.CALL -> if (callKind == "video") previewVideoCall else previewVoiceCall
}

/**
 * 讯息页：右上角铃铛（全部通知，含官方通知）、搜索框、原生筛选栏（全部 / 已读 / 未读）、聊天列表（无卡片），
 * 右下角（底部栏右上方）圆形 + 弹出“新建聊天 / 新建群聊”。
 */
@Composable
fun MessagesScreen(onChanged: () -> Unit = {}, platform: Boolean = false) {
    val repo: ChatRepository = koinInject()
    val nav = LocalChatNavigator.current
    val t = strings
    val c = t.chat
    var list by remember { mutableStateOf<List<ConversationSummary>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    var showNotifications by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<Boolean?>(null) }   // false = 新建聊天，true = 新建群聊
    var showReports by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val version = nav?.listVersion ?: 0

    suspend fun reload() {
        runCatching { repo.conversations() }
            .onSuccess { list = it; error = null; onChanged() }
            .onFailure { error = it.toUserMessage(t) }
        loaded = true
    }
    // 进入页面加载一次，之后每 20 秒刷新
    com.transitpulse.designsystem.AutoRefresh(20_000, version) { reload() }

    if (showReports) { ReportsScreen { showReports = false }; return }
    if (showNotifications) { NotificationsScreen(onBack = { showNotifications = false }, onChanged = onChanged); return }
    picker?.let { group ->
        NewChatScreen(group, onBack = { picker = null }) { chat -> picker = null; nav?.openChat(chat) }
        return
    }

    // 用户：官方客服固定置顶（不进下面的列表）；平台管理员：列表就是全部客服会话
    val supportChat = if (platform) null else list.firstOrNull { it.isSupport }
    fun openSupport() {
        scope.launch {
            runCatching { supportChat?.id ?: repo.supportChat() }
                .onSuccess { nav?.openChat(OpenChat(it, c.support, false, isSupport = true)) }
                .onFailure { error = it.toUserMessage(t) }
        }
    }
    val shown = list.filter { s ->
        (platform || !s.isSupport) &&
        (filter == 0 || (filter == 1 && s.unread == 0L) || (filter == 2 && s.unread > 0)) &&
            (query.isBlank() || s.displayName.contains(query.trim(), ignoreCase = true) || s.lastBody.orEmpty().contains(query.trim(), ignoreCase = true))
    }

    Box(Modifier.fillMaxSize()) {
        // 玻璃标题栏：搜索与筛选放在列表顶部，随列表一起滚到标题栏下面
        com.transitpulse.designsystem.GlassPage(if (platform) c.supportInbox else c.messages, actions = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (platform) PlatformIconButton("flag", AppIcons.Flag, c.reports, { showReports = true })
                    com.transitpulse.designsystem.NotificationBell(c.notifications) { showNotifications = true }
                }
            }) { top ->
            com.transitpulse.designsystem.RefreshableBox({ reload() }, Modifier.fillMaxSize(), indicatorTop = top) {
            LazyColumn(Modifier.fillMaxSize().widthIn(max = 900.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top)) {
                item(key = "filters") {
                    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SearchField(query, { query = it }, c.searchChats)
                        PlatformSegmented(listOf(c.all, c.read, c.unread), filter, { filter = it })
                        ErrorText(error)
                    }
                }
                if (!platform && query.isBlank() && filter != 1) item {
                    SupportRow(supportChat, c, ::openSupport)
                    RowDivider()
                }
                if (loaded && shown.isEmpty()) item {
                    Text(if (platform) c.supportInboxEmpty else if (list.isEmpty()) c.noChats else c.noResults, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp))
                }
                items(shown, key = { it.id }) { s ->
                    ConversationRow(s, c, repo.myId) { nav?.openChat(OpenChat(s.id, s.displayName, s.isGroup, s.memberCount, isSupport = s.isSupport)) }
                    RowDivider()
                }
                item { Spacer(Modifier.height(72.dp)); BottomBarSpacer() }
            }
            }
        }
        if (!platform) PlatformMenuButton("plus", AppIcons.Add, c.newChat, listOf(
            MenuAction(c.newChat, "bubble.left") { picker = false },
            MenuAction(c.newGroup, "person.3") { picker = true },
        ), circle = true, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = LocalBottomBarInset.current + 16.dp))
    }
}

@Composable
private fun ConversationRow(s: ConversationSummary, c: ChatStrings, me: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(s.displayName, 48.dp, group = s.isGroup)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.displayName + if (s.isGroup) " (${s.memberCount})" else "", fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(c.timeLabel(s.lastMessageAt), style = MaterialTheme.typography.labelSmall,
                    color = if (s.unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val who = when {
                    s.lastKind == null -> ""
                    s.lastSenderId == me -> c.you + "："
                    s.isGroup && s.lastSenderName != null -> s.lastSenderName + "："
                    else -> ""
                }
                Text(who + c.preview(s.lastKind, s.lastBody), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (s.unread > 0) Box(Modifier.padding(start = 8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 7.dp, vertical = 2.dp)) {
                    Text(if (s.unread > 99) "99+" else s.unread.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
