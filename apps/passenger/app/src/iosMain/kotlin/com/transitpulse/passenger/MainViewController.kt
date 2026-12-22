package com.transitpulse.passenger

import androidx.compose.ui.window.ComposeUIViewController
import com.transitpulse.core.di.initStellarKoin
import platform.UIKit.UIViewController

/** iOS 入口：在 Xcode 工程的 SwiftUI 中通过 UIViewControllerRepresentable 调用。 */
fun MainViewController(): UIViewController {
    initStellarKoin()
    return ComposeUIViewController { PassengerApp() }
}
