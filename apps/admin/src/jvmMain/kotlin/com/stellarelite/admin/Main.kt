package com.stellarelite.admin

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.stellarelite.core.di.initStellarKoin
import com.stellarelite.core.update.AppBuildInfo

/**
 * 安装版由 jpackage 启动时会带上 jpackage.app-version（如 1.0.57），最后一段就是构建号；
 * 用 gradle run 开发调试时没有这个属性，不检查更新。
 */
private fun installedBuildInfo(): AppBuildInfo? {
    val build = System.getProperty("jpackage.app-version")?.substringAfterLast('.')?.toIntOrNull() ?: return null
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val key = when {
        "win" in os -> "admin_windows"
        "mac" in os -> "admin_mac"
        else -> return null
    }
    return AppBuildInfo(key, build)
}

fun main() {
    initStellarKoin()
    val buildInfo = installedBuildInfo()
    application {
        Window(onCloseRequest = ::exitApplication, title = "星域臻旅 · 运营后台", state = rememberWindowState(width = 1200.dp, height = 800.dp)) {
            AdminApp(buildInfo)
        }
    }
}
