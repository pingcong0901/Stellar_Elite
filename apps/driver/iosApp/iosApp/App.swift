import SwiftUI
import UIKit
import DriverApp

/// iOS 启动入口：界面全部由 Kotlin（Compose Multiplatform）实现，见 apps/driver/app/src/iosMain。
@main
struct TransitPulseApp: App {
    // 推送：接收 APNs 设备令牌（shared/ios-bridge/swift/PushAppDelegate.swift）
    @UIApplicationDelegateAdaptor(PushAppDelegate.self) private var pushDelegate

    init() {
        // 通话音视频（腾讯云 TRTC），实现见 shared/ios-bridge/swift/TrtcCallEngine.swift
        TrtcBridge.shared.install(engine: TrtcCallEngine())
    }

    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea()
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
