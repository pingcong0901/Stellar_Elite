package com.transitpulse.admin

import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.transitpulse.designsystem.GeoFix
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState

private val KualaLumpur = LatLng(3.1390, 101.6869)

@Composable
actual fun DriverMap(pins: List<MapPin>, refreshKey: Int, dark: Boolean, modifier: Modifier, me: GeoFix?, bottomPadding: Int, onLabels: (Map<String, String>) -> Unit): Boolean {
    val context = LocalContext.current
    val hasKey = remember {
        runCatching {
            context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
                .metaData?.getString("com.google.android.geo.API_KEY")
        }.getOrNull()?.isNotBlank() == true
    }
    if (!hasKey) return false
    val camera = rememberCameraPositionState { position = com.google.android.gms.maps.model.CameraPosition.fromLatLngZoom(KualaLumpur, 10f) }
    // 默认以管理员当前位置为中心；拿不到位置时第一次有司机位置就缩放到全部司机
    var centeredOnMe by remember { mutableStateOf(false) }
    var fitted by remember { mutableStateOf(false) }
    LaunchedEffect(me != null) {
        if (me == null || centeredOnMe) return@LaunchedEffect
        runCatching { camera.animate(CameraUpdateFactory.newLatLngZoom(LatLng(me.lat, me.lng), 13f)) }
        centeredOnMe = true
    }
    LaunchedEffect(pins.isNotEmpty(), refreshKey) {
        if (pins.isEmpty() || centeredOnMe || (fitted && refreshKey == 0)) return@LaunchedEffect
        val update = if (pins.size == 1) CameraUpdateFactory.newLatLngZoom(LatLng(pins[0].lat, pins[0].lng), 14f)
        else CameraUpdateFactory.newLatLngBounds(LatLngBounds.builder().apply { pins.forEach { include(LatLng(it.lat, it.lng)) } }.build(), 120)
        runCatching { camera.animate(update) }
        fitted = true
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    GoogleMap(
        modifier = modifier,
        cameraPositionState = camera,
        // me 不为空说明已有定位权限：显示系统蓝点（只在本机显示）
        properties = MapProperties(mapStyleOptions = if (dark) MapStyleOptions(DARK_MAP_STYLE) else null, isMyLocationEnabled = me != null),
        uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false, myLocationButtonEnabled = me != null),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = with(density) { bottomPadding.toDp() }),
    ) {
        pins.forEach { p ->
            Marker(
                state = MarkerState(position = LatLng(p.lat, p.lng)),
                title = p.title,
                snippet = p.snippet,
                icon = BitmapDescriptorFactory.defaultMarker(if (p.busy) BitmapDescriptorFactory.HUE_AZURE else BitmapDescriptorFactory.HUE_GREEN),
            )
        }
    }
    return true
}

private const val DARK_MAP_STYLE = """[
 {"elementType":"geometry","stylers":[{"color":"#1d1d1f"}]},
 {"elementType":"labels.text.fill","stylers":[{"color":"#9a9aa0"}]},
 {"elementType":"labels.text.stroke","stylers":[{"color":"#1d1d1f"}]},
 {"featureType":"road","elementType":"geometry","stylers":[{"color":"#3a3a3c"}]},
 {"featureType":"water","elementType":"geometry","stylers":[{"color":"#0b1a2e"}]},
 {"featureType":"poi","stylers":[{"visibility":"off"}]}
]"""
