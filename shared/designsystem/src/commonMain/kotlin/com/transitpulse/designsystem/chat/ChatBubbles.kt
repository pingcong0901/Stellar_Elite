package com.transitpulse.designsystem.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.CallStatus
import com.transitpulse.core.model.ChatMessage
import com.transitpulse.core.model.ChatReceipts
import com.transitpulse.core.model.DeliveryState
import com.transitpulse.core.model.MessageKind
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.Avatar
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import org.koin.compose.koinInject

private val ReadBlue = Color(0xFF34B7F1)

/** 时钟 / 1 勾 / 2 勾 / 蓝色 2 勾。 */
@Composable
internal fun DeliveryTicks(state: DeliveryState, tint: Color) {
    val (icon, color) = when (state) {
        DeliveryState.PENDING, DeliveryState.FAILED -> AppIcons.Clock to tint
        DeliveryState.SENT -> AppIcons.Check to tint
        DeliveryState.DELIVERED -> AppIcons.DoubleCheck to tint
        DeliveryState.READ -> AppIcons.DoubleCheck to ReadBlue
    }
    Icon(icon, null, tint = color, modifier = Modifier.size(15.dp))
}

private fun clock(m: ChatMessage): String {
    val at = m.createdAt ?: Clock.System.now()
    val t = at.toLocalDateTime(TimeZone.currentSystemDefault())
    return t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')
}

/** 一条讯息：左边对方头像 + 气泡，右边我方气泡 + 头像；气泡右下角为时间与勾勾。 */
@Composable
internal fun MessageBubble(
    m: ChatMessage,
    mine: Boolean,
    senderName: String?,
    myName: String?,
    showSender: Boolean,
    state: DeliveryState,
    onRetry: () -> Unit,
    onOpenImage: (ChatMessage) -> Unit,
    onStopLive: (ChatMessage) -> Unit,
) {
    val c = strings.chat
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bubble = if (mine) MaterialTheme.colorScheme.primary else if (dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EB)
    val onBubble = if (mine) Color.White else MaterialTheme.colorScheme.onSurface
    val meta = onBubble.copy(alpha = 0.7f)

    if (m.kind == MessageKind.CALL) { CallLogRow(m, mine); return }

    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
        if (!mine) { Avatar(senderName, 32.dp); Spacer(Modifier.width(6.dp)) }
        Column(Modifier.widthIn(max = 290.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (showSender && !mine && senderName != null) Text(senderName, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp, bottom = 2.dp))
            val media = m.kind == MessageKind.IMAGE || m.kind == MessageKind.VIDEO || m.kind == MessageKind.LOCATION || m.kind == MessageKind.LIVE_LOCATION
            Column(Modifier.clip(RoundedCornerShape(18.dp)).background(bubble).padding(if (media) 4.dp else 10.dp)) {
                BubbleContent(m, mine, onBubble, onOpenImage, onStopLive)
                Row(Modifier.align(Alignment.End).padding(top = 2.dp, end = if (media) 6.dp else 0.dp, bottom = if (media) 2.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(clock(m), style = MaterialTheme.typography.labelSmall, color = meta)
                    // 对方的讯息：我正在看 = 已读（蓝色 2 勾）
                    DeliveryTicks(if (mine) state else DeliveryState.READ, meta)
                }
            }
            if (mine && state == DeliveryState.FAILED) TextButton(onClick = onRetry) {
                Text(c.failed, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (mine) { Spacer(Modifier.width(6.dp)); Avatar(myName, 32.dp) }
    }
}

@Composable
private fun BubbleContent(m: ChatMessage, mine: Boolean, onBubble: Color, onOpenImage: (ChatMessage) -> Unit, onStopLive: (ChatMessage) -> Unit) {
    val c = strings.chat
    when (m.kind) {
        MessageKind.TEXT -> Text(m.body.orEmpty(), color = onBubble)
        MessageKind.IMAGE -> {
            AttachmentImage(m, Modifier.width(240.dp).clip(RoundedCornerShape(14.dp)).clickable { onOpenImage(m) })
            m.body?.let { Text(it, color = onBubble, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) }
        }
        MessageKind.VIDEO -> {
            val open = rememberAttachmentOpener()
            val repo: ChatRepository = koinInject()
            val scope = rememberCoroutineScope()
            var loading by remember { mutableStateOf(false) }
            Box(Modifier.width(240.dp).aspectRatio(16f / 10f).clip(RoundedCornerShape(14.dp)).background(Color.Black).clickable(enabled = !loading) {
                val path = m.attachmentPath ?: return@clickable
                loading = true
                scope.launch { runCatching { open(repo.download(path), m.attachmentName ?: "video.mp4", m.attachmentMime) }; loading = false }
            }, contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                else Box(Modifier.size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Play, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                m.durationMs?.let { Text(ChatReceipts.duration(it.toLong()), color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)) }
            }
            m.body?.let { Text(it, color = onBubble, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) }
        }
        MessageKind.AUDIO -> VoiceContent(m, onBubble)
        MessageKind.FILE -> FileContent(m, onBubble)
        MessageKind.LOCATION, MessageKind.LIVE_LOCATION -> LocationContent(m, mine, onBubble, onStopLive)
        MessageKind.CALL -> {}
    }
}

/** 下载并显示图片附件（内存缓存）。 */
@Composable
internal fun AttachmentImage(m: ChatMessage, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val repo: ChatRepository = koinInject()
    val path = m.attachmentPath
    var img by remember(path) { mutableStateOf<ImageBitmap?>(path?.let { repo.cached(it) }?.let(::decodeImage)) }
    LaunchedEffect(path) { if (img == null && path != null) img = runCatching { decodeImage(repo.download(path)) }.getOrNull() }
    val ratio = if ((m.width ?: 0) > 0 && (m.height ?: 0) > 0) (m.width!!.toFloat() / m.height!!).coerceIn(0.5f, 2f)
                else img?.let { (it.width.toFloat() / it.height).coerceIn(0.5f, 2f) } ?: 1.33f
    Box(modifier.aspectRatio(ratio).background(Color.Gray.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
        img?.let { Image(it, null, contentScale = contentScale, modifier = Modifier.matchParentSize()) }
            ?: CircularProgressIndicator(modifier = Modifier.size(24.dp))
    }
}

/** 波形柱状图；[progress] 0–1 已播放部分用实色。 */
@Composable
internal fun Waveform(bars: List<Int>, color: Color, progress: Float, modifier: Modifier) {
    Canvas(modifier) {
        val list = bars.ifEmpty { List(32) { 20 } }
        val gap = 2.dp.toPx()
        val w = ((size.width - gap * (list.size - 1)) / list.size).coerceAtLeast(1.5f)
        list.forEachIndexed { i, v ->
            val h = (size.height * (v.coerceIn(6, 100) / 100f))
            val x = i * (w + gap)
            val played = (i + 0.5f) / list.size <= progress
            drawRoundRect(if (played) color else color.copy(alpha = 0.4f), Offset(x, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

@Composable
private fun VoiceContent(m: ChatMessage, onBubble: Color) {
    val repo: ChatRepository = koinInject()
    val player = rememberAudioPlayer()
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    val total = (m.durationMs ?: 0).toLong()
    LaunchedEffect(playing) {
        while (playing) { position = player.positionMs(); delay(80) }
        position = 0
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(220.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(onBubble.copy(alpha = 0.15f)).clickable {
            if (playing) { player.stop(); playing = false }
            else m.attachmentPath?.let { path ->
                scope.launch {
                    runCatching { repo.download(path) }.onSuccess { bytes -> playing = true; player.play(bytes) { playing = false } }
                }
            }
        }, contentAlignment = Alignment.Center) {
            Icon(if (playing) AppIcons.Pause else AppIcons.Play, null, tint = onBubble, modifier = Modifier.size(20.dp))
        }
        Waveform(m.waveform.orEmpty(), onBubble, if (total > 0) position.toFloat() / total else 0f, Modifier.weight(1f).height(28.dp))
        Text(ChatReceipts.duration(if (playing) position else total), style = MaterialTheme.typography.labelSmall, color = onBubble)
    }
}

@Composable
private fun FileContent(m: ChatMessage, onBubble: Color) {
    val repo: ChatRepository = koinInject()
    val open = rememberAttachmentOpener()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(min = 200.dp)) {
        Row(Modifier.clickable(enabled = !loading) {
            val path = m.attachmentPath ?: return@clickable
            loading = true
            scope.launch { runCatching { open(repo.download(path), m.attachmentName ?: "file", m.attachmentMime) }; loading = false }
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(onBubble.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator(color = onBubble, modifier = Modifier.size(20.dp))
                else Icon(AppIcons.File, null, tint = onBubble)
            }
            Column(Modifier.widthIn(max = 200.dp)) {
                Text(m.attachmentName ?: "file", color = onBubble, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                m.attachmentSize?.let { Text(ChatReceipts.size(it), color = onBubble.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall) }
            }
        }
        m.body?.let { Text(it, color = onBubble, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun LocationContent(m: ChatMessage, mine: Boolean, onBubble: Color, onStopLive: (ChatMessage) -> Unit) {
    val c = strings.chat
    val uri = LocalUriHandler.current
    val repo: ChatRepository = koinInject()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val language = strings.language.code
    val lat = m.lat ?: return
    val lng = m.lng ?: return
    var img by remember(lat, lng) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(lat, lng, dark) { img = runCatching { decodeImage(repo.mapImage(lat, lng, 480, 300, dark, language)) }.getOrNull() }
    val live = m.kind == MessageKind.LIVE_LOCATION
    val active = m.liveActive(Clock.System.now())
    Column(Modifier.width(240.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(14.dp)).background(Color.Gray.copy(alpha = 0.2f))
            .clickable { uri.openUri("https://www.google.com/maps/search/?api=1&query=$lat,$lng") }, contentAlignment = Alignment.Center) {
            img?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
                ?: Icon(AppIcons.Location, null, tint = Color.Red)
        }
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Text(when { !live -> m.placeName ?: c.location; active -> c.liveSharing; else -> c.liveEnded },
                color = onBubble, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (live && active) m.liveUntil?.let {
                val t = it.toLocalDateTime(TimeZone.currentSystemDefault())
                Text(c.liveUntil(t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')),
                    color = onBubble.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            }
            if (live && active && mine) TextButton(onClick = { onStopLive(m) }) { Text(c.stopSharing, color = onBubble) }
        }
    }
}

/** 通话记录（居中的小提示）。 */
@Composable
private fun CallLogRow(m: ChatMessage, mine: Boolean) {
    val c = strings.chat
    val video = m.meta("call_kind") == "video"
    val status = m.meta("status")?.let { s -> CallStatus.entries.firstOrNull { it.name.equals(s, ignoreCase = true) } }
    val text = (if (video) c.videoCall else c.voiceCall) + " · " + when (status) {
        CallStatus.ENDED -> c.callDuration(ChatReceipts.callClock((m.durationMs ?: 0).toLong()))
        CallStatus.DECLINED -> c.callDeclined
        CallStatus.MISSED -> c.callMissed
        CallStatus.CANCELLED -> c.callCancelled
        CallStatus.BUSY -> c.callBusy
        else -> ""
    } + "  " + clock(m)
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(if (video) AppIcons.Video else AppIcons.Phone, null, modifier = Modifier.size(14.dp),
                tint = if (status == CallStatus.MISSED && !mine) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
