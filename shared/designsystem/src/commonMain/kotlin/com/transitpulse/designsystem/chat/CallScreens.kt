package com.transitpulse.designsystem.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.transitpulse.core.data.ChatEvent
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.Call
import com.transitpulse.core.model.CallKind
import com.transitpulse.core.model.CallStatus
import com.transitpulse.core.model.ChatReceipts
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.Avatar
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val CallRed = Color(0xFFFF3B30)
private val CallGreen = Color(0xFF34C759)

/**
 * 通话界面（全屏）：
 * - 语音未接通：头像居中 + 名字，底部 挂断 / 接听（去电只有挂断）；
 * - 语音已接通：头像 + 名字，时长 时:分:秒，底部 静音 / 挂断 / 扬声器；
 * - 视频未接通：全屏我方前置画面，底部 挂断 / 接听；
 * - 视频已接通：全屏对方画面，右上角小窗我方画面（点小窗对调、双击全屏画面切换镜头），底部 静音 / 挂断 / 关闭镜头。
 * 信令走数据库 `calls`；音视频由腾讯云 TRTC 承载（[CallMedia]）：去电方发起后即进房，来电方接听后进房，
 * 进房凭证由 Edge Function `trtc-usersig` 签发。桌面版没有 TRTC，界面提示改用手机。
 */
@Composable
internal fun CallScreen(initial: Call, title: String, onClose: () -> Unit) {
    val repo: ChatRepository = koinInject()
    val nav = LocalChatNavigator.current
    val scope = rememberCoroutineScope()
    val c = strings.chat
    var call by remember { mutableStateOf(initial) }
    LaunchedEffect(initial) { if (initial.id == call.id) call = initial }
    var name by remember { mutableStateOf(title) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(initial.kind == CallKind.VIDEO) }
    var cameraOff by remember { mutableStateOf(false) }
    var frontCamera by remember { mutableStateOf(true) }
    var swapped by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(kotlin.time.Clock.System.now().toEpochMilliseconds()) }
    var cameraAllowed by remember { mutableStateOf(false) }
    val askCamera = rememberPermissionRequest(PermissionKind.CAMERA)
    val askMic = rememberPermissionRequest(PermissionKind.MICROPHONE)

    val me = repo.myId
    val outgoing = call.callerId == me
    val video = call.kind == CallKind.VIDEO
    val media = rememberCallMedia()
    val remoteJoined by media.remoteJoined.collectAsState()
    val remoteVideo by media.remoteVideo.collectAsState()
    val mediaFailed by media.failed.collectAsState()
    var credentialFailed by remember { mutableStateOf(false) }

    // 对方名字（来电时标题为空，从同事列表里找）
    LaunchedEffect(call.id) {
        if (name.isBlank()) {
            val peer = if (outgoing) call.calleeId else call.callerId
            name = runCatching { repo.people(call.conversationId) }.getOrDefault(emptyList()).firstOrNull { it.userId == peer }?.fullName.orEmpty()
        }
        askMic { }
        if (video) askCamera { cameraAllowed = it }
    }
    // 状态变化：实时推送 + 每 3 秒兜底查询
    LaunchedEffect(call.id) {
        launch {
            nav?.eventFlow?.collect { e -> if (e is ChatEvent.CallChanged && e.call.id == call.id) call = e.call }
        }
        while (call.status.active) {
            delay(3_000)
            runCatching { repo.call(call.id) }.getOrNull()?.let { call = it }
        }
    }
    // 音视频：去电方响铃时就进房（对方一接听立刻有声音），来电方接听后才进房
    val shouldJoin = media.supported && (if (outgoing) call.status.active else call.status == CallStatus.ACCEPTED)
    LaunchedEffect(call.id, shouldJoin) {
        if (!shouldJoin) return@LaunchedEffect
        runCatching { repo.callCredential(call.id) }
            .onSuccess { media.join(it, video, speaker) }
            .onFailure { credentialFailed = true }
    }
    LaunchedEffect(muted) { media.setMuted(muted) }
    LaunchedEffect(speaker) { media.setSpeaker(speaker) }
    LaunchedEffect(video, cameraAllowed, cameraOff, frontCamera, call.status.active) {
        media.setCamera(video && cameraAllowed && !cameraOff && call.status.active, frontCamera)
    }
    // 结束后立即退出房间，显示结果 1.5 秒再关闭
    LaunchedEffect(call.status) {
        if (!call.status.active) { media.leave(); delay(1_500); onClose() }
    }
    LaunchedEffect(call.status) {
        while (call.status == CallStatus.ACCEPTED) {
            now = kotlin.time.Clock.System.now().toEpochMilliseconds(); delay(500)
        }
    }

    fun hangUp() {
        scope.launch { runCatching { repo.endCall(call.id) } }
        call = call.copy(status = if (call.status == CallStatus.ACCEPTED) CallStatus.ENDED
            else if (outgoing) CallStatus.CANCELLED else CallStatus.DECLINED)
    }
    fun answer() {
        scope.launch { runCatching { repo.answerCall(call.id) }.onSuccess { call = it } }
    }

    val connected = call.status == CallStatus.ACCEPTED
    val ringing = call.status == CallStatus.RINGING
    val statusText = when (call.status) {
        CallStatus.RINGING -> if (outgoing) c.calling else if (video) c.incomingVideo else c.incomingVoice
        CallStatus.ACCEPTED -> ChatReceipts.callClock(now - (call.answeredAt?.toEpochMilliseconds() ?: now))
        CallStatus.DECLINED -> c.callDeclined
        CallStatus.MISSED -> c.callMissed
        CallStatus.CANCELLED -> c.callCancelled
        CallStatus.BUSY -> c.callBusy
        CallStatus.ENDED -> c.callEnded
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF111418))) {
        // ---------- 背景画面 ----------
        if (video) {
            val showSelfFull = !connected || swapped
            Box(Modifier.fillMaxSize().pointerInput(connected) {
                detectTapGestures(onDoubleTap = { if (connected) frontCamera = !frontCamera })
            }) {
                if (showSelfFull) SelfView(media, cameraAllowed && !cameraOff, frontCamera, Modifier.fillMaxSize())
                else RemoteView(media, remoteVideo, name, Modifier.fillMaxSize())
            }
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B3A55), Color(0xFF111418)))))
        }

        // ---------- 顶部：名字（视频）/ 中间：头像 + 名字（语音或视频未接通时的提示） ----------
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (video) {
                Spacer(Modifier.height(24.dp))
                Text(name.ifBlank { "—" }, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Text(statusText, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            } else {
                Spacer(Modifier.weight(0.8f))
                Avatar(name, 120.dp)
                Spacer(Modifier.height(18.dp))
                Text(name.ifBlank { "—" }, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                if (!connected) Text(statusText, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.weight(1f))
            val mediaHint = when {
                !call.status.active -> null
                !media.supported -> c.callMediaUnsupported
                mediaFailed || credentialFailed -> c.callMediaFailed
                connected && !remoteJoined -> c.callConnecting
                else -> null
            }
            if (mediaHint != null) Text(mediaHint, color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 12.dp))
            // 已接通的语音通话：按钮上方显示时长
            if (connected && !video) Text(statusText, color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(bottom = 18.dp))
            Row(Modifier.fillMaxWidth().padding(bottom = 28.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                when {
                    !call.status.active -> {}
                    ringing && !outgoing -> {
                        CallButton(AppIcons.CallEnd, c.hangUp, CallRed, Color.White) { hangUp() }
                        CallButton(if (video) AppIcons.Video else AppIcons.Phone, c.answer, CallGreen, Color.White) { answer() }
                    }
                    ringing -> CallButton(AppIcons.CallEnd, c.hangUp, CallRed, Color.White) { hangUp() }
                    video -> {
                        Toggle(if (muted) AppIcons.MicOff else AppIcons.Mic, c.mute, muted) { muted = !muted }
                        CallButton(AppIcons.CallEnd, c.hangUp, CallRed, Color.White) { hangUp() }
                        Toggle(if (cameraOff) AppIcons.VideoOff else AppIcons.Video, if (cameraOff) c.cameraOn else c.cameraOff, cameraOff) { cameraOff = !cameraOff }
                    }
                    else -> {
                        Toggle(if (muted) AppIcons.MicOff else AppIcons.Mic, c.mute, muted) { muted = !muted }
                        CallButton(AppIcons.CallEnd, c.hangUp, CallRed, Color.White) { hangUp() }
                        Toggle(AppIcons.Speaker, c.speaker, speaker) { speaker = !speaker }
                    }
                }
            }
        }

        // ---------- 视频已接通：右上角小窗，点一下与全屏对调 ----------
        if (video && connected) {
            Box(Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)
                .width(108.dp).height(160.dp).clip(RoundedCornerShape(14.dp)).clickable { swapped = !swapped }) {
                if (swapped) RemoteView(media, remoteVideo, name, Modifier.fillMaxSize())
                else SelfView(media, cameraAllowed && !cameraOff, frontCamera, Modifier.fillMaxSize())
            }
        }
    }
}

/** 我方画面：TRTC 本地预览（桌面版用系统摄像头预览）；关闭镜头或没有权限时显示黑底。 */
@Composable
private fun SelfView(media: CallMedia, on: Boolean, front: Boolean, modifier: Modifier) {
    if (on && media.supported) CallLocalVideo(media, modifier)
    else if (on) CameraPreview(front, modifier)
    else Box(modifier.background(Color(0xFF1C1F24)), contentAlignment = Alignment.Center) {
        Icon(AppIcons.VideoOff, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(36.dp))
    }
}

/** 对方画面：对方镜头开着时显示 TRTC 画面，否则显示对方头像。 */
@Composable
private fun RemoteView(media: CallMedia, hasVideo: Boolean, name: String, modifier: Modifier) {
    if (media.supported && hasVideo) { CallRemoteVideo(media, modifier); return }
    Box(modifier.background(Brush.verticalGradient(listOf(Color(0xFF2B3A55), Color(0xFF111418)))), contentAlignment = Alignment.Center) {
        Avatar(name, 96.dp)
    }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, background: Color, tint: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(68.dp).clip(CircleShape).background(background).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(30.dp))
        }
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Toggle(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) =
    CallButton(icon, label, if (on) Color.White else Color.White.copy(alpha = 0.18f), if (on) Color(0xFF111418) else Color.White, onClick)
