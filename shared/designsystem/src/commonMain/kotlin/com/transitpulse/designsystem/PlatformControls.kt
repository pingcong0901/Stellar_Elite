package com.transitpulse.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** 菜单里的一项。 */
data class MenuAction(val label: String, val symbol: String? = null, val destructive: Boolean = false, val onClick: () -> Unit)

/** 原生分段筛选栏：iOS = UISegmentedControl；Android / 桌面 = Material 分段按钮。 */
@Composable
expect fun PlatformSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier.fillMaxWidth())

/**
 * 点击弹出选项的按钮。iOS = UIButton + 原生 UIMenu（[symbol] 为 SF Symbol）；其他平台 = 图标按钮 + 下拉菜单。
 * [circle] = 悬浮圆形按钮（例如底部栏右上方的 +）。
 */
@Composable
expect fun PlatformMenuButton(symbol: String, icon: ImageVector, contentDescription: String, actions: List<MenuAction>, circle: Boolean = false, modifier: Modifier = Modifier)

/** 标题栏上的图标按钮（直接点击）。iOS 为原生 UIButton + SF Symbol。 */
@Composable
expect fun PlatformIconButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier)

/** 圆形悬浮按钮（直接点击，没有菜单）。iOS 为原生按钮。 */
@Composable
expect fun PlatformCircleButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaterialSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { i, label ->
            SegmentedButton(
                selected = i == selected,
                onClick = { onSelect(i) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {},
            ) { Text(label, maxLines = 1) }
        }
    }
}

@Composable
internal fun MaterialMenuButton(icon: ImageVector, contentDescription: String, actions: List<MenuAction>, circle: Boolean, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        if (circle) FloatingActionButton(onClick = { open = true }, shape = CircleShape, modifier = Modifier.size(56.dp)) {
            Icon(icon, contentDescription)
        } else IconButton(onClick = { open = true }) { Icon(icon, contentDescription) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { a ->
                DropdownMenuItem(text = { Text(a.label) }, onClick = { open = false; a.onClick() })
            }
        }
    }
}

@Composable
internal fun MaterialCircleButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier) {
    FloatingActionButton(onClick = onClick, shape = CircleShape, modifier = modifier.size(56.dp)) { Icon(icon, contentDescription) }
}

@Composable
internal fun MaterialIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier) {
    IconButton(onClick = onClick, modifier = modifier) { Icon(icon, contentDescription) }
}
