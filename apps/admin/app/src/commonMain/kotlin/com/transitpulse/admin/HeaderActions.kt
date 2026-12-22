package com.transitpulse.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/** 子页面标题栏右上角的按钮槽：面板自己的按钮（新增、导出）放到标题栏右上角。 */
internal typealias HeaderSlot = MutableState<(@Composable () -> Unit)?>

internal val LocalHeaderActions = staticCompositionLocalOf<HeaderSlot> { mutableStateOf(null) }

/** 在面板里调用：内容显示在所在子页面标题栏的右上角，面板离开时自动移除。 */
@Composable
internal fun HeaderActions(content: @Composable () -> Unit) {
    val slot = LocalHeaderActions.current
    val latest by rememberUpdatedState(content)
    DisposableEffect(slot) {
        slot.value = { latest() }
        onDispose { slot.value = null }
    }
}
