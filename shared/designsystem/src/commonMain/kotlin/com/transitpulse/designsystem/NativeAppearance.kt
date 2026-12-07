package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 让系统原生界面跟随 App 主题（浅色 / 深色）。
 * iOS：原生控件（按钮、筛选栏、搜索框、选择栏）嵌在 Compose 画布下层，透明处露出的是窗口底色；
 * 系统深色而 App 选浅色时窗口是黑的，控件周围就会出现黑色方块，所以窗口要跟着 App 主题改。
 */
@Composable
internal expect fun SyncNativeAppearance(dark: Boolean, background: Color)
