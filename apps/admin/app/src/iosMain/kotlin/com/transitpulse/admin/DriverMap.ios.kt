package com.transitpulse.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
}

object DriverMapBridge {
    var factory: NativeDriverMapFactory? = null
}

@Composable
actual fun DriverMap(pins: List<MapPin>, refreshKey: Int, dark: Boolean, modifier: Modifier, onLabels: (Map<String, String>) -> Unit): Boolean {
    val factory = DriverMapBridge.factory ?: return false
    // 记录上次缩放时的刷新序号：首次有司机位置、或用户点刷新时重新缩放
    var fittedAt by remember { mutableIntStateOf(-1) }
    val fit = pins.isNotEmpty() && fittedAt != refreshKey
    UIKitView(
        factory = { factory.makeView() },
        modifier = modifier,
        update = { view ->
            factory.update(view, pins, fit, dark)
            if (fit) fittedAt = refreshKey
        },
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
    return true
}
