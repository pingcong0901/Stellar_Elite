package com.transitpulse.designsystem

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.transitpulse.core.i18n.permissions

private fun Context.hasLocationPermission() =
    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun Location.toFix() = GeoFix(
    latitude, longitude,
    accuracy = if (hasAccuracy()) accuracy else null,
    speed = if (hasSpeed()) speed else null,
    heading = if (hasBearing()) bearing else null,
)

@SuppressLint("MissingPermission")
@Composable
actual fun LocationUpdates(active: Boolean, onFix: (GeoFix) -> Unit, onDenied: () -> Unit) {
    val context = LocalContext.current
    val ps = strings.permissions
    val fix by rememberUpdatedState(onFix)
    val denied by rememberUpdatedState(onDenied)
    var granted by remember { mutableStateOf(context.hasLocationPermission()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted = result.values.any { it }
        if (!granted) denied()
    }
    LaunchedEffect(active) {
        if (active && !granted) launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    DisposableEffect(active, granted) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (!active || !granted || manager == null) return@DisposableEffect onDispose { }
        val listener = LocationListener { location -> fix(location.toFix()) }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter {
            runCatching { manager.isProviderEnabled(it) }.getOrDefault(false)
        }
        // 先给一次最近位置，免得等第一次回调
        providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }?.let { fix(it.toFix()) }
        providers.forEach { p ->
            runCatching { manager.requestLocationUpdates(p, 30_000L, 25f, listener, Looper.getMainLooper()) }
        }
        // 前台服务：App 切到后台也继续定位（通知栏显示“上班中 · 正在共享位置”）
        BackgroundServices.startDuty(context, ps.dutyNotificationTitle, ps.dutyNotificationText, ps.dutyChannel)
        onDispose {
            runCatching { manager.removeUpdates(listener) }
            BackgroundServices.stopDuty(context)
        }
    }
}
