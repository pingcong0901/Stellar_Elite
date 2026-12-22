package com.transitpulse.designsystem

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** 弹窗按钮。CANCEL = 取消类（iOS 放在固定位置），DESTRUCTIVE = 删除等危险操作（红色）。 */
data class AlertAction(val label: String, val style: Style = Style.DEFAULT, val onClick: () -> Unit = {}) {
    enum class Style { DEFAULT, CANCEL, DESTRUCTIVE }
}

/**
 * 系统风格弹窗：iOS 用原生 UIAlertController，其他平台用 Material 弹窗。
 * 点任何按钮都会先关闭弹窗（调用 [onDismiss]）再执行按钮动作。
 */
@Composable
expect fun PlatformAlert(title: String, message: String?, actions: List<AlertAction>, onDismiss: () -> Unit)

/**
 * 选项列表：iOS = 原生 UIAlertController 底部选项表（action sheet）；Android / 桌面 = Material 弹窗。
 * 选中任一项后先关闭（调用 [onDismiss]）再执行。
 */
@Composable
expect fun PlatformActionSheet(title: String?, actions: List<AlertAction>, onDismiss: () -> Unit)

/** Android / 桌面的实现。 */
@Composable
internal fun MaterialAlert(title: String, message: String?, actions: List<AlertAction>, onDismiss: () -> Unit) {
    val confirm = actions.lastOrNull { it.style != AlertAction.Style.CANCEL }
    val others = actions.filter { it !== confirm }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = message?.let { { Text(it) } },
        confirmButton = {
            confirm?.let { a ->
                TextButton(onClick = { onDismiss(); a.onClick() }) {
                    Text(a.label, color = if (a.style == AlertAction.Style.DESTRUCTIVE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            }
        },
        dismissButton = {
            Row {
                others.forEach { a ->
                    TextButton(onClick = { onDismiss(); a.onClick() }) {
                        Text(a.label, color = if (a.style == AlertAction.Style.DESTRUCTIVE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
    )
}
