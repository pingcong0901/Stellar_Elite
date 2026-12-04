package com.stellarelite.designsystem

import com.stellarelite.core.update.AppBuildInfo

/**
 * 桌面安装版的版本信息。jpackage 启动时会带上 jpackage.app-version（如 1.0.57），最后一段就是构建号；
 * 下载站 version.json 中的键为 "<app>_windows" / "<app>_mac"。
 * 用 gradle run 开发调试时没有这个属性，返回 null（不检查更新）。
 */
fun installedDesktopBuildInfo(app: String): AppBuildInfo? {
    val build = System.getProperty("jpackage.app-version")?.substringAfterLast('.')?.toIntOrNull() ?: return null
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val platform = when {
        "win" in os -> "windows"
        "mac" in os -> "mac"
        else -> return null
    }
    return AppBuildInfo("${app}_$platform", build)
}
