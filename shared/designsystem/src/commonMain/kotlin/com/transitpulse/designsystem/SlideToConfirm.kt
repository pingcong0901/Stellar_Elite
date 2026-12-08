package com.transitpulse.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 横条滑块：把圆钮拖到右端才确认，避免误触。松手不到 85% 会弹回。
 * [resetKey] 变化（例如状态已切换）时圆钮回到左端。
 */
@Composable
fun SlideToConfirm(
    label: String,
    color: Color,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    resetKey: Any? = null,
) {
    val confirm by rememberUpdatedState(onConfirm)
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    LaunchedEffect(resetKey) { offset.snapTo(0f) }
    val thumb = 52.dp
    BoxWithConstraints(
        modifier.fillMaxWidth().height(thumb + 8.dp).clip(CircleShape).background(color.copy(alpha = 0.18f))
            .alpha(if (enabled) 1f else 0.5f),
    ) {
        val maxPx = with(LocalDensity.current) { (maxWidth - thumb - 8.dp).toPx() }.coerceAtLeast(1f)
        val progress = (offset.value / maxPx).coerceIn(0f, 1f)
        Text(
            label, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.align(Alignment.Center).padding(start = thumb).alpha(1f - progress),
        )
        val drag = rememberDraggableState { delta ->
            scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, maxPx)) }
        }
        Box(
            Modifier.padding(4.dp).offset { IntOffset(offset.value.roundToInt(), 0) }.size(thumb).clip(CircleShape).background(color)
                .draggable(
                    drag, Orientation.Horizontal, enabled = enabled && !loading,
                    onDragStopped = {
                        if (offset.value >= maxPx * 0.85f) {
                            offset.animateTo(maxPx)
                            confirm()
                        } else offset.animateTo(0f)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(AppIcons.ArrowForward, contentDescription = label, tint = Color.White)
        }
    }
}
