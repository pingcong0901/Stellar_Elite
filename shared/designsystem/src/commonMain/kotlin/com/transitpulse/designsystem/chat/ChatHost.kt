package com.transitpulse.designsystem.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.transitpulse.core.data.ChatEvent
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.model.Call
import com.transitpulse.core.model.CallStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** 打开的聊天窗。 */
data class OpenChat(val conversationId: String, val title: String, val isGroup: Boolean, val memberCount: Int = 2, val isSupport: Boolean = false)

/** 聊天与通话的全屏导航（盖住底部栏），以及全局实时事件。 */
class ChatNavigator internal constructor() {
    var open by mutableStateOf<OpenChat?>(null)
    /** 进行中的通话（来电或去电）；[callTitle] 为对方名字。 */
    var call by mutableStateOf<Call?>(null)
    var callTitle by mutableStateOf("")
    /** 讯息页需要刷新时递增。 */
    var listVersion by mutableIntStateOf(0)
    internal val events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 64)
    val eventFlow: SharedFlow<ChatEvent> get() = events.asSharedFlow()

    /** 我正在共享的实时位置：讯息 id → 结束时间。 */
    var liveShares by mutableStateOf<Map<String, kotlin.time.Instant>>(emptyMap())

    fun openChat(chat: OpenChat) { open = chat }
    fun startLiveShare(messageId: String, until: kotlin.time.Instant) { liveShares = liveShares + (messageId to until) }
    fun stopLiveShare(messageId: String) { liveShares = liveShares - messageId }
    fun showCall(c: Call, title: String) { call = c; callTitle = title }
}

val LocalChatNavigator = staticCompositionLocalOf<ChatNavigator?> { null }

/**
 * 包住各端的底部五页：打开聊天窗 / 通话时全屏显示（iOS 原生底部栏是覆盖层，所以不同时显示）。
 * 同时负责：订阅实时事件、收到讯息时回报“已送达”、接收来电。
 */
@Composable
fun ChatHost(content: @Composable () -> Unit) {
    val repo: ChatRepository = koinInject()
    val nav = remember { ChatNavigator() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    ChatAutoBackup()

    // 关闭“同步讯息”时服务器送达 24 小时后删除：启动时把最近的讯息与附件存到本机
    // 先存本机再回报“已送达”（服务器以送达时间计算删除）
    LaunchedEffect(Unit) {
        if (!com.transitpulse.designsystem.AppPrefs.syncMessages) runCatching { repo.saveAllToDevice(attachments = true, maxPerChat = 200) }
        runCatching { repo.markDelivered() }
    }

    LaunchedEffect(Unit) {
        launch {
            // 实时连接偶尔断开：断开后 5 秒重连
            while (true) {
                runCatching {
                    repo.events().collect { e ->
                        nav.events.tryEmit(e)
                        when (e) {
                            is ChatEvent.Message -> {
                                repo.keepLocally(listOf(e.message))
                                if (e.message.senderId != repo.myId) {
                                    runCatching { repo.markDelivered() }
                                    if (!com.transitpulse.designsystem.AppPrefs.syncMessages) scope.launch { repo.keepAttachment(e.message) }
                                }
                                nav.listVersion++
                            }
                            is ChatEvent.CallChanged -> {
                                val c = e.call
                                if (c.calleeId == repo.myId && c.status == CallStatus.RINGING && nav.call == null) nav.showCall(c, "")
                                if (nav.call?.id == c.id) nav.call = c
                            }
                            is ChatEvent.Receipt -> {}
                        }
                    }
                }
                delay(5_000)
            }
        }
        // 兜底：实时推送没到时每 8 秒查一次来电
        while (true) {
            if (nav.call == null) runCatching { repo.incomingCall() }.getOrNull()?.let { nav.showCall(it, "") }
            delay(8_000)
        }
    }

    // 共享实时位置期间持续上报（离开聊天窗也继续，到期或停止后结束）
    var lastPush by remember { mutableStateOf(0L) }
    com.transitpulse.designsystem.LocationUpdates(active = nav.liveShares.isNotEmpty(), onFix = { fix ->
        val now = kotlin.time.Clock.System.now()
        val nowMs = now.toEpochMilliseconds()
        nav.liveShares = nav.liveShares.filterValues { it > now }
        if (nowMs - lastPush >= 10_000) {
            lastPush = nowMs
            val ids = nav.liveShares.keys.toList()
            scope.launch { ids.forEach { id -> if (runCatching { repo.updateLiveLocation(id, fix.lat, fix.lng) }.getOrDefault(true) == false) nav.stopLiveShare(id) } }
        }
    }, onDenied = {})

    CompositionLocalProvider(LocalChatNavigator provides nav) {
        val call = nav.call
        val open = nav.open
        when {
            call != null -> CallScreen(call, nav.callTitle) { nav.call = null }
            open != null -> ChatScreen(open) { nav.open = null; nav.listVersion++ }
            else -> content()
        }
    }
}
