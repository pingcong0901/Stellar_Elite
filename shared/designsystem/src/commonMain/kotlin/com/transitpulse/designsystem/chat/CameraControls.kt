package com.transitpulse.designsystem.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.chat
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.strings

/**
 * 快门：轻点 = 拍照；按住 = 录像，松开结束（[progress] 0–1 为录像进度，画在外圈）。
 */
@Composable
fun ShutterButton(recording: Boolean, progress: Float, onTap: () -> Unit, onHoldStart: () -> Unit, onHoldEnd: () -> Unit, modifier: Modifier = Modifier) {
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onHoldStart)
    val end by rememberUpdatedState(onHoldEnd)
    Box(
        modifier.size(84.dp).pointerInput(Unit) {
            detectTapGestures(
                onTap = { tap() },
                onLongPress = { start() },
                onPress = { tryAwaitRelease(); end() },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(84.dp)) {
            drawCircle(Color.White.copy(alpha = 0.35f), radius = size.minDimension / 2)
            if (recording) drawArc(Color(0xFFFF3B30), -90f, 360f * progress, false,
                topLeft = Offset(4f, 4f), size = Size(size.width - 8f, size.height - 8f), style = Stroke(width = 8f))
        }
        Box(Modifier.size(if (recording) 40.dp else 64.dp).clip(if (recording) androidx.compose.foundation.shape.RoundedCornerShape(10.dp) else CircleShape)
            .background(if (recording) Color(0xFFFF3B30) else Color.White))
    }
}

/** 相机左上角关闭。 */
@Composable
fun CameraCloseButton(onClose: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClose, modifier = modifier.padding(8.dp).size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))) {
        Icon(AppIcons.Close, strings.chat.cancel, tint = Color.White)
    }
}

/** 拍完后底部两个按钮：取消、发送。 */
@Composable
fun CaptureConfirmBar(onCancel: () -> Unit, onSend: () -> Unit, modifier: Modifier = Modifier) {
    val c = strings.chat
    Row(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Button(onClick = onCancel, colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.2f), contentColor = Color.White)) { Text(c.cancel) }
        Button(onClick = onSend) { Text(c.send) }
    }
}
