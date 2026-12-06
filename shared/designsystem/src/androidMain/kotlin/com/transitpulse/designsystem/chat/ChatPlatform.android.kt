package com.transitpulse.designsystem.chat

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

// ---------------------------------------------------------------------
// 录音（AudioRecord → 16 kHz 单声道 WAV，同时得到实时音量）
// ---------------------------------------------------------------------

private class AndroidRecorder : VoiceRecorder {
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val pcm = ByteArrayOutputStream()
    private val levels = mutableListOf<Float>()
    @Volatile private var current = 0f
    @Volatile private var running = false

    @SuppressLint("MissingPermission")
    override fun start(): Boolean = runCatching {
        val min = AudioRecord.getMinBufferSize(Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.MIC, Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 3200) * 2)
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return false }
        r.startRecording()
        record = r; pcm.reset(); synchronized(levels) { levels.clear() }; running = true
        thread = Thread {
            val buf = ByteArray(1600)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) { pcm.write(buf, 0, n); current = Wav.level(buf, n); synchronized(levels) { levels += current } }
            }
        }.apply { isDaemon = true; start() }
        true
    }.getOrDefault(false)

    override fun level() = current

    private fun close() {
        running = false
        thread?.join(500)
        record?.run { runCatching { stop() }; release() }
        record = null
    }

    override fun stop(): RecordedAudio? {
        close()
        val bytes = pcm.toByteArray()
        if (bytes.size < Wav.SAMPLE_RATE / 2) return null
        return RecordedAudio(Wav.encode(bytes), Wav.durationMs(bytes.size), synchronized(levels) { levels.toList() })
    }

    override fun cancel() = close()
}

private class AndroidPlayer(private val context: Context) : AudioPlayer {
    private var player: MediaPlayer? = null
    override fun play(bytes: ByteArray, onEnd: () -> Unit) {
        stop()
        runCatching {
            val file = File(context.cacheDir, "voice-play.wav").apply { writeBytes(bytes) }
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { onEnd() }
                prepare(); start()
            }
        }.onFailure { onEnd() }
    }
    override fun stop() { player?.run { runCatching { stop() }; release() }; player = null }
    override fun positionMs() = runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
}

@Composable
actual fun rememberVoiceRecorder(): VoiceRecorder {
    val r = remember { AndroidRecorder() }
    DisposableEffect(Unit) { onDispose { r.cancel() } }
    return r
}

@Composable
actual fun rememberAudioPlayer(): AudioPlayer {
    val context = LocalContext.current
    val p = remember(context) { AndroidPlayer(context.applicationContext) }
    DisposableEffect(p) { onDispose { p.stop() } }
    return p
}

// ---------------------------------------------------------------------
// 权限
// ---------------------------------------------------------------------

private fun permissionsFor(kind: PermissionKind): Array<String> = when (kind) {
    PermissionKind.MICROPHONE -> arrayOf(Manifest.permission.RECORD_AUDIO)
    PermissionKind.CAMERA -> arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    PermissionKind.PHOTOS -> if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
actual fun rememberPermissionRequest(kind: PermissionKind): ((Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val needed = permissionsFor(kind)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // 相机：录像还需要麦克风，但只有相机也能拍照
        val ok = if (kind == PermissionKind.CAMERA) result[Manifest.permission.CAMERA] == true
                 || context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                 else result.values.any { it }
        pending?.invoke(ok); pending = null
    }
    return { done ->
        if (needed.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) done(true)
        else { pending = done; launcher.launch(needed) }
    }
}

// ---------------------------------------------------------------------
// 打开附件：存到“下载/TransitPulse”，再交给系统选择打开方式
// ---------------------------------------------------------------------

@Composable
actual fun rememberAttachmentOpener(): (ByteArray, String, String?) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { bytes, name, mime ->
            runCatching {
                val type = mime ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                    ?: "application/octet-stream"
                val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.MIME_TYPE, type)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/TransitPulse")
                    }
                    val u = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("insert")
                    context.contentResolver.openOutputStream(u)?.use { it.write(bytes) }
                    u
                } else {
                    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                    Uri.fromFile(File(dir, name).apply { writeBytes(bytes) })
                }
                val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

actual fun decodeImage(bytes: ByteArray): ImageBitmap? = runCatching {
    // 大图先缩小解码，避免内存过大
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

actual fun editPhoto(bytes: ByteArray, quarterTurns: Int, squareCrop: Boolean): ByteArray? = runCatching {
    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    if (squareCrop) {
        val (x, y, s) = PhotoEditMath.squareRect(bmp.width, bmp.height)
        bmp = Bitmap.createBitmap(bmp, x, y, s, s)
    }
    val turns = ((quarterTurns % 4) + 4) % 4
    if (turns != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(90f * turns) }, true)
    ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}.getOrNull()

actual fun avatarJpeg(bytes: ByteArray, side: Int): ByteArray? = runCatching {
    // 先按 2 的幂缩小解码（避免大图占内存），再裁正方形、缩放到 side
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val (x, y, s) = PhotoEditMath.squareRect(bmp.width, bmp.height)
    bmp = Bitmap.createBitmap(bmp, x, y, s, s)
    if (s > side) bmp = Bitmap.createScaledBitmap(bmp, side, side, true)
    ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}.getOrNull()

// ---------------------------------------------------------------------
// 相册（MediaStore）
// ---------------------------------------------------------------------

private class AndroidMediaLibrary(private val context: Context) : MediaLibrary {
    override val available = true
    private val files = MediaStore.Files.getContentUri("external")
    private val mediaFilter = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (" +
        "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE},${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"

    override suspend fun albums(): List<MediaAlbum> = withContext(Dispatchers.IO) {
        val total = count(mediaFilter, null)
        val list = mutableListOf(MediaAlbum(RECENTS, "", total))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            list += MediaAlbum(FAVORITES, "", count("$mediaFilter AND ${MediaStore.MediaColumns.IS_FAVORITE} = 1", null))
        }
        list += MediaAlbum(VIDEOS, "", count("${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}", null))
        val buckets = linkedMapOf<String, Pair<String, Int>>()
        context.contentResolver.query(files, arrayOf(MediaStore.MediaColumns.BUCKET_ID, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME),
            mediaFilter, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                buckets[id] = name to ((buckets[id]?.second ?: 0) + 1)
            }
        }
        list + buckets.map { (id, v) -> MediaAlbum("bucket:$id", v.first, v.second) }
    }

    private fun count(selection: String, args: Array<String>?): Int =
        context.contentResolver.query(files, arrayOf(MediaStore.MediaColumns._ID), selection, args, null)?.use { it.count } ?: 0

    override suspend fun items(albumId: String?, limit: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        var selection = mediaFilter
        var args: Array<String>? = null
        when {
            albumId == FAVORITES && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> selection += " AND ${MediaStore.MediaColumns.IS_FAVORITE} = 1"
            albumId == VIDEOS -> selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
            albumId?.startsWith("bucket:") == true -> { selection += " AND ${MediaStore.MediaColumns.BUCKET_ID} = ?"; args = arrayOf(albumId.removePrefix("bucket:")) }
        }
        val out = mutableListOf<MediaItem>()
        context.contentResolver.query(files, arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT,
        ), selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val video = c.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                out += MediaItem((if (video) "v:" else "i:") + c.getLong(0), video, c.getLong(2), c.getInt(3), c.getInt(4))
            }
        }
        out
    }

    private fun uriOf(item: MediaItem): Uri {
        val id = item.id.substringAfter(':').toLong()
        return ContentUris.withAppendedId(if (item.isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    }

    override suspend fun thumbnail(item: MediaItem, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.contentResolver.loadThumbnail(uriOf(item), Size(sizePx, sizePx), null).asImageBitmap()
            else {
                @Suppress("DEPRECATION")
                val id = item.id.substringAfter(':').toLong()
                @Suppress("DEPRECATION")
                (if (item.isVideo) MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
                 else MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null))?.asImageBitmap()
            }
        }.getOrNull()
    }

    override suspend fun load(item: MediaItem): PickedMedia? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = uriOf(item)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
            val mime = context.contentResolver.getType(uri) ?: if (item.isVideo) "video/mp4" else "image/jpeg"
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: if (item.isVideo) "mp4" else "jpg"
            PickedMedia(bytes, "${item.id.replace(':', '-')}.$ext", mime, item.isVideo, item.width, item.height, item.durationMs)
        }.getOrNull()
    }

    companion object {
        const val RECENTS = "recents"
        const val FAVORITES = "favorites"
        const val VIDEOS = "videos"
    }
}

@Composable
actual fun rememberMediaLibrary(): MediaLibrary {
    val context = LocalContext.current
    return remember(context) { AndroidMediaLibrary(context.applicationContext) }
}

actual val hasChatCamera: Boolean = true
