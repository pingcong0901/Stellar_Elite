package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.CLAccuracyAuthorization
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAuthorizationStatusNotDetermined
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIBackgroundRefreshStatus
import platform.UIKit.registerForRemoteNotifications
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual object LocalFlags {
    actual fun get(key: String): Boolean = NSUserDefaults.standardUserDefaults.boolForKey(key)
    actual fun set(key: String, value: Boolean) = NSUserDefaults.standardUserDefaults.setBool(value, key)
    actual fun getString(key: String): String? = NSUserDefaults.standardUserDefaults.stringForKey(key)
    actual fun setString(key: String, value: String?) {
        if (value == null) NSUserDefaults.standardUserDefaults.removeObjectForKey(key) else NSUserDefaults.standardUserDefaults.setObject(value, key)
    }
}

actual val isAndroidPlatform: Boolean = false

private fun main(block: () -> Unit) = dispatch_async(dispatch_get_main_queue()) { block() }

/** 位置授权：系统回调或 App 回到前台（授权框关闭）时完成等待中的申请。 */
private object LocationAuth {
    // Kotlin/Native 的 object 不能直接继承 NSObject（Release 链接时编译器崩溃），委托单独做成类
    private val delegate = LocationAuthDelegate()
    val manager: CLLocationManager = CLLocationManager().also { it.delegate = delegate }
    private var pending: (() -> Unit)? = null

    fun await(block: () -> Unit) {
        pending?.invoke()
        pending = block
    }

    fun finish() { val p = pending; pending = null; p?.invoke() }
}

private class LocationAuthDelegate : NSObject(), CLLocationManagerDelegateProtocol {
    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        if (manager.authorizationStatus != kCLAuthorizationStatusNotDetermined) LocationAuth.finish()
    }
}

private object IosPermissionCenter : PermissionCenter {
    private var notificationStatus: PermissionStatus = PermissionStatus.NOT_ASKED

    init {
        refreshNotifications()
        // 系统授权框关闭后 App 会重新变为活跃：完成等待中的位置申请（例如“保持仅在使用期间允许”时系统不回调）
        NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ ->
            refreshNotifications()
            LocationAuth.finish()
        }
    }

    private fun asked(p: AppPermission) = LocalFlags.get("perm_asked_${p.name}")
    private fun markAsked(p: AppPermission) = LocalFlags.set("perm_asked_${p.name}", true)

    private fun refreshNotifications(then: (() -> Unit)? = null) {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
            val s = when (settings?.authorizationStatus) {
                UNAuthorizationStatusAuthorized -> PermissionStatus.GRANTED
                UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral -> PermissionStatus.LIMITED
                UNAuthorizationStatusDenied -> PermissionStatus.DENIED
                UNAuthorizationStatusNotDetermined -> PermissionStatus.NOT_ASKED
                else -> PermissionStatus.NOT_ASKED
            }
            main { notificationStatus = s; then?.invoke() }
        }
    }

    private fun media(type: String?): PermissionStatus = when (AVCaptureDevice.authorizationStatusForMediaType(type)) {
        AVAuthorizationStatusAuthorized -> PermissionStatus.GRANTED
        AVAuthorizationStatusNotDetermined -> PermissionStatus.NOT_ASKED
        else -> PermissionStatus.DENIED
    }

    override fun status(permission: AppPermission): PermissionStatus = when (permission) {
        AppPermission.LOCATION -> {
            val m = LocationAuth.manager
            when (m.authorizationStatus) {
                kCLAuthorizationStatusAuthorizedAlways, kCLAuthorizationStatusAuthorizedWhenInUse ->
                    if (m.accuracyAuthorization == CLAccuracyAuthorization.CLAccuracyAuthorizationReducedAccuracy) PermissionStatus.LIMITED
                    else PermissionStatus.GRANTED
                kCLAuthorizationStatusNotDetermined -> PermissionStatus.NOT_ASKED
                else -> PermissionStatus.DENIED
            }
        }
        AppPermission.LOCATION_ALWAYS -> when (LocationAuth.manager.authorizationStatus) {
            kCLAuthorizationStatusAuthorizedAlways -> PermissionStatus.GRANTED
            kCLAuthorizationStatusNotDetermined -> PermissionStatus.NOT_ASKED
            kCLAuthorizationStatusAuthorizedWhenInUse -> if (asked(permission)) PermissionStatus.DENIED else PermissionStatus.NOT_ASKED
            else -> PermissionStatus.DENIED
        }
        AppPermission.PHOTOS -> when (PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite)) {
            PHAuthorizationStatusAuthorized -> PermissionStatus.GRANTED
            PHAuthorizationStatusLimited -> PermissionStatus.LIMITED
            PHAuthorizationStatusNotDetermined -> PermissionStatus.NOT_ASKED
            else -> PermissionStatus.DENIED
        }
        AppPermission.FILES -> PermissionStatus.NOT_REQUIRED
        AppPermission.MICROPHONE -> media(AVMediaTypeAudio)
        AppPermission.CAMERA -> media(AVMediaTypeVideo)
        AppPermission.NOTIFICATIONS -> { refreshNotifications(); notificationStatus }
        AppPermission.BACKGROUND_REFRESH ->
            if (UIApplication.sharedApplication.backgroundRefreshStatus == UIBackgroundRefreshStatus.UIBackgroundRefreshStatusAvailable)
                PermissionStatus.GRANTED else PermissionStatus.DENIED
    }

    override fun request(permission: AppPermission, done: (PermissionStatus) -> Unit) {
        val current = status(permission)
        if (current == PermissionStatus.GRANTED || current == PermissionStatus.NOT_REQUIRED) { done(current); return }
        if (current != PermissionStatus.NOT_ASKED || permission == AppPermission.BACKGROUND_REFRESH) {
            // iOS 只问一次：之后只能在系统设置里改
            openSettings(); done(current); return
        }
        markAsked(permission)
        when (permission) {
            AppPermission.LOCATION -> {
                LocationAuth.await { done(status(permission)) }
                LocationAuth.manager.requestWhenInUseAuthorization()
            }
            AppPermission.LOCATION_ALWAYS -> {
                // 未决定时系统先问“使用期间”，之后再问是否改为“始终”
                LocationAuth.await { done(status(permission)) }
                LocationAuth.manager.requestAlwaysAuthorization()
            }
            AppPermission.PHOTOS -> PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { _ ->
                main { done(status(permission)) }
            }
            AppPermission.MICROPHONE -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeAudio) { _ -> main { done(status(permission)) } }
            AppPermission.CAMERA -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { _ -> main { done(status(permission)) } }
            AppPermission.NOTIFICATIONS -> UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
                UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
            ) { granted, _ ->
                main {
                    // 允许后向 APNs 注册，拿到推送令牌（见 PushRegistration）
                    if (granted) UIApplication.sharedApplication.registerForRemoteNotifications()
                    refreshNotifications { done(notificationStatus) }
                }
            }
            AppPermission.FILES, AppPermission.BACKGROUND_REFRESH -> done(current)
        }
    }

    override fun openSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any?>(), null)
    }
}

@Composable
actual fun rememberPermissionCenter(): PermissionCenter = remember { IosPermissionCenter }

