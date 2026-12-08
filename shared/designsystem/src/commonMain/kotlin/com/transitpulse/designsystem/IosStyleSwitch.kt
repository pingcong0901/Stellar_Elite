package com.transitpulse.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Compose 画的 iOS 样式开关（51×31，绿色轨道 + 白色圆钮），用在彩色卡片上：
 * 原生 UISwitch 在 Compose 画布下层，透明处会露出底层方块。状态完全由 [checked] 决定，外部不接受时自动保持原状。
 */
@Composable
fun IosStyleSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val offTrack = if (dark) Color(0xFF39393D) else Color(0xFFE9E9EA)
    val track by animateColorAsState(if (checked) Color(0xFF34C759) else offTrack)
    val x by animateDpAsState(if (checked) 22.dp else 2.dp)
    Box(
        modifier.size(51.dp, 31.dp).alpha(if (enabled) 1f else 0.5f).clip(CircleShape).background(track)
            .toggleable(
                value = checked, enabled = enabled, role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onValueChange = onCheckedChange,
            ),
    ) {
        Box(Modifier.offset(x = x).padding(vertical = 2.dp).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}
