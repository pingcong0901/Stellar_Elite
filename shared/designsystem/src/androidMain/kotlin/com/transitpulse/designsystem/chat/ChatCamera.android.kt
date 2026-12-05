package com.transitpulse.designsystem.chat

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.VideoView
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.transitpulse.core.i18n.chat
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.delay
import java.io.File

private sealed interface Shot {
    data class Photo(val bytes: ByteArray, val w: Int, val h: Int) : Shot
    data class Video(val file: File, val durationMs: Long) : Shot
}

/** Android：CameraX 预览 + 拍照 + 录像（最长 [maxVideoMs]），拍完显示画面与“取消 / 发送”。 */
@SuppressLint("MissingPermission")
@Composable
actual fun ChatCameraView(maxVideoMs: Long, onCaptured: (CapturedMedia) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = context as? LifecycleOwner
    val c = strings.chat
    var front by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf<Shot?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var startedAt by remember { mutableStateOf(0L) }
    var bindKey by remember { mutableIntStateOf(0) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val videoCapture = remember {
        VideoCapture.withOutput(Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.HD)).build())
    }
    val hasAudio = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    DisposableEffect(front, bindKey, shot == null) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        if (owner != null && shot == null) future.addListener({
            provider = future.get()
            runCatching {
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                provider?.unbindAll()
                provider?.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
                    preview, imageCapture, videoCapture)
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { future.get().unbindAll() } }
    }

    fun stopRecording() { recording?.stop(); recording = null }

    LaunchedEffect(recording) {
        while (recording != null) {
            val elapsed = System.currentTimeMillis() - startedAt
            progress = (elapsed.toFloat() / maxVideoMs).coerceIn(0f, 1f)
            if (elapsed >= maxVideoMs) stopRecording()
            delay(50)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = shot) {
            null -> {
                AndroidView({ previewView }, Modifier.fillMaxSize())
                CameraCloseButton(onClose, Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing))
                IconButton(onClick = { front = !front }, enabled = recording == null,
                    modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)) {
                    Icon(AppIcons.SwitchCamera, null, tint = Color.White)
                }
                Text(c.cameraHint, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 128.dp))
                ShutterButton(
                    recording = recording != null, progress = progress,
                    onTap = {
                        if (recording != null) return@ShutterButton
                        imageCapture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) {
                                val buffer = image.planes[0].buffer
                                val raw = ByteArray(buffer.remaining()).also { buffer.get(it) }
                                val rotation = image.imageInfo.rotationDegrees
                                image.close()
                                // 按拍摄方向转正；前置镜头保持系统默认（不镜像）
                                val bytes = if (rotation != 0) editPhoto(raw, rotation / 90, false) ?: raw else raw
                                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                                shot = Shot.Photo(bytes, opts.outWidth, opts.outHeight)
                            }
                            override fun onError(exception: ImageCaptureException) {}
                        })
                    },
                    onHoldStart = {
                        val file = File(context.cacheDir, "chat-video-${System.currentTimeMillis()}.mp4")
                        val pending = videoCapture.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
                            .let { if (hasAudio) it.withAudioEnabled() else it }
                        startedAt = System.currentTimeMillis()
                        progress = 0f
                        recording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
                            if (event is VideoRecordEvent.Finalize) {
                                val duration = event.recordingStats.recordedDurationNanos / 1_000_000
                                if (!event.hasError() || event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED) {
                                    if (duration >= 500) shot = Shot.Video(file, duration)
                                }
                            }
                        }
                    },
                    onHoldEnd = { stopRecording() },
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 28.dp),
                )
            }
            is Shot.Photo -> {
                val bmp = remember(s) { BitmapFactory.decodeByteArray(s.bytes, 0, s.bytes.size)?.asImageBitmap() }
                bmp?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                CaptureConfirmBar(onCancel = { shot = null; bindKey++ }, onSend = { onCaptured(CapturedMedia(s.bytes, false, 0, s.w, s.h)) },
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
            }
            is Shot.Video -> {
                AndroidView({ ctx -> VideoView(ctx).apply { setVideoURI(Uri.fromFile(s.file)); setOnPreparedListener { it.isLooping = true; start() } } },
                    Modifier.fillMaxSize())
                CaptureConfirmBar(
                    onCancel = { s.file.delete(); shot = null; bindKey++ },
                    onSend = { onCaptured(CapturedMedia(s.file.readBytes(), true, s.durationMs)); s.file.delete() },
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing),
                )
            }
        }
    }
}

@Composable
actual fun CameraPreview(front: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val owner = context as? LifecycleOwner
    val granted = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(front, granted) {
        val future = ProcessCameraProvider.getInstance(context)
        var preview: Preview? = null
        if (owner != null && granted) future.addListener({
            runCatching {
                preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                future.get().bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview)
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { preview?.let { future.get().unbind(it) } } }
    }
    Box(modifier.background(Color.Black)) { if (granted) AndroidView({ previewView }, Modifier.fillMaxSize()) }
}
