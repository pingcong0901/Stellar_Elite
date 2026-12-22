package com.transitpulse.designsystem

import androidx.compose.runtime.Composable

/** 桌面端没有定位：司机端桌面版仅供调试。 */
@Composable
actual fun LocationUpdates(active: Boolean, onFix: (GeoFix) -> Unit, onDenied: () -> Unit) = Unit
