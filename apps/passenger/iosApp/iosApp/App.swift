import SwiftUI
import UIKit
import PassengerApp

/// iOS 启动入口：界面全部由 Kotlin（Compose Multiplatform）实现，见 apps/passenger/app/src/iosMain。
@main
struct TransitPulseApp: App {
    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea(.keyboard)
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
