package com.stellarelite.passenger

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.stellarelite.core.di.initStellarKoin

/** 桌面预览入口，仅用于开发调试界面，不对外发布。 */
fun main() {
    initStellarKoin()
    application {
        Window(onCloseRequest = ::exitApplication, title = "星域臻旅 · 乘客端（预览）", state = rememberWindowState(width = 420.dp, height = 860.dp)) {
            PassengerApp()
        }
    }
}
