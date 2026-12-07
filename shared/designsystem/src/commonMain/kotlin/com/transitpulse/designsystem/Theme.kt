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
 * 品牌色：取自途脉 LOGO —— 宝石蓝主色、天空蓝高光、活力橙点缀。界面底色：深色为黑、浅色为白。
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

/** 深色 = 黑底，浅色 = 白底；品牌蓝只用于按钮、链接等强调元素。 */
private val DarkScheme = darkColorScheme(
    primary = BrandColors.Sky,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF0B3A6E),
    onPrimaryContainer = Color.White,
    secondary = BrandColors.Orange,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF4A3008),
    onSecondaryContainer = BrandColors.OrangeLight,
    background = Color.Black,
    onBackground = Color(0xFFF2F2F2),
    surface = Color.Black,
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFAEAEB2),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0E0E10),
    surfaceContainer = Color(0xFF141416),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF242426),
    surfaceBright = Color(0xFF2C2C2E),
    surfaceDim = Color.Black,
    inverseSurface = Color(0xFFF2F2F2),
    inverseOnSurface = Color.Black,
    outline = Color(0xFF48484A),
    outlineVariant = Color(0xFF2C2C2E),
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
    background = Color.White,
    onBackground = Color(0xFF111111),
    surface = Color.White,
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFECECF1),
    onSurfaceVariant = Color(0xFF5C5C66),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F9),
    surfaceContainer = Color(0xFFF2F2F7),
    surfaceContainerHigh = Color(0xFFEEEEF3),
    surfaceContainerHighest = Color(0xFFE9E9EE),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE5E5EA),
    inverseSurface = Color(0xFF1C1C1E),
    inverseOnSurface = Color.White,
    outline = Color(0xFFC7C7CC),
    outlineVariant = Color(0xFFE5E5EA),
    error = BrandColors.Danger,
)

private val BrandShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun TransitPulseTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // 设置里的文字大小（小 / 中 / 大）在系统字体大小上再缩放
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scaled = androidx.compose.ui.unit.Density(density.density, density.fontScale * AppPrefs.textSize.scale)
    val scheme = if (darkTheme) DarkScheme else LightScheme
    SyncNativeAppearance(darkTheme, scheme.background)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides scaled) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = BrandShapes,
            content = content,
        )
    }
}
