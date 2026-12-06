package com.transitpulse.designsystem

import android.view.Gravity
import android.view.View
import android.widget.PopupMenu
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
actual fun PlatformSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) =
    MaterialSegmented(options, selected, onSelect, modifier)

@Composable
actual fun PlatformMenuButton(symbol: String, icon: ImageVector, contentDescription: String, actions: List<MenuAction>, circle: Boolean, modifier: Modifier) =
    MaterialMenuButton(icon, contentDescription, actions, circle, modifier)

@Composable
actual fun PlatformCircleButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier) =
    MaterialCircleButton(icon, contentDescription, onClick, modifier)

@Composable
actual fun PlatformIconButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier) =
    MaterialIconButton(icon, contentDescription, onClick, modifier)

/** Android：系统 PopupMenu（单选、当前项打勾），锚定在标题下方。 */
@Composable
actual fun PlatformTitleMenu(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val select by rememberUpdatedState(onSelect)
    var anchor by remember { mutableStateOf<View?>(null) }
    Box(modifier) {
        // 原生锚点：放在标题下层、大小与标题相同，只用来定位弹出菜单
        AndroidView(factory = { View(it).also { v -> anchor = v } }, modifier = Modifier.matchParentSize())
        TitleMenuLabel(title) {
            val v = anchor ?: return@TitleMenuLabel
            PopupMenu(v.context, v, Gravity.CENTER_HORIZONTAL).apply {
                options.forEachIndexed { i, label -> menu.add(0, i, i, label).isChecked = i == selected }
                menu.setGroupCheckable(0, true, true)
                setOnMenuItemClickListener { item -> select(item.itemId); true }
            }.show()
        }
    }
}
