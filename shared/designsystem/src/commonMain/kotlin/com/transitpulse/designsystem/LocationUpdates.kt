package com.transitpulse.designsystem

import androidx.compose.runtime.Composable

/** 一次定位结果；[speed] 米 / 秒，[heading] 度。 */
data class GeoFix(val lat: Double, val lng: Double, val accuracy: Float? = null, val speed: Float? = null, val heading: Float? = null)

/**
 * [active] 为 true 时（司机上班）请求定位权限并持续回调位置（约 30 秒 / 25 米一次）；
 * 为 false 或离开界面时停止。用户拒绝权限时调用 [onDenied]。桌面端不定位。
 * 只在 App 前台时定位（未申请后台定位权限）。
 */
@Composable
expect fun LocationUpdates(active: Boolean, onFix: (GeoFix) -> Unit, onDenied: () -> Unit)
