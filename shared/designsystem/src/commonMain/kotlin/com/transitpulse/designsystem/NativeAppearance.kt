package com.transitpulse.designsystem

import androidx.compose.runtime.Composable

/**
 * 让系统原生界面跟随 App 里手动选的主题；[forceDark] 为 null 表示跟随系统。
 * iOS：系统深色而 App 选浅色时，原生控件（按钮、筛选栏、搜索框、选择栏）会按系统深色绘制，出现黑色方块，
 * 所以窗口外观要跟着 App 设置。注意不能给窗口 / 外层视图刷底色：iOS 上 Compose 画面在视图下层，会被整个盖住（黑屏）。
 */
@Composable
internal expect fun SyncNativeAppearance(forceDark: Boolean?)
