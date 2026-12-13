package com.transitpulse.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * 标题栏右上角的一个按钮（iOS 原生标题栏用它生成 UIBarButtonItem）。
 * 回调都是稳定的包装，内容不变时不会重复刷新原生视图。
 */
sealed interface BarItem {
    data class Icon(val symbol: String, val label: String, val badge: Int, val onClick: () -> Unit) : BarItem
    data class Menu(val symbol: String, val label: String, val actions: List<MenuAction>) : BarItem
    data class Label(val label: String, val enabled: Boolean, val destructive: Boolean, val onClick: () -> Unit) : BarItem
}

/** 收集 [PageHeader] 右上角按钮（只有 iOS 原生标题栏提供）。 */
class BarCollector {
    internal val items = mutableStateMapOf<Any, Pair<Long, BarItem>>()
    private var seq = 0L
    internal fun next() = seq++
    /** 按出现顺序排列（左 → 右）。 */
    val ordered: List<BarItem> get() = items.values.sortedBy { it.first }.map { it.second }
}

val LocalBarCollector = staticCompositionLocalOf<BarCollector?> { null }

/** 当前页面被别的全屏页面盖住（iOS 原生标题栏浮在最上层，被盖住时要收起）。 */
internal val LocalNavCovered = staticCompositionLocalOf { false }

/** 在原生标题栏里登记一个按钮；返回 true 表示已登记（调用方不用再自己画）。 */
@Composable
internal fun registerBarItem(item: BarItem): Boolean {
    val collector = LocalBarCollector.current ?: return false
    val key = remember { Any() }
    val order = remember(collector) { collector.next() }
    SideEffect { collector.items[key] = order to item }
    DisposableEffect(collector) { onDispose { collector.items.remove(key) } }
    return true
}

/** 稳定的点击回调：内容不变时 [BarItem] 相等，不会触发原生标题栏刷新。 */
@Composable
internal fun stableClick(onClick: () -> Unit): () -> Unit {
    val latest by rememberUpdatedState(onClick)
    return remember { { latest() } }
}

/**
 * 标题栏右上角的文字按钮：iOS = 原生 UIBarButtonItem（文字）；Android / 桌面 = TextButton。
 * 放在 [PageHeader] 的 actions 里使用。
 */
@Composable
fun HeaderTextButton(label: String, onClick: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    val click = stableClick(onClick)
    if (registerBarItem(BarItem.Label(label, enabled, destructive, click))) return
    TextButton(onClick = onClick, enabled = enabled) {
        if (destructive) Text(label, color = MaterialTheme.colorScheme.error) else Text(label)
    }
}

/** iOS 有原生标题栏（UINavigationBar）。 */
expect val hasNativeNavBar: Boolean

/** iOS：原生 UINavigationBar（标题、返回键、右上角按钮都由系统绘制，系统毛玻璃 / iOS 26 液态玻璃）。 */
@Composable
internal expect fun NativeNavBar(title: String, onBack: (() -> Unit)?, collector: BarCollector, modifier: Modifier)

/**
 * 列表多选的勾选：iOS = 系统列表的圆形勾选样式（蓝底白勾 / 空心圆）；Android / 桌面 = Material 复选框。
 * iOS 没有复选框控件，列表多选用这种圆形勾选。
 */
@Composable
fun PlatformCheck(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    if (!hasNativeNavBar) { androidx.compose.material3.Checkbox(checked, onCheckedChange); return }
    val shape = androidx.compose.foundation.shape.CircleShape
    androidx.compose.foundation.layout.Box(
        Modifier.size(24.dp).clip(shape)
            .then(if (checked) Modifier.background(MaterialTheme.colorScheme.primary)
                  else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape))
            .clickable { onCheckedChange(!checked) },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        if (checked) androidx.compose.material3.Icon(AppIcons.Check, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(16.dp))
    }
}
