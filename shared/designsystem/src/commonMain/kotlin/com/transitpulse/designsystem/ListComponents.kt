package com.transitpulse.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable

/** 搜索栏：iOS = 系统原生 UISearchBar；Android / 桌面 = 胶囊搜索框（灰底 + 放大镜）。 */
@Composable
expect fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier)

@Composable
internal fun MaterialSearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(AppIcons.Search, null, tint = muted, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) Icon(AppIcons.Close, null, tint = muted, modifier = Modifier.size(18.dp).clip(CircleShape).clickable { onChange("") })
    }
}

/** 圆形头像：有图片地址时由调用方覆盖，这里显示名字首字。 */
@Composable
fun Avatar(name: String?, size: Dp = 48.dp, group: Boolean = false, modifier: Modifier = Modifier) {
    val palette = listOf(Color(0xFF0A84FF), Color(0xFF30B0C7), Color(0xFF34C759), Color(0xFFFF9F0A), Color(0xFFAF52DE), Color(0xFFFF375F))
    val seed = (name ?: "?").sumOf { it.code }
    Box(modifier.size(size).clip(CircleShape).background(palette[seed % palette.size]), contentAlignment = Alignment.Center) {
        if (group) Icon(AppIcons.Group, null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
        else Text((name?.trim()?.firstOrNull() ?: '?').uppercase(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.42f).sp)
    }
}

/** 列表行之间的分隔线（从文字处开始，像 iOS 列表）。 */
@Composable
fun RowDivider(inset: Dp = 76.dp) = HorizontalDivider(Modifier.padding(start = inset), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
