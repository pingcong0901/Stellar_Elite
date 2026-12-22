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
import com.google.maps.android.compose.Polyline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.maps.android.compose.rememberCameraPositionState

private val KualaLumpur = LatLng(3.1390, 101.6869)

@Composable
actual fun DriverMap(
    pins: List<MapPin>, refreshKey: Int, dark: Boolean, modifier: Modifier, me: GeoFix?, bottomPadding: Int,
    selectedId: String?, track: List<MapPoint>, onPinClick: (String) -> Unit, onLabels: (Map<String, String>) -> Unit,
): Boolean {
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
        if (track.size >= 2) {
            Polyline(points = track.map { LatLng(it.lat, it.lng) }, color = Color(0xFF2F6BFF), width = with(density) { 5.dp.toPx() },
                jointType = com.google.android.gms.maps.model.JointType.ROUND)
        }
        pins.forEach { p ->
            val icon = remember(p.heading.toInt() / 5, p.plate, p.busy, p.id == selectedId, density.density) {
                BitmapDescriptorFactory.fromBitmap(arrowBitmap(p.heading, p.plate, p.busy, p.id == selectedId, density.density))
            }
            Marker(
                state = MarkerState(position = LatLng(p.lat, p.lng)),
                title = p.title,
                snippet = p.snippet,
                icon = icon,
                anchor = androidx.compose.ui.geometry.Offset(0.5f, ARROW_ANCHOR_Y),
                zIndex = if (p.id == selectedId) 2f else 1f,
                onClick = { onPinClick(p.id); false },
            )
        }
    }
    return true
}

/** 箭头中心在位图里的纵向位置（0–1）：上面是箭头，下面是车牌。 */
private const val ARROW_ANCHOR_Y = 0.32f

/** 三角箭头（按 [heading] 旋转）+ 下方车牌标签。 */
private fun arrowBitmap(heading: Double, plate: String?, busy: Boolean, selected: Boolean, density: Float): android.graphics.Bitmap {
    val arrow = 34f * density
    val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * density; typeface = android.graphics.Typeface.DEFAULT_BOLD; color = android.graphics.Color.WHITE
    }
    val label = plate.orEmpty()
    val labelW = if (label.isEmpty()) 0f else textPaint.measureText(label) + 12f * density
    val labelH = if (label.isEmpty()) 0f else 20f * density
    val w = maxOf(arrow, labelW).toInt() + 4
    val h = (arrow * 2 + 4).toInt()   // 箭头在上半部，车牌在箭头下方
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val cx = w / 2f
    val cy = h * ARROW_ANCHOR_Y
    val fill = if (busy) 0xFF2F6BFF.toInt() else 0xFF22A06B.toInt()
    c.save()
    c.rotate(if (heading >= 0) heading.toFloat() else 0f, cx, cy)
    val r = arrow / 2f
    val path = android.graphics.Path().apply {
        moveTo(cx, cy - r)                       // 尖端朝行驶方向
        lineTo(cx + r * 0.78f, cy + r * 0.85f)
        lineTo(cx, cy + r * 0.45f)
        lineTo(cx - r * 0.78f, cy + r * 0.85f)
        close()
    }
    c.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = fill })
    c.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeWidth = (if (selected) 3.5f else 2f) * density
        color = if (selected) 0xFFFFB020.toInt() else android.graphics.Color.WHITE; strokeJoin = android.graphics.Paint.Join.ROUND
    })
    c.restore()
    if (label.isNotEmpty()) {
        val top = cy + r + 4f * density
        val rect = android.graphics.RectF(cx - labelW / 2, top, cx + labelW / 2, top + labelH)
        c.drawRoundRect(rect, labelH / 2, labelH / 2, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6141414.toInt() })
        c.drawText(label, cx - textPaint.measureText(label) / 2, rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2, textPaint)
    }
    return bmp
}

private const val DARK_MAP_STYLE = """[
 {"elementType":"geometry","stylers":[{"color":"#1d1d1f"}]},
 {"elementType":"labels.text.fill","stylers":[{"color":"#9a9aa0"}]},
 {"elementType":"labels.text.stroke","stylers":[{"color":"#1d1d1f"}]},
 {"featureType":"road","elementType":"geometry","stylers":[{"color":"#3a3a3c"}]},
 {"featureType":"water","elementType":"geometry","stylers":[{"color":"#0b1a2e"}]},
 {"featureType":"poi","stylers":[{"visibility":"off"}]}
]"""
