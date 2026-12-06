package com.transitpulse.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.TripProgress
import kotlinx.coroutines.delay

private fun km(v: Double?): String = v?.let { (kotlin.math.round(it * 10) / 10).toString() } ?: "—"

/**
 * 首页订单进度长条卡片：
 * 第一行 下单时间 · 车牌 · 剩余 / 总公里；第二行 接人时间 · 起点市 · 目的地市。
 * 卡片背景的填充宽度 = 完成比例（剩余 / 总公里），数据更新时平滑前推；
 * 完成时整张卡片轻微提亮并显示打勾，随后往左滑走（[onGone]）。
 */
@Composable
fun TripProgressCard(p: TripProgress, onGone: () -> Unit, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = strings.chat
    val done = p.status == OrderStatus.COMPLETED
    val fill by animateFloatAsState(p.fraction, tween(1400, easing = FastOutSlowInEasing), label = "fill")
    val glow by animateFloatAsState(if (done) 1f else 0f, tween(500), label = "glow")
    val slide = remember(p.orderId) { Animatable(0f) }
    LaunchedEffect(done) {
        if (done) {
            delay(1800)                                   // 先让进度填满、提亮、打勾
            slide.animateTo(-1.15f, tween(520, easing = FastOutSlowInEasing))
            onGone()
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.fillMaxWidth()
            .graphicsLayer {
                translationX = slide.value * size.width
                alpha = 1f + slide.value.coerceIn(-1f, 0f) * 0.6f
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        // 进度填充（完成比例）
        Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fill.coerceIn(0f, 1f)).background(primary.copy(alpha = 0.16f + 0.10f * glow)))
        }
        // 完成：整张卡片轻微提亮
        if (glow > 0f) Box(Modifier.matchParentSize().background(Color.White.copy(alpha = 0.18f * glow)))
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cell((p.createdAt?.shortText() ?: "—"), Modifier.weight(1f), TextAlign.Start, label = c.orderTime)
                    Cell(p.plateNumber ?: "—", Modifier.weight(1f), TextAlign.Center, bold = true)
                    Cell(if (done) c.tripDone else "${km(p.remainingKm)} / ${km(p.totalKm)} km", Modifier.weight(1f), TextAlign.End, bold = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cell((p.scheduledAt?.shortText() ?: "—"), Modifier.weight(1f), TextAlign.Start, label = c.pickupTime)
                    Cell(p.pickupCity ?: "—", Modifier.weight(1f), TextAlign.Center)
                    Cell(p.dropoffCity ?: "—", Modifier.weight(1f), TextAlign.End)
                }
            }
            if (glow > 0f) {
                Box(Modifier.padding(start = 10.dp).size(28.dp).graphicsLayer { scaleX = glow; scaleY = glow; alpha = glow }
                    .clip(CircleShape).background(BrandColors.Success), contentAlignment = Alignment.Center) {
                    Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun Cell(text: String, modifier: Modifier, align: TextAlign, bold: Boolean = false, label: String? = null) {
    Column(modifier) {
        Text(
            if (label != null) "$label $text" else text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
