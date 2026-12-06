import UIKit
import UserNotifications
#if canImport(DriverApp)
import DriverApp
#elseif canImport(AdminApp)
import AdminApp
#endif

/// 推送（APNs）：接收设备令牌并交给 Kotlin 登记到 push_devices（shared/ios-bridge/kotlin/PushBridge.kt）。
/// App 在前台时不弹横幅（界面里已有实时讯息与来电页）；点通知只是打开 App。
final class PushAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        let hex = deviceToken.map { String(format: "%02x", $0) }.joined()
        PushBridge.shared.onToken(token: hex)
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {}

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([])
    }
}
