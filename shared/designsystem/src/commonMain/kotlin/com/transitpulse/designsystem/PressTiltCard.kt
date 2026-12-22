package com.transitpulse.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 可按压的卡片：按下时朝触点方向轻微倾斜并缩小一点，背后的光斑向触点聚拢；松手后弹性复原。
 * 不消费触摸事件，卡片里的按钮照常可点。
 */
@Composable
fun PressTiltCard(
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(Color(0xFF0A84FF), Color(0xFF5E5CE6)),
    glow: Color = Color.White,
    shape: Shape = RoundedCornerShape(24.dp),
    maxTiltDegrees: Float = 7f,
    content: @Composable BoxScope.() -> Unit,
) {
    val box = remember { mutableIntSize() }
    val press = remember { Animatable(0f) }          // 0 = 松开，1 = 按下
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val spot = remember { Animatable(Offset(0.8f, 0.15f), Offset.VectorConverter) }   // 光斑中心（相对宽高 0–1）
    val camera = with(LocalDensity.current) { 14.dp.toPx() * 8 }
    val back = spring<Float>(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow)

    Box(
        modifier
            .onSizeChanged { box.value = it }
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun aim(p: Offset) {
                            val w = box.value.width.coerceAtLeast(1).toFloat()
                            val h = box.value.height.coerceAtLeast(1).toFloat()
                            val dx = ((p.x / w) * 2 - 1).coerceIn(-1f, 1f)
                            val dy = ((p.y / h) * 2 - 1).coerceIn(-1f, 1f)
                            // 触点一侧往下压：右侧按下 → 右边远离（rotationY 为正），上方按下 → 上边远离（rotationX 为正）
                            launch { tiltY.animateTo(dx * maxTiltDegrees, tween(140)) }
                            launch { tiltX.animateTo(-dy * maxTiltDegrees, tween(140)) }
                            launch { spot.animateTo(Offset((p.x / w).coerceIn(0f, 1f), (p.y / h).coerceIn(0f, 1f)), tween(220)) }
                        }
                        launch { press.animateTo(1f, tween(120)) }
                        aim(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChange() != Offset.Zero) aim(change.position)
                        }
                        launch { press.animateTo(0f, back) }
                        launch { tiltX.animateTo(0f, back) }
                        launch { tiltY.animateTo(0f, back) }
                        launch { spot.animateTo(Offset(0.8f, 0.15f), spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow)) }
                    }
                }
            }
            .graphicsLayer {
                val s = 1f - 0.04f * press.value
                scaleX = s; scaleY = s
                rotationX = tiltX.value
                rotationY = tiltY.value
                cameraDistance = camera
            }
            .clip(shape)
            .drawBehind {
                drawRect(Brush.linearGradient(colors, start = Offset.Zero, end = Offset(this.size.width, this.size.height)))
                // 光斑：松开时大而淡，按下时向触点聚拢、变小变亮
                val center = Offset(spot.value.x * this.size.width, spot.value.y * this.size.height)
                val radius = this.size.maxDimension * (0.9f - 0.45f * press.value)
                drawCircle(
                    Brush.radialGradient(listOf(glow.copy(alpha = 0.28f + 0.22f * press.value), Color.Transparent), center = center, radius = radius),
                    radius = radius, center = center,
                )
            },
        content = content,
    )
}

private class IntSizeHolder { var value: IntSize = IntSize.Zero }
private fun mutableIntSize() = IntSizeHolder()
