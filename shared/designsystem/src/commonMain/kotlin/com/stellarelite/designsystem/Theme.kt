package com.stellarelite.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 品牌色：深空蓝 + 香槟金，体现“星域臻旅”的高端定位。正式视觉稿出来后在这里统一替换。 */
object StellarColors {
    val DeepSpace = Color(0xFF0B1426)
    val Nebula = Color(0xFF1B2A4A)
    val Champagne = Color(0xFFC9A96E)
    val ChampagneLight = Color(0xFFE8D5AE)
    val Starlight = Color(0xFFF5F2EA)
    val Success = Color(0xFF3FA37A)
    val Warning = Color(0xFFE0A030)
    val Danger = Color(0xFFD0534A)
}

private val DarkScheme = darkColorScheme(
    primary = StellarColors.Champagne,
    onPrimary = StellarColors.DeepSpace,
    primaryContainer = StellarColors.Nebula,
    onPrimaryContainer = StellarColors.ChampagneLight,
    secondary = StellarColors.ChampagneLight,
    background = StellarColors.DeepSpace,
    onBackground = StellarColors.Starlight,
    surface = StellarColors.Nebula,
    onSurface = StellarColors.Starlight,
    error = StellarColors.Danger,
)

private val LightScheme = lightColorScheme(
    primary = StellarColors.Nebula,
    onPrimary = StellarColors.Starlight,
    primaryContainer = StellarColors.ChampagneLight,
    onPrimaryContainer = StellarColors.DeepSpace,
    secondary = StellarColors.Champagne,
    background = StellarColors.Starlight,
    onBackground = StellarColors.DeepSpace,
    surface = Color.White,
    onSurface = StellarColors.DeepSpace,
    error = StellarColors.Danger,
)

private val StellarShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun StellarTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        shapes = StellarShapes,
        content = content,
    )
}
