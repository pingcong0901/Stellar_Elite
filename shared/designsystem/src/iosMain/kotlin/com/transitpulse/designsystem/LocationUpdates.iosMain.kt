package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.CoreLocation.kCLLocationAccuracyNearestTenMeters
import platform.Foundation.NSBundle
import platform.Foundation.NSError
import platform.Foundation.timeIntervalSince1970
import platform.darwin.NSObject

private class LocationDelegate(
    val onFix: (GeoFix) -> Unit,
    val onDenied: () -> Unit,
) : NSObject(), CLLocationManagerDelegateProtocol {
    private var lastSent = 0.0

    @OptIn(ExperimentalForeignApi::class)
    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
        val loc = didUpdateLocations.lastOrNull() as? CLLocation ?: return
        val time = loc.timestamp.timeIntervalSince1970
        if (time - lastSent < 30.0) return   // 约 30 秒一次
        lastSent = time
        val (lat, lng) = loc.coordinate.useContents { latitude to longitude }
        onFix(GeoFix(
            lat, lng,
            accuracy = loc.horizontalAccuracy.takeIf { it >= 0 }?.toFloat(),
            speed = loc.speed.takeIf { it >= 0 }?.toFloat(),
            heading = loc.course.takeIf { it >= 0 }?.toFloat(),
        ))
    }

    override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) = Unit

    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        val status = manager.authorizationStatus
        if (status == kCLAuthorizationStatusDenied || status == kCLAuthorizationStatusRestricted) onDenied()
        else manager.startUpdatingLocation()
    }
}

@Composable
actual fun LocationUpdates(active: Boolean, onFix: (GeoFix) -> Unit, onDenied: () -> Unit) {
    val fix by rememberUpdatedState(onFix)
    val denied by rememberUpdatedState(onDenied)
    val manager = remember { CLLocationManager() }
    val delegate = remember { LocationDelegate({ fix(it) }, { denied() }) }
    DisposableEffect(active) {
        if (!active) return@DisposableEffect onDispose { }
        manager.delegate = delegate
        manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        manager.distanceFilter = 25.0
        // 司机端声明了后台定位（UIBackgroundModes 含 location）：上班期间切到后台继续定位，状态栏显示定位标志。
        // 没有声明时设置 allowsBackgroundLocationUpdates 会直接崩溃，所以先检查。
        val modes = NSBundle.mainBundle.objectForInfoDictionaryKey("UIBackgroundModes") as? List<*>
        if (modes?.contains("location") == true) {
            manager.allowsBackgroundLocationUpdates = true
            manager.pausesLocationUpdatesAutomatically = false
            manager.showsBackgroundLocationIndicator = true
        }
        manager.requestWhenInUseAuthorization()
        manager.startUpdatingLocation()
        onDispose { manager.stopUpdatingLocation() }
    }
}
