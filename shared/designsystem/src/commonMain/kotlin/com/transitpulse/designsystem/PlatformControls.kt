package com.transitpulse.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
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

/**
 * 原生分段筛选栏：iOS = UISegmentedControl；Android / 桌面 = Material 分段按钮。
 * [onCard]：放在卡片上时传 true，iOS 改用 Compose 画的同款外观（原生控件透明处会露出底层方块）。
 */
@Composable
expect fun PlatformSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), onCard: Boolean = false)

/**
 * 点击弹出选项的按钮。iOS = UIButton + 原生 UIMenu（[symbol] 为 SF Symbol）；其他平台 = 图标按钮 + 下拉菜单。
 * [circle] = 悬浮圆形按钮（例如底部栏右上方的 +）。
 */
@Composable
expect fun PlatformMenuButton(symbol: String, icon: ImageVector, contentDescription: String, actions: List<MenuAction>, circle: Boolean = false, modifier: Modifier = Modifier)

/**
 * 标题 + 下拉选择（例如相册顶部的“最近项目”）。点击弹出原生菜单，当前项打勾：
 * iOS = UIButton + UIMenu；Android = 系统 PopupMenu；桌面 = Material 下拉菜单。
 */
@Composable
expect fun PlatformTitleMenu(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier)

/** 标题栏上的图标按钮（直接点击）。iOS 为原生 UIButton + SF Symbol。 */
@Composable
expect fun PlatformIconButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, badge: Int = 0)

/** 圆形按钮（直接点击，没有菜单）。iOS 为原生按钮（iOS 26 起为透明玻璃）。[onDark] = 放在深色 / 彩色背景上（白色图标）。 */
@Composable
expect fun PlatformCircleButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, onDark: Boolean = false)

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

/** 标题 + 下拉箭头（Android / 桌面共用外观）。 */
@Composable
internal fun TitleMenuLabel(title: String, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Icon(AppIcons.ExpandMore, null)
    }
}

@Composable
internal fun MaterialTitleMenu(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TitleMenuLabel(title) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, label ->
                DropdownMenuItem(text = { Text(label, fontWeight = if (i == selected) FontWeight.SemiBold else null) },
                    trailingIcon = if (i == selected) ({ Icon(AppIcons.Check, null) }) else null,
                    onClick = { open = false; onSelect(i) })
            }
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
internal fun MaterialCircleButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier, onDark: Boolean = false) {
    if (onDark) {
        FloatingActionButton(onClick = onClick, shape = CircleShape, modifier = modifier.size(48.dp),
            containerColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.24f), contentColor = androidx.compose.ui.graphics.Color.White,
            elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)) { Icon(icon, contentDescription) }
    } else {
        FloatingActionButton(onClick = onClick, shape = CircleShape, modifier = modifier.size(56.dp)) { Icon(icon, contentDescription) }
    }
}

@Composable
internal fun MaterialIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier, badge: Int = 0) {
    IconButton(onClick = onClick, modifier = modifier) {
        if (badge > 0) androidx.compose.material3.BadgedBox(badge = {
            androidx.compose.material3.Badge { Text(badgeText(badge)) }
        }) { Icon(icon, contentDescription) } else Icon(icon, contentDescription)
    }
}

/** 角标数字：超过 99 显示 99+。 */
internal fun badgeText(n: Int) = if (n > 99) "99+" else n.toString()
