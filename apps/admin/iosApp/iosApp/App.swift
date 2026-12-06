import SwiftUI
import UIKit
import GoogleMaps
import AdminApp

/// iOS 启动入口：界面全部由 Kotlin（Compose Multiplatform）实现，见 apps/admin/app/src/iosMain。
@main
struct TransitPulseApp: App {
    // 推送：接收 APNs 设备令牌（shared/ios-bridge/swift/PushAppDelegate.swift）
    @UIApplicationDelegateAdaptor(PushAppDelegate.self) private var pushDelegate

    init() {
        // 通话音视频（腾讯云 TRTC），实现见 shared/ios-bridge/swift/TrtcCallEngine.swift
        TrtcBridge.shared.install(engine: TrtcCallEngine())
        // Google 地图 Key 由打包时的 MAPS_API_KEY_IOS 写入 Info.plist；没有 Key 时定位页只显示列表
        if let key = Bundle.main.object(forInfoDictionaryKey: "GMSApiKey") as? String,
           !key.isEmpty, !key.hasPrefix("$") {
            GMSServices.provideAPIKey(key)
            DriverMapBridge.shared.factory = GoogleDriverMap()
        }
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
