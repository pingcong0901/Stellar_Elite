package com.transitpulse.designsystem.chat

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import com.transitpulse.core.i18n.chat
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.strings
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.coroutines.delay
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureDevicePositionBack
import platform.AVFoundation.AVCaptureDevicePositionFront
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInWideAngleCamera
import platform.AVFoundation.AVCaptureFileOutput
import platform.AVFoundation.AVCaptureFileOutputRecordingDelegateProtocol
import platform.AVFoundation.AVCaptureMovieFileOutput
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCapturePhoto
import platform.AVFoundation.AVCapturePhotoCaptureDelegateProtocol
import platform.AVFoundation.AVCapturePhotoOutput
import platform.AVFoundation.AVCapturePhotoSettings
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.defaultDeviceWithDeviceType
import platform.AVFoundation.currentItem
import platform.AVFoundation.pause
import platform.AVFoundation.fileDataRepresentation
import platform.AVFoundation.play
import platform.AVFoundation.seekToTime
import platform.CoreGraphics.CGRectZero
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.QuartzCore.CALayer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIView
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue

/** 让 AVFoundation 的图层跟着视图大小走。 */
@OptIn(ExperimentalForeignApi::class)
private class LayerHost(private val sub: CALayer) : UIView(frame = CGRectZero.readValue()) {
    init { layer.addSublayer(sub) }
    override fun layoutSubviews() {
        super.layoutSubviews()
        sub.frame = bounds
    }
}

private class PhotoDelegate(val onPhoto: (ByteArray?) -> Unit) : NSObject(), AVCapturePhotoCaptureDelegateProtocol {
    override fun captureOutput(output: AVCapturePhotoOutput, didFinishProcessingPhoto: AVCapturePhoto, error: NSError?) {
        // 统一转成 JPEG（照片可能是 HEIC）
        val data = didFinishProcessingPhoto.fileDataRepresentation()
        val jpeg = data?.let { UIImage(data = it) }?.let { UIImageJPEGRepresentation(it, 0.88) }
        onMain { onPhoto(jpeg?.toByteArray()) }
    }
}

private class MovieDelegate(val onMovie: (NSURL?, NSError?) -> Unit) : NSObject(), AVCaptureFileOutputRecordingDelegateProtocol {
    override fun captureOutput(output: AVCaptureFileOutput, didFinishRecordingToOutputFileAtURL: NSURL, fromConnections: List<*>, error: NSError?) {
        onMain { onMovie(didFinishRecordingToOutputFileAtURL, error) }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class CameraEngine {
    val session = AVCaptureSession()
    val photoOutput = AVCapturePhotoOutput()
    val movieOutput = AVCaptureMovieFileOutput()
    val previewLayer = AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }
    var photoDelegate: PhotoDelegate? = null
    var movieDelegate: MovieDelegate? = null
    private var videoInput: AVCaptureDeviceInput? = null

    fun configure(front: Boolean) {
        session.beginConfiguration()
        session.sessionPreset = AVCaptureSessionPresetHigh
        videoInput?.let { session.removeInput(it) }
        val device = AVCaptureDevice.defaultDeviceWithDeviceType(AVCaptureDeviceTypeBuiltInWideAngleCamera, AVMediaTypeVideo,
            if (front) AVCaptureDevicePositionFront else AVCaptureDevicePositionBack)
        device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, error = null) }?.let { input ->
            if (session.canAddInput(input)) { session.addInput(input); videoInput = input }
        }
        if (session.inputs.none { (it as? AVCaptureDeviceInput)?.device?.hasMediaType(AVMediaTypeAudio) == true }) {
            AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeAudio)?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, error = null) }?.let { mic ->
                if (session.canAddInput(mic)) session.addInput(mic)
            }
        }
        if (session.outputs.isEmpty()) {
            if (session.canAddOutput(photoOutput)) session.addOutput(photoOutput)
            if (session.canAddOutput(movieOutput)) session.addOutput(movieOutput)
        }
        movieOutput.connectionWithMediaType(AVMediaTypeVideo)?.let { c: AVCaptureConnection ->
            if (c.isVideoMirroringSupported()) { c.automaticallyAdjustsVideoMirroring = false; c.videoMirrored = front }
        }
        session.commitConfiguration()
    }

    fun start() = dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.startRunning() }
    fun stop() = dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.stopRunning() }
}

private sealed interface IosShot {
    class Photo(val bytes: ByteArray) : IosShot
    class Video(val url: NSURL, val durationMs: Long) : IosShot
}

/** iOS：AVFoundation 预览 + 拍照 + 录像（最长 [maxVideoMs]），拍完显示画面与“取消 / 发送”。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun ChatCameraView(maxVideoMs: Long, onCaptured: (CapturedMedia) -> Unit, onClose: () -> Unit) {
    val c = strings.chat
    val engine = remember { CameraEngine() }
    var front by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf<IosShot?>(null) }
    var recording by remember { mutableStateOf(false) }
    var startedAt by remember { mutableStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(front) {
        engine.configure(front)
        engine.start()
        onDispose { }
    }
    DisposableEffect(Unit) { onDispose { engine.stop() } }

    fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()
    fun stopRecording() { if (recording) { engine.movieOutput.stopRecording(); recording = false } }

    LaunchedEffect(recording) {
        while (recording) {
            val elapsed = now() - startedAt
            progress = (elapsed.toFloat() / maxVideoMs).coerceIn(0f, 1f)
            if (elapsed >= maxVideoMs) stopRecording()
            delay(50)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = shot) {
            null -> {
                UIKitView(factory = { LayerHost(engine.previewLayer) }, modifier = Modifier.fillMaxSize())
                CameraCloseButton(onClose, Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing))
                IconButton(onClick = { front = !front }, enabled = !recording,
                    modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)) {
                    Icon(AppIcons.SwitchCamera, null, tint = Color.White)
                }
                Text(c.cameraHint, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 128.dp))
                ShutterButton(
                    recording = recording, progress = progress,
                    onTap = {
                        if (recording) return@ShutterButton
                        val d = PhotoDelegate { bytes -> if (bytes != null) shot = IosShot.Photo(bytes) }
                        engine.photoDelegate = d
                        engine.photoOutput.capturePhotoWithSettings(AVCapturePhotoSettings.photoSettings(), delegate = d)
                    },
                    onHoldStart = {
                        val path = NSTemporaryDirectory() + "chat-video-${now()}.mov"
                        val url = NSURL.fileURLWithPath(path)
                        val d = MovieDelegate { out, _ ->
                            val duration = now() - startedAt
                            if (out != null && duration >= 500) shot = IosShot.Video(out, duration.coerceAtMost(maxVideoMs))
                        }
                        engine.movieDelegate = d
                        startedAt = now()
                        progress = 0f
                        engine.movieOutput.startRecordingToOutputFileURL(url, recordingDelegate = d)
                        recording = true
                    },
                    onHoldEnd = { stopRecording() },
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 28.dp),
                )
            }
            is IosShot.Photo -> {
                val bmp = remember(s) { decodeImage(s.bytes) }
                bmp?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                CaptureConfirmBar(onCancel = { shot = null }, onSend = { onCaptured(CapturedMedia(s.bytes, false, 0, bmp?.width ?: 0, bmp?.height ?: 0)) },
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
            }
            is IosShot.Video -> {
                val player = remember(s) { AVPlayer(uRL = s.url) }
                DisposableEffect(player) {
                    val token = NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, player.currentItem,
                        NSOperationQueue.mainQueue) { _ -> player.seekToTime(CMTimeMake(0, 1)); player.play() }
                    player.play()
                    onDispose { player.pause(); NSNotificationCenter.defaultCenter.removeObserver(token) }
                }
                UIKitView(factory = { LayerHost(AVPlayerLayer.playerLayerWithPlayer(player).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }) },
                    modifier = Modifier.fillMaxSize())
                CaptureConfirmBar(
                    onCancel = { NSFileManager.defaultManager.removeItemAtURL(s.url, error = null); shot = null },
                    onSend = {
                        NSData.dataWithContentsOfURL(s.url)?.let { onCaptured(CapturedMedia(it.toByteArray(), true, s.durationMs)) }
                        NSFileManager.defaultManager.removeItemAtURL(s.url, error = null)
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing),
                )
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun CameraPreview(front: Boolean, modifier: Modifier) {
    val session = remember { AVCaptureSession() }
    val layer = remember { AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill } }
    DisposableEffect(front) {
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            session.beginConfiguration()
            session.inputs.forEach { (it as? AVCaptureDeviceInput)?.let(session::removeInput) }
            AVCaptureDevice.defaultDeviceWithDeviceType(AVCaptureDeviceTypeBuiltInWideAngleCamera, AVMediaTypeVideo,
                if (front) AVCaptureDevicePositionFront else AVCaptureDevicePositionBack)
                ?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, error = null) }
                ?.let { if (session.canAddInput(it)) session.addInput(it) }
            session.commitConfiguration()
            if (!session.running) session.startRunning()
        }
        onDispose { dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.stopRunning() } }
    }
    Box(modifier.background(Color.Black)) {
        UIKitView(factory = { LayerHost(layer) }, modifier = Modifier.fillMaxSize())
    }
}
