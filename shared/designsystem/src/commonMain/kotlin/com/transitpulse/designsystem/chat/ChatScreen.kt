package com.transitpulse.designsystem.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ChatEvent
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.CHAT_MAX_FILE_BYTES
import com.transitpulse.core.model.CHAT_MAX_VIDEO_MS
import com.transitpulse.core.model.CallKind
import com.transitpulse.core.model.ChatContact
import com.transitpulse.core.model.ChatMessage
import com.transitpulse.core.model.ChatReceipts
import com.transitpulse.core.model.ConversationMember
import com.transitpulse.core.model.DeliveryState
import com.transitpulse.core.model.MessageKind
import com.transitpulse.core.model.NewChatMessage
import com.transitpulse.core.model.toMessage
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.PlatformIconButton
import com.transitpulse.designsystem.strings
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import org.koin.compose.koinInject

private fun mimeOf(name: String, video: Boolean? = null): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "gif" -> "image/gif"; "webp" -> "image/webp"; "heic" -> "image/heic"
        "mp4", "m4v" -> "video/mp4"; "mov" -> "video/quicktime"
        "pdf" -> "application/pdf"; "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"; "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"; "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "txt" -> "text/plain"; "csv" -> "text/csv"; "zip" -> "application/zip"; "wav" -> "audio/wav"; "m4a" -> "audio/mp4"; "mp3" -> "audio/mpeg"
        else -> if (video == true) "video/mp4" else "application/octet-stream"
    }
}

private sealed interface Overlay {
    data object Camera : Overlay
    data object Album : Overlay
    data object Location : Overlay
    class FileReady(val name: String, val bytes: ByteArray) : Overlay
    data object Info : Overlay
    class ImageViewer(val message: ChatMessage) : Overlay
}

/**
 * 聊天窗：左上返回、居中对方名称、右上语音 / 视频通话；讯息气泡（含送达 / 已读勾勾）；底部输入区。
 */
@Composable
internal fun ChatScreen(chat: OpenChat, onBack: () -> Unit) {
    val repo: ChatRepository = koinInject()
    val nav = LocalChatNavigator.current
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    val me = repo.myId.orEmpty()
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var members by remember { mutableStateOf<List<ConversationMember>>(emptyList()) }
    var contacts by remember { mutableStateOf<Map<String, ChatContact>>(emptyMap()) }
    var loadedAll by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val outbox by repo.outbox.collectAsState()
    val listState = rememberLazyListState()

    suspend fun refresh() {
        runCatching {
            messages = repo.messages(chat.conversationId)
            members = repo.members(chat.conversationId)
            repo.markRead(chat.conversationId)
            members = repo.members(chat.conversationId)
        }.onFailure { error = it.toUserMessage(t) }
        loaded = true
    }

    LaunchedEffect(chat.conversationId) {
        runCatching { contacts = repo.people(chat.conversationId).associateBy { it.userId } }
        refresh()
    }
    // 实时：新讯息 / 实时位置更新 / 对方已收到、已读
    LaunchedEffect(chat.conversationId, nav) {
        nav?.eventFlow?.collect { e ->
            when (e) {
                is ChatEvent.Message -> if (e.message.conversationId == chat.conversationId) {
                    val m = e.message
                    messages = (messages.filterNot { it.id == m.id } + m).sortedBy { it.createdAt }
                    if (m.senderId != me) runCatching { repo.markRead(chat.conversationId) }
                }
                is ChatEvent.Receipt -> if (e.member.conversationId == chat.conversationId) {
                    members = members.filterNot { it.userId == e.member.userId } + e.member
                }
                is ChatEvent.CallChanged -> {}
            }
        }
    }

    // 已发出的 + 本机待发的（时钟）
    val pending = outbox.filter { it.message.conversationId == chat.conversationId && messages.none { m -> m.id == it.message.id } }
    val all: List<Pair<ChatMessage, DeliveryState>> =
        messages.map { m -> m to if (m.senderId == me) ChatReceipts.state(m, members, me) else DeliveryState.READ } +
            pending.map { it.message.toMessage(null) to if (it.failed) DeliveryState.FAILED else DeliveryState.PENDING }
    LaunchedEffect(all.size) { if (all.isNotEmpty()) listState.animateScrollToItem(0) }

    fun send(m: NewChatMessage, bytes: ByteArray? = null) = repo.send(m, bytes)
    fun base(kind: MessageKind, id: String = repo.newId()) = NewChatMessage(id = id, conversationId = chat.conversationId, senderId = me, kind = kind)

    fun sendAttachment(kind: MessageKind, bytes: ByteArray, name: String, mime: String, caption: String?, w: Int = 0, h: Int = 0, durationMs: Long = 0, waveform: List<Int>? = null) {
        if (bytes.size > CHAT_MAX_FILE_BYTES) { notice = c.fileTooLarge; return }
        val id = repo.newId()
        send(base(kind, id).copy(
            body = caption?.takeIf { it.isNotBlank() },
            attachmentPath = repo.attachmentPath(chat.conversationId, id, name),
            attachmentName = name, attachmentSize = bytes.size.toLong(), attachmentMime = mime,
            width = w.takeIf { it > 0 }, height = h.takeIf { it > 0 },
            durationMs = durationMs.takeIf { it > 0 }?.toInt(), waveform = waveform,
        ), bytes)
    }

    val filePicker = rememberFilePickerLauncher(type = FileKitType.File()) { file: PlatformFile? ->
        file ?: return@rememberFilePickerLauncher
        scope.launch {
            if (file.size() > CHAT_MAX_FILE_BYTES) { notice = c.fileTooLarge; return@launch }
            overlay = Overlay.FileReady(file.name, file.readBytes())
        }
    }
    // 桌面没有系统照片库：相册改用多选图片 / 视频文件
    val desktopAlbum = rememberFilePickerLauncher(type = FileKitType.ImageAndVideo, mode = FileKitMode.Multiple(maxItems = 10)) { files ->
        files ?: return@rememberFilePickerLauncher
        scope.launch {
            files.forEach { f ->
                if (f.size() > CHAT_MAX_FILE_BYTES) { notice = c.fileTooLarge; return@forEach }
                val name = f.name
                val mime = mimeOf(name)
                sendAttachment(if (mime.startsWith("video")) MessageKind.VIDEO else MessageKind.IMAGE, f.readBytes(), name, mime, null)
            }
        }
    }
    val library = rememberMediaLibrary()
    val askCamera = rememberPermissionRequest(PermissionKind.CAMERA)
    notice?.let { PlatformAlert(chat.title, it, listOf(AlertAction(c.done))) { notice = null } }

    // ---------- 全屏覆盖层 ----------
    when (val o = overlay) {
        Overlay.Camera -> { ChatCameraView(CHAT_MAX_VIDEO_MS, onCaptured = { m ->
            overlay = null
            if (m.isVideo) sendAttachment(MessageKind.VIDEO, m.bytes, "video-${Clock.System.now().toEpochMilliseconds()}.mp4", "video/mp4", null, durationMs = m.durationMs)
            else sendAttachment(MessageKind.IMAGE, m.bytes, "photo-${Clock.System.now().toEpochMilliseconds()}.jpg", "image/jpeg", null, m.width, m.height)
        }, onClose = { overlay = null }); return }
        Overlay.Album -> { AlbumScreen(onClose = { overlay = null }) { picked, caption ->
            overlay = null
            picked.forEachIndexed { i, p ->
                // 配文附在最后一项
                sendAttachment(if (p.isVideo) MessageKind.VIDEO else MessageKind.IMAGE, p.bytes, p.fileName, p.mime,
                    caption.takeIf { i == picked.lastIndex }, p.width, p.height, p.durationMs)
            }
        }; return }
        Overlay.Location -> { LocationSheet(
            onClose = { overlay = null },
            onSendLocation = { lat, lng, place -> overlay = null; send(base(MessageKind.LOCATION).copy(lat = lat, lng = lng, placeName = place)) },
            onShareLive = { lat, lng, minutes ->
                overlay = null
                val m = base(MessageKind.LIVE_LOCATION).copy(lat = lat, lng = lng, liveUntil = Clock.System.now() + minutes.minutes)
                send(m)
                nav?.startLiveShare(m.id, m.liveUntil!!)
            },
        ); return }
        is Overlay.FileReady -> { FileSendSheet(o.name, o.bytes.size.toLong(), onCancel = { overlay = null }) { caption ->
            overlay = null
            val mime = mimeOf(o.name)
            val kind = when {
                mime.startsWith("image/") && mime != "image/heic" -> MessageKind.IMAGE
                mime.startsWith("video/") -> MessageKind.VIDEO
                else -> MessageKind.FILE
            }
            sendAttachment(kind, o.bytes, o.name, mime, caption)
        }; return }
        is Overlay.ImageViewer -> {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { overlay = null }, contentAlignment = Alignment.Center) {
                AttachmentImage(o.message, Modifier.fillMaxWidth(), ContentScale.Fit)
                IconButton(onClick = { overlay = null }, modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Icon(AppIcons.Close, c.back, tint = Color.White)
                }
            }
            return
        }
        Overlay.Info -> { ChatInfoScreen(chat, onBack = { overlay = null }, onLeft = { overlay = null; onBack() }); return }
        null -> {}
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        fun call(kind: CallKind) {
            if (chat.isGroup) { notice = c.groupCallUnsupported; return }
            scope.launch {
                runCatching { repo.startCall(chat.conversationId, kind) }
                    .onSuccess { nav?.showCall(it, chat.title) }
                    .onFailure { notice = it.toUserMessage(t) }
            }
        }
        if (com.transitpulse.designsystem.hasNativeNavBar) {
            // iOS：系统原生标题栏（返回、名称、通话与聊天信息按钮都由系统绘制）
            val title = if (chat.isGroup) "${chat.title} (${members.size.takeIf { it > 0 } ?: chat.memberCount})" else chat.title
            com.transitpulse.designsystem.PageHeader(title, onBack) {
                if (!chat.isSupport) {
                    PlatformIconButton("phone.fill", AppIcons.Phone, c.voiceCall, { call(CallKind.VOICE) })
                    PlatformIconButton("video.fill", AppIcons.Video, c.videoCall, { call(CallKind.VIDEO) })
                    PlatformIconButton("info.circle", AppIcons.Group, c.chatInfo, { overlay = Overlay.Info })
                }
            }
        } else
        // 标题栏：返回 / 居中名称 / 语音、视频通话
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 110.dp)
                .clickable(enabled = !chat.isSupport) { overlay = Overlay.Info }) {
                Text(chat.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (chat.isGroup) Text(c.groupMembers(members.size.takeIf { it > 0 } ?: chat.memberCount), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) { Icon(AppIcons.Back, c.back) }
            if (!chat.isSupport) Row(Modifier.align(Alignment.CenterEnd)) {
                PlatformIconButton("phone.fill", AppIcons.Phone, c.voiceCall, { call(CallKind.VOICE) })
                PlatformIconButton("video.fill", AppIcons.Video, c.videoCall, { call(CallKind.VIDEO) })
            }
        }
        HorizontalDivider(thickness = 0.5.dp)
        ErrorText(error)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, reverseLayout = true) {
            val reversed = all.asReversed()
            items(reversed.size, key = { reversed[it].first.id }) { i ->
                val (m, state) = reversed[i]
                val mine = m.senderId == me
                val prev = reversed.getOrNull(i + 1)?.first
                MessageBubble(
                    m, mine,
                    senderName = contacts[m.senderId]?.fullName,
                    myName = c.you,
                    showSender = chat.isGroup && prev?.senderId != m.senderId,
                    state = state,
                    onRetry = { repo.retry() },
                    onOpenImage = { overlay = Overlay.ImageViewer(it) },
                    onStopLive = { msg -> scope.launch { runCatching { repo.stopLiveLocation(msg.id) }; nav?.stopLiveShare(msg.id); refresh() } },
                )
            }
            if (loaded && all.isEmpty()) item {
                Text(c.emptyChat, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(32.dp))
            }
            if (loaded && !loadedAll && messages.size >= 50) item {
                TextButton(onClick = {
                    scope.launch {
                        val older = runCatching { repo.messages(chat.conversationId, before = messages.first().createdAt) }.getOrDefault(emptyList())
                        if (older.isEmpty()) loadedAll = true else messages = older + messages
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(c.earlier) }
            }
        }
        Box(Modifier.windowInsetsPadding(WindowInsets.ime)) {
            ChatComposer(
                onSendText = { text -> send(base(MessageKind.TEXT).copy(body = text)) },
                onVoice = { a ->
                    sendAttachment(MessageKind.AUDIO, a.bytes, "voice-${Clock.System.now().toEpochMilliseconds()}.wav", "audio/wav", null,
                        durationMs = a.durationMs, waveform = ChatReceipts.downsample(a.levels))
                },
                onAttach = { kind ->
                    when (kind) {
                        AttachKind.CAMERA -> if (hasChatCamera) askCamera { ok -> if (ok) overlay = Overlay.Camera else notice = c.cameraDenied }
                                             else desktopAlbum.launch()
                        AttachKind.ALBUM -> if (library.available) overlay = Overlay.Album else desktopAlbum.launch()
                        AttachKind.FILE -> filePicker.launch()
                        AttachKind.LOCATION -> overlay = Overlay.Location
                    }
                },
            )
        }
    }
}
