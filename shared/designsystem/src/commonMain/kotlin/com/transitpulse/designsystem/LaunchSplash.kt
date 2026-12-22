package com.transitpulse.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.transitpulse.designsystem.resources.Res
import com.transitpulse.designsystem.resources.brand_logo
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

/**
 * 启动时首页数据是否已就绪：首页第一次加载完成后调用 [markReady]，启动动画随即淡出。
 * 没调用也会在超时后淡出（不会卡住）。
 */
object StartupGate {
    var ready by mutableStateOf(false)
        private set
    fun markReady() { ready = true }
}

/**
 * 启动动画：盖在界面上方，同时界面在下面登录检查、拉首页数据。
 * 至少显示 [minMs]（动画完整），数据就绪（或没登录）后淡出；最多 [maxMs]。
 */
@Composable
fun LaunchSplash(checking: Boolean, signedIn: Boolean, minMs: Long = 1100, maxMs: Long = 3500) {
    var minDone by remember { mutableStateOf(false) }
    var timedOut by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(minMs); minDone = true }
    LaunchedEffect(Unit) { delay(maxMs); timedOut = true }
    val dataReady = !checking && (!signedIn || StartupGate.ready)
    val visible = !(minDone && (dataReady || timedOut))

    AnimatedVisibility(visible, exit = fadeOut(tween(420)) + scaleOut(targetScale = 1.08f, animationSpec = tween(420))) {
        val t = rememberInfiniteTransition(label = "splash")
        val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "sweep")
        val pulse by t.animateFloat(0.94f, 1.04f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
        var appear by remember { mutableStateOf(0f) }
        LaunchedEffect(Unit) {
            val steps = 24
            for (i in 1..steps) { appear = i / steps.toFloat(); delay(16) }
        }
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(BrandColors.Navy, BrandColors.NavyDeep)))
                // 挡住下面界面的点击
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(150.dp)) {
                    // 环绕的“脉动”光环
                    Canvas(Modifier.size(150.dp)) {
                        val stroke = 4.dp.toPx()
                        drawArc(
                            Brush.sweepGradient(listOf(Color.Transparent, BrandColors.Sky, BrandColors.Orange, Color.Transparent),
                                center = Offset(size.width / 2, size.height / 2)),
                            startAngle = sweep, sweepAngle = 300f, useCenter = false,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }
                    Image(
                        painterResource(Res.drawable.brand_logo), contentDescription = null,
                        modifier = Modifier.size(96.dp).graphicsLayer {
                            val s = (0.6f + 0.4f * appear) * pulse
                            scaleX = s; scaleY = s; alpha = appear
                        },
                    )
                }
                Text(
                    strings.appName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.graphicsLayer { alpha = appear; translationY = (1f - appear) * 24f },
                )
            }
        }
    }
}
