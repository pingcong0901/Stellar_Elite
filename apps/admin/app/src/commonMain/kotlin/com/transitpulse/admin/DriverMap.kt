package com.transitpulse.admin

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.transitpulse.designsystem.GeoFix

/** 地图上的一位司机（只含上班中且有位置的司机）。[busy] = 行程中。 */
data class MapPin(
    val id: String,
    val lat: Double,
    val lng: Double,
    val title: String,
    val snippet: String,
    val busy: Boolean,
)

/**
 * 定位页的内嵌地图：Android = Google Maps SDK（Compose），iOS = Google Maps SDK（由 Swift 提供视图），
 * 桌面 = 服务器生成的静态地图（Google 没有桌面原生 SDK）。
 * [labels]：桌面静态地图上每位司机的字母（driverId → "A"），用于列表对照；其他平台为空。
 * [me]：管理员自己的当前位置（只在本机显示、用于默认镜头，不上传）；有位置时镜头默认以它为中心，没有时缩放到全部司机。
 * [bottomPadding]：地图底部被浮层（司机卡片、底部栏）遮住的高度，Google 标志与镜头中心会避开。
 * 返回 false 表示本平台地图不可用（例如没有配置 Key），调用方只显示列表。
 */
@Composable
expect fun DriverMap(pins: List<MapPin>, refreshKey: Int, dark: Boolean, modifier: Modifier, me: GeoFix? = null, bottomPadding: Int = 0, onLabels: (Map<String, String>) -> Unit): Boolean
