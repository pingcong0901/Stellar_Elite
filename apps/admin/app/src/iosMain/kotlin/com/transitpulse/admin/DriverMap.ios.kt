package com.transitpulse.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import com.transitpulse.designsystem.GeoFix
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import platform.UIKit.UIView

/**
 * 由 Swift 实现的 Google 地图视图（GoogleMaps iOS SDK 通过 Swift Package 引入，见 iosApp/project.yml 与 App.swift）。
 * Swift 在启动时设置 [DriverMapBridge.factory]；没有配置 Key 时不设置，定位页只显示列表。
 */
interface NativeDriverMapFactory {
    fun makeView(): UIView
    /** [fit] = 需要把镜头缩放到全部司机（首次有位置或用户点了刷新）。 */
    fun update(view: UIView, pins: List<MapPin>, fit: Boolean, dark: Boolean)
    /** 把镜头移到管理员当前位置并显示系统蓝点（只在本机显示）。 */
    fun center(view: UIView, lat: Double, lng: Double)
    /** 地图底部被浮层遮住的高度（点）。 */
    fun setBottomPadding(view: UIView, points: Double)
}

object DriverMapBridge {
    var factory: NativeDriverMapFactory? = null
}

@Composable
actual fun DriverMap(pins: List<MapPin>, refreshKey: Int, dark: Boolean, modifier: Modifier, me: GeoFix?, bottomPadding: Int, onLabels: (Map<String, String>) -> Unit): Boolean {
    val factory = DriverMapBridge.factory ?: return false
    // 记录上次缩放时的刷新序号：首次有司机位置、或用户点刷新时重新缩放
    var fittedAt by remember { mutableIntStateOf(-1) }
    var centeredOnMe by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density
    // 默认以管理员当前位置为中心；拿不到位置时才缩放到全部司机
    val fit = pins.isNotEmpty() && fittedAt != refreshKey && !centeredOnMe && me == null
    UIKitView(
        factory = { factory.makeView() },
        modifier = modifier,
        update = { view ->
            factory.update(view, pins, fit, dark)
            factory.setBottomPadding(view, bottomPadding / density.toDouble())
            if (fit) fittedAt = refreshKey
            if (me != null && !centeredOnMe) { factory.center(view, me.lat, me.lng); centeredOnMe = true }
        },
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
    return true
}
