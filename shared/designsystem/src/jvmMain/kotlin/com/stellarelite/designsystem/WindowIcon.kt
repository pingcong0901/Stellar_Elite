package com.stellarelite.designsystem

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import javax.imageio.ImageIO

/** 桌面窗口 / 任务栏 / Dock 上显示的图标（途脉 App ICON）。 */
fun transitPulseWindowIcon(): Painter? =
    object {}.javaClass.getResourceAsStream("/transit-pulse-icon.png")
        ?.use { ImageIO.read(it) }
        ?.let { BitmapPainter(it.toComposeImageBitmap()) }
