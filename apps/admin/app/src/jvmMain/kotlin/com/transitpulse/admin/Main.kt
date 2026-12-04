package com.transitpulse.admin

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.transitpulse.core.di.initStellarKoin
import com.transitpulse.designsystem.installedDesktopBuildInfo
import com.transitpulse.designsystem.transitPulseWindowIcon

/** Windows / macOS 桌面版入口。安装版会检查下载站的 "admin_windows" / "admin_mac" 更新。 */
fun main() {
    initStellarKoin()
    val buildInfo = installedDesktopBuildInfo("admin")
    application {
        Window(onCloseRequest = ::exitApplication, icon = transitPulseWindowIcon(), title = "途脉 · 车队管理 Transit Pulse Fleet", state = rememberWindowState(width = 1200.dp, height = 800.dp)) {
            AdminApp(buildInfo)
        }
    }
}
