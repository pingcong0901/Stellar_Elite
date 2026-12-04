package com.transitpulse.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 品牌色：取自途脉 LOGO —— 深海军蓝底、宝石蓝主色、天空蓝高光、活力橙点缀（图钉 / 轨迹线）。
 * 改色只改这里；下载页的对应颜色在 distribution/download-site/assets/site.css 的 :root 中。
 */
object BrandColors {
    val Navy = Color(0xFF041A5C)        // LOGO 底部深蓝
    val NavyDeep = Color(0xFF020F38)    // 深色模式背景
    val NavySurface = Color(0xFF0C2670) // 深色模式卡片
    val Royal = Color(0xFF0068D5)       // 主色
    val Sky = Color(0xFF5DB8F5)         // 高光 / 深色模式主色
    val SkyLight = Color(0xFFDCEBFF)    // 浅色容器
    val Orange = Color(0xFFF59E1B)      // 强调色（图钉）
    val OrangeLight = Color(0xFFFFE3B8)
    val Cloud = Color(0xFFF3F6FB)       // 浅色模式背景
    val Ink = Color(0xFF0A1633)         // 浅色模式正文
    val Snow = Color(0xFFF5F7FB)        // 深色模式正文
    val Success = Color(0xFF2FA572)
    val Warning = Color(0xFFE08A1E)
    val Danger = Color(0xFFD64545)
}

private val DarkScheme = darkColorScheme(
    primary = BrandColors.Sky,
    onPrimary = BrandColors.NavyDeep,
    primaryContainer = BrandColors.Royal,
    onPrimaryContainer = Color.White,
    secondary = BrandColors.Orange,
    onSecondary = BrandColors.NavyDeep,
    secondaryContainer = Color(0xFF5A3A08),
    onSecondaryContainer = BrandColors.OrangeLight,
    background = BrandColors.NavyDeep,
    onBackground = BrandColors.Snow,
    surface = BrandColors.NavySurface,
    onSurface = BrandColors.Snow,
    surfaceVariant = Color(0xFF16307D),
    onSurfaceVariant = Color(0xFFB4C3E6),
    outline = Color(0xFF3E5799),
    error = BrandColors.Danger,
)

private val LightScheme = lightColorScheme(
    primary = BrandColors.Royal,
    onPrimary = Color.White,
    primaryContainer = BrandColors.SkyLight,
    onPrimaryContainer = BrandColors.Navy,
    secondary = BrandColors.Orange,
    onSecondary = Color.White,
    secondaryContainer = BrandColors.OrangeLight,
    onSecondaryContainer = Color(0xFF4A2C00),
    background = BrandColors.Cloud,
    onBackground = BrandColors.Ink,
    surface = Color.White,
    onSurface = BrandColors.Ink,
    surfaceVariant = Color(0xFFE4EBF6),
    onSurfaceVariant = Color(0xFF44526E),
    outline = Color(0xFFA5B3CC),
    error = BrandColors.Danger,
)

private val BrandShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun TransitPulseTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        shapes = BrandShapes,
        content = content,
    )
}
