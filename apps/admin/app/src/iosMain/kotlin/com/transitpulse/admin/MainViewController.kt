package com.transitpulse.admin

import androidx.compose.ui.window.ComposeUIViewController
import com.transitpulse.core.di.initStellarKoin
import com.transitpulse.designsystem.NativeTabBarReference
import com.transitpulse.designsystem.TabBarPreview
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController

/** iOS 入口：在 Xcode 工程的 SwiftUI 中通过 UIViewControllerRepresentable 调用。 */
fun MainViewController(): UIViewController {
    // 仅 CI 截图用：核对底部栏外观（-TabBarPreview：本 App 的底部栏；-TabBarReference：系统标准 UITabBarController 对照）
    val args = NSProcessInfo.processInfo.arguments.map { it.toString() }
    val dark = "-PreviewDark" in args
    if ("-TabBarPreview" in args) return ComposeUIViewController { TabBarPreview(dark) }
    if ("-TabBarReference" in args) return NativeTabBarReference(dark)
    initStellarKoin()
    return ComposeUIViewController { AdminApp() }
}
