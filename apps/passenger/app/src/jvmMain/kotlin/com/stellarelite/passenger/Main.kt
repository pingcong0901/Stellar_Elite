package com.stellarelite.passenger

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.stellarelite.core.di.initStellarKoin
import com.stellarelite.designsystem.installedDesktopBuildInfo
import com.stellarelite.designsystem.transitPulseWindowIcon

/** Windows / macOS 桌面版入口。安装版会检查下载站的 "passenger_windows" / "passenger_mac" 更新。 */
fun main() {
    initStellarKoin()
    val buildInfo = installedDesktopBuildInfo("passenger")
    application {
        Window(onCloseRequest = ::exitApplication, icon = transitPulseWindowIcon(), title = "途脉", state = rememberWindowState(width = 420.dp, height = 860.dp)) {
            PassengerApp(buildInfo)
        }
    }
}
