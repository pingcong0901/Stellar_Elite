package com.transitpulse.designsystem.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.ChatStrings
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.CHAT_MAX_FILE_BYTES
import com.transitpulse.core.model.CHAT_MAX_PICK
import com.transitpulse.core.model.ChatReceipts
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.GeoFix
import com.transitpulse.designsystem.LocationUpdates
import com.transitpulse.designsystem.PageHeader
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** 输入框 + 右侧发送（相册、文件发送前共用）。 */
@Composable
private fun CaptionSendBar(caption: String, onCaption: (String) -> Unit, enabled: Boolean, leading: @Composable () -> Unit = {}, onSend: () -> Unit) {
    val c = strings.chat
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        leading()
        Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (caption.isEmpty()) Text(c.addCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(caption, { onCaption(it.take(1000)) }, maxLines = 3,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth())
        }
        Button(onClick = onSend, enabled = enabled) { Text(c.send) }
    }
}

private fun ChatStrings.albumTitle(a: MediaAlbum) = when (a.id) {
    "recents" -> recents
    "favorites" -> favorites
    "videos" -> videos
    else -> a.title
}

/**
 * 我们自己的相册：顶部“最近项目 ▾”可切换相簿（个人收藏、视频、用户相簿）；最多选 10 项照片 / 视频。
 * 选了任意一项后：左下“编辑”、中间配文、右下“发送”。
 */
@Composable
internal fun AlbumScreen(onClose: () -> Unit, onSend: (List<PickedMedia>, String) -> Unit) {
    val library = rememberMediaLibrary()
    val askPhotos = rememberPermissionRequest(PermissionKind.PHOTOS)
    val scope = rememberCoroutineScope()
    val c = strings.chat
    var granted by remember { mutableStateOf<Boolean?>(null) }
    var albums by remember { mutableStateOf<List<MediaAlbum>>(emptyList()) }
    var album by remember { mutableStateOf<MediaAlbum?>(null) }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var selected by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var caption by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<MediaItem?>(null) }
    val edits = remember { mutableStateOf(mapOf<String, PickedMedia>()) }

    LaunchedEffect(Unit) { askPhotos { granted = it } }
    LaunchedEffect(granted) {
        if (granted == true) {
            albums = runCatching { library.albums() }.getOrDefault(emptyList())
            album = albums.firstOrNull()
        }
    }
    LaunchedEffect(album) { if (granted == true) items = runCatching { library.items(album?.id) }.getOrDefault(emptyList()) }
    notice?.let { PlatformAlert(c.album, it, listOf(AlertAction(c.done))) { notice = null } }

    editing?.let { item ->
        PhotoEditor(item, library, edits.value[item.id], onDone = { edited -> if (edited != null) edits.value = edits.value + (item.id to edited); editing = null })
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PageHeader("", onBack = onClose) {}
        // 顶部居中：当前相簿 + 下拉
        Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
            Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(album?.let { c.albumTitle(it) } ?: c.recents, fontWeight = FontWeight.SemiBold)
                Icon(AppIcons.ExpandMore, null)
            }
            DropdownMenu(menu, { menu = false }) {
                albums.forEach { a ->
                    DropdownMenuItem(text = { Text("${c.albumTitle(a)}  ${a.count}") }, onClick = { menu = false; album = a })
                }
            }
        }
        if (granted == false) Text(c.photosDenied, modifier = Modifier.padding(24.dp))
        LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.weight(1f)) {
            items(items, key = { it.id }) { item ->
                val index = selected.indexOfFirst { it.id == item.id }
                MediaCell(item, library, index, edited = item.id in edits.value) {
                    selected = when {
                        index >= 0 -> selected.filterNot { it.id == item.id }
                        selected.size >= CHAT_MAX_PICK -> { notice = c.maxTen; selected }
                        else -> selected + item
                    }
                }
            }
        }
        if (selected.isNotEmpty()) CaptionSendBar(caption, { caption = it }, enabled = !busy, leading = {
            val first = selected.firstOrNull { !it.isVideo }
            TextButton(onClick = { first?.let { editing = it } }, enabled = first != null && !busy) { Text(c.edit) }
        }) {
            busy = true
            scope.launch {
                val loaded = selected.mapNotNull { item -> edits.value[item.id] ?: library.load(item) }
                val tooBig = loaded.any { it.bytes.size > CHAT_MAX_FILE_BYTES }
                if (tooBig) { notice = c.fileTooLarge; busy = false; return@launch }
                onSend(loaded, caption.trim())
                busy = false
            }
        }
    }
}

@Composable
private fun MediaCell(item: MediaItem, library: MediaLibrary, index: Int, edited: Boolean, onToggle: () -> Unit) {
    var thumb by remember(item.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.id) { thumb = runCatching { library.thumbnail(item, 300) }.getOrNull() }
    Box(Modifier.aspectRatio(1f).padding(1.dp).background(Color.Gray.copy(alpha = 0.2f)).clickable(onClick = onToggle)) {
        thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
        if (item.isVideo) Text(ChatReceipts.duration(item.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp))
        if (edited) Icon(AppIcons.Edit, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(14.dp))
        Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp).clip(CircleShape)
            .background(if (index >= 0) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.25f))
            .border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
            if (index >= 0) Text((index + 1).toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** 照片编辑：旋转、裁成正方形、还原。 */
@Composable
private fun PhotoEditor(item: MediaItem, library: MediaLibrary, @Suppress("UNUSED_PARAMETER") current: PickedMedia?, onDone: (PickedMedia?) -> Unit) {
    val c = strings.chat
    var original by remember { mutableStateOf<PickedMedia?>(null) }
    var turns by remember { mutableIntStateOf(0) }
    var square by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.id) { original = library.load(item) }
    LaunchedEffect(original, turns, square) {
        val o = original ?: return@LaunchedEffect
        preview = decodeImage(if (turns == 0 && !square) o.bytes else editPhoto(o.bytes, turns, square) ?: o.bytes)
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onDone(null) }) { Text(c.cancel, color = Color.White) }
            TextButton(onClick = {
                val o = original ?: return@TextButton onDone(null)
                if (turns == 0 && !square) { onDone(o); return@TextButton }
                val bytes = editPhoto(o.bytes, turns, square) ?: o.bytes
                onDone(PickedMedia(bytes, o.fileName.substringBeforeLast('.') + "-edit.jpg", "image/jpeg", false))
            }) { Text(c.done, color = MaterialTheme.colorScheme.primary) }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            preview?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(12.dp)) }
                ?: CircularProgressIndicator(color = Color.White)
        }
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            OutlinedButton(onClick = { turns = (turns + 1) % 4 }) { Text(c.rotate, color = Color.White) }
            OutlinedButton(onClick = { square = !square }) { Text(c.crop + if (square) " ✓" else "", color = Color.White) }
            OutlinedButton(onClick = { turns = 0; square = false }) { Text(c.reset, color = Color.White) }
        }
    }
}

/** 选好文件后：文件名与大小，左边配文、右边发送。 */
@Composable
internal fun FileSendSheet(name: String, size: Long, onCancel: () -> Unit, onSend: (String) -> Unit) {
    val c = strings.chat
    var caption by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PageHeader(c.file, onBack = onCancel)
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(96.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFFFF9F0A).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(AppIcons.File, null, tint = Color(0xFFFF9F0A), modifier = Modifier.size(48.dp))
            }
            Text(name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp, start = 24.dp, end = 24.dp))
            Text(ChatReceipts.size(size), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        CaptionSendBar(caption, { caption = it }, enabled = true) { onSend(caption.trim()) }
    }
}

/**
 * 发送位置：上方全屏地图（当前位置），下方面板：“共享实时位置”（选 30 分钟 / 1 小时 / 8 小时后直接发送）、
 * “发送当前位置”，以及周边地点（点一下直接发送）。
 */
@Composable
internal fun LocationSheet(onClose: () -> Unit, onSendLocation: (Double, Double, String?) -> Unit, onShareLive: (Double, Double, Long) -> Unit) {
    val repo: ChatRepository = koinInject()
    val c = strings.chat
    val language = strings.language.code
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var fix by remember { mutableStateOf<GeoFix?>(null) }
    var denied by remember { mutableStateOf(false) }
    var map by remember { mutableStateOf<ImageBitmap?>(null) }
    var places by remember { mutableStateOf<List<ChatRepository.NearbyPlace>>(emptyList()) }
    var askLive by remember { mutableStateOf(false) }
    LocationUpdates(active = true, onFix = { if (fix == null) fix = it }, onDenied = { denied = true })
    LaunchedEffect(fix != null, dark) {
        val f = fix ?: return@LaunchedEffect
        map = runCatching { decodeImage(repo.mapImage(f.lat, f.lng, 640, 520, dark, language)) }.getOrNull()
        places = runCatching { repo.nearby(f.lat, f.lng, language) }.getOrDefault(emptyList())
    }
    if (askLive) fix?.let { f ->
        PlatformAlert(c.shareLive, c.liveFor, listOf(
            AlertAction(c.min30) { onShareLive(f.lat, f.lng, 30) },
            AlertAction(c.hour1) { onShareLive(f.lat, f.lng, 60) },
            AlertAction(c.hour8) { onShareLive(f.lat, f.lng, 480) },
            AlertAction(c.cancel, AlertAction.Style.CANCEL),
        )) { askLive = false }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Gray.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            map?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                ?: Text(if (denied) c.locationDenied else c.locating, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            CameraCloseButton(onClose, Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing))
        }
        Column(Modifier.fillMaxWidth().weight(1f).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { askLive = true }, enabled = fix != null, modifier = Modifier.fillMaxWidth()) { Text(c.shareLive) }
                OutlinedButton(onClick = { fix?.let { onSendLocation(it.lat, it.lng, null) } }, enabled = fix != null, modifier = Modifier.fillMaxWidth()) {
                    Text(c.sendCurrent)
                }
            }
            Text(c.nearby, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(places) { p ->
                    Row(Modifier.fillMaxWidth().clickable { onSendLocation(p.lat, p.lng, p.name) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(AppIcons.Location, null, tint = Color(0xFFFF375F))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 52.dp), thickness = 0.5.dp)
                }
            }
        }
    }
}
