package com.transitpulse.designsystem.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.ChatReceipts
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.delay

enum class AttachKind { CAMERA, ALBUM, FILE, LOCATION }

/**
 * 底部输入区：左边 +（展开相机 / 相册 / 文件 / 位置），中间输入框，右边发送或麦克风
 * （输入框没内容 = 麦克风，有内容 = 发送）。点麦克风后输入框变成横向录音条并显示实时波形。
 */
@Composable
internal fun ChatComposer(onSendText: (String) -> Unit, onVoice: (RecordedAudio) -> Unit, onAttach: (AttachKind) -> Unit) {
    val c = strings.chat
    var text by remember { mutableStateOf("") }
    var panel by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val recorder = rememberVoiceRecorder()
    val askMic = rememberPermissionRequest(PermissionKind.MICROPHONE)
    val levels = remember { mutableStateListOf<Float>() }
    var startedAt by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }

    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        startedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
        levels.clear()
        while (recording) {
            levels.add(recorder.level())
            if (levels.size > 60) levels.removeAt(0)
            elapsed = kotlin.time.Clock.System.now().toEpochMilliseconds() - startedAt
            if (elapsed >= 5 * 60_000) { recording = false; recorder.stop()?.let(onVoice) }   // 最长 5 分钟
            delay(70)
        }
    }
    if (denied) PlatformAlert(c.voiceCall, c.micDenied, listOf(AlertAction(c.done))) { denied = false }

    val bar = MaterialTheme.colorScheme.surface
    Column(Modifier.fillMaxWidth().background(bar)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (recording) {
                RoundIcon(AppIcons.Close, c.cancel, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface) {
                    recorder.cancel(); recording = false
                }
                // 录音条：实时波形 + 时长
                Row(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFFFF3B30).copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
                    Waveform(levels.map { (it * 100).toInt() }, Color(0xFFFF3B30), 1f, Modifier.weight(1f).height(26.dp))
                    Text(ChatReceipts.duration(elapsed), style = MaterialTheme.typography.labelMedium)
                }
                RoundIcon(AppIcons.Send, c.send, MaterialTheme.colorScheme.primary, Color.White) {
                    recording = false
                    recorder.stop()?.let(onVoice)
                }
            } else {
                RoundIcon(if (panel) AppIcons.Close else AppIcons.Add, c.more, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface) {
                    panel = !panel
                }
                Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (text.isEmpty()) Text(c.messagePlaceholder, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BasicTextField(text, { text = it.take(4000) }, maxLines = 5,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth())
                }
                if (text.isNotBlank()) RoundIcon(AppIcons.Send, c.send, MaterialTheme.colorScheme.primary, Color.White) {
                    onSendText(text.trim()); text = ""
                } else RoundIcon(AppIcons.Mic, c.previewVoice, MaterialTheme.colorScheme.primary, Color.White) {
                    askMic { ok -> if (ok && recorder.start()) { panel = false; recording = true } else if (!ok) denied = true }
                }
            }
        }
        AnimatedVisibility(panel && !recording, enter = expandVertically(), exit = shrinkVertically()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                AttachOption(AppIcons.Camera, c.camera, Color(0xFF0A84FF)) { panel = false; onAttach(AttachKind.CAMERA) }
                AttachOption(AppIcons.Photo, c.album, Color(0xFF34C759)) { panel = false; onAttach(AttachKind.ALBUM) }
                AttachOption(AppIcons.File, c.file, Color(0xFFFF9F0A)) { panel = false; onAttach(AttachKind.FILE) }
                AttachOption(AppIcons.Location, c.location, Color(0xFFFF375F)) { panel = false; onAttach(AttachKind.LOCATION) }
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, description: String, background: Color, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(background).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun AttachOption(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(6.dp)) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = color, modifier = Modifier.size(28.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
