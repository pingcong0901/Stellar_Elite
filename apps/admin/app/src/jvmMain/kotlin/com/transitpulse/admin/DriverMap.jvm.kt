package com.transitpulse.admin

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.LocationRepository
import com.transitpulse.core.i18n.workspace
import com.transitpulse.designsystem.strings
import org.jetbrains.skia.Image as SkiaImage
import org.koin.compose.koinInject
import com.transitpulse.designsystem.GeoFix

/** 桌面：服务器生成的静态地图（桌面不定位，[me] 不使用）（随司机位置一起刷新）；司机用字母标注，与下方列表对应；选中司机时画出今天的轨迹。 */
@Composable
actual fun DriverMap(
    pins: List<MapPin>, refreshKey: Int, dark: Boolean, modifier: Modifier, me: GeoFix?, bottomPadding: Int,
    selectedId: String?, track: List<MapPoint>, onPinClick: (String) -> Unit, onLabels: (Map<String, String>) -> Unit,
): Boolean {
    val repo: LocationRepository = koinInject()
    val language = strings.language.code
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    val pinKey = pins.joinToString { "${it.id}:${it.lat}:${it.lng}" }
    BoxWithConstraints(modifier) {
        val w = maxWidth.value.toInt().coerceIn(200, 640)
        val h = maxHeight.value.toInt().coerceIn(200, 640)
        // 静态图不能点击：在下方司机卡片上点选司机，地图同时画出该司机今天的轨迹
        LaunchedEffect(pinKey, refreshKey, dark, w, h, selectedId, track.size) {
            runCatching { repo.staticMap(w, h, dark, language, trackDriver = selectedId) }
                .onSuccess { m -> image = SkiaImage.makeFromEncoded(m.png).toComposeImageBitmap(); onLabels(m.labels); failed = false }
                .onFailure { failed = true }
        }
        val img = image
        if (img != null) Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        else Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
            Text(if (failed) strings.workspace.mapUnavailable else strings.loading, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
        }
    }
    return true
}
