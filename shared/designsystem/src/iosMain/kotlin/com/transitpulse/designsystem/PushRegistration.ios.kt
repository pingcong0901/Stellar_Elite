package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.UIKit.UIApplication
import platform.UIKit.registerForRemoteNotifications
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.experimental.ExperimentalNativeApi

/**
 * iOS：APNs 设备令牌由 Swift 的 AppDelegate 收到后经 `PushBridge.onToken`（shared/ios-bridge）写入这里。
 * 已允许通知时，每次启动都向 APNs 注册一次（令牌可能变化）。
 */
object IosPushTokens {
    val token = MutableStateFlow<String?>(null)
}

@Composable
actual fun rememberPushToken(): StateFlow<String?> {
    LaunchedEffect(Unit) {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
            val s = settings?.authorizationStatus
            if (s == UNAuthorizationStatusAuthorized || s == UNAuthorizationStatusProvisional) {
                dispatch_async(dispatch_get_main_queue()) { UIApplication.sharedApplication.registerForRemoteNotifications() }
            }
        }
    }
    return IosPushTokens.token
}

actual val pushPlatform: String? = "ios"

@OptIn(ExperimentalNativeApi::class)
actual val pushEnvironment: String = if (Platform.isDebugBinary) "sandbox" else "production"
