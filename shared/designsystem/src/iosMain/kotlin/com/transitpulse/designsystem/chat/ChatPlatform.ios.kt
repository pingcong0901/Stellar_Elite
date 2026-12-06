package com.transitpulse.designsystem.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.transitpulse.designsystem.topViewController
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVLinearPCMBitDepthKey
import platform.AVFAudio.AVLinearPCMIsBigEndianKey
import platform.AVFAudio.AVLinearPCMIsFloatKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.darwin.NSInteger
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy
import org.jetbrains.skia.Image as SkiaImage

// ---------------------------------------------------------------------
// NSData ↔ ByteArray
// ---------------------------------------------------------------------

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

internal fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue()) { block() }

// ---------------------------------------------------------------------
// 录音（AVAudioRecorder，16 kHz 单声道 WAV + 音量表）
// ---------------------------------------------------------------------

@OptIn(ExperimentalForeignApi::class)
private class IosRecorder : VoiceRecorder {
    private var recorder: AVAudioRecorder? = null
    private val levels = mutableListOf<Float>()
    private val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + "chat-voice.wav")

    override fun start(): Boolean {
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayAndRecord, withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker, error = null)
        session.setActive(true, error = null)
        NSFileManager.defaultManager.removeItemAtURL(url, error = null)
        val settings = mapOf<Any?, Any?>(
            AVFormatIDKey to kAudioFormatLinearPCM.toInt(),
            AVSampleRateKey to Wav.SAMPLE_RATE.toDouble(),
            AVNumberOfChannelsKey to 1,
            AVLinearPCMBitDepthKey to 16,
            AVLinearPCMIsFloatKey to false,
            AVLinearPCMIsBigEndianKey to false,
        )
        val r = AVAudioRecorder(uRL = url, settings = settings, error = null)
        r.meteringEnabled = true
        if (!r.record()) return false
        recorder = r
        levels.clear()
        return true
    }

    override fun level(): Float {
        val r = recorder ?: return 0f
        r.updateMeters()
        val db = r.averagePowerForChannel(0u)
        val v = ((db + 50f) / 50f).coerceIn(0f, 1f)
        levels += v
        return v
    }

    override fun stop(): RecordedAudio? {
        val r = recorder ?: return null
        val duration = (r.currentTime * 1000).toLong()
        r.stop()
        recorder = null
        if (duration < 300) return null
        val data = NSData.dataWithContentsOfURL(url) ?: return null
        return RecordedAudio(data.toByteArray(), duration, levels.toList())
    }

    override fun cancel() {
        recorder?.stop()
        recorder?.deleteRecording()
        recorder = null
    }
}

@OptIn(ExperimentalForeignApi::class)
private class IosPlayer : AudioPlayer {
    private var player: AVAudioPlayer? = null
    private var delegate: NSObject? = null

    private class Finish(val onEnd: () -> Unit) : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) = onEnd()
    }

    override fun play(bytes: ByteArray, onEnd: () -> Unit) {
        stop()
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayAndRecord, withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker, error = null)
        session.setActive(true, error = null)
        val p = AVAudioPlayer(data = bytes.toNSData(), error = null)
        val d = Finish(onEnd)
        p.delegate = d
        delegate = d
        if (!p.play()) { onEnd(); return }
        player = p
    }

    override fun stop() { player?.stop(); player = null; delegate = null }
    override fun positionMs() = ((player?.currentTime ?: 0.0) * 1000).toLong()
}

@Composable
actual fun rememberVoiceRecorder(): VoiceRecorder {
    val r = remember { IosRecorder() }
    DisposableEffect(Unit) { onDispose { r.cancel() } }
    return r
}

@Composable
actual fun rememberAudioPlayer(): AudioPlayer {
    val p = remember { IosPlayer() }
    DisposableEffect(Unit) { onDispose { p.stop() } }
    return p
}

// ---------------------------------------------------------------------
// 权限
// ---------------------------------------------------------------------

@Composable
actual fun rememberPermissionRequest(kind: PermissionKind): ((Boolean) -> Unit) -> Unit = remember(kind) {
    { done ->
        when (kind) {
            PermissionKind.MICROPHONE -> media(AVMediaTypeAudio, done)
            PermissionKind.CAMERA -> media(AVMediaTypeVideo) { ok ->
                // 录像需要麦克风；没有也能拍照
                if (ok) media(AVMediaTypeAudio) { done(true) } else done(false)
            }
            PermissionKind.PHOTOS -> {
                val s = PHPhotoLibrary.authorizationStatus()
                if (s == PHAuthorizationStatusAuthorized || s == PHAuthorizationStatusLimited) done(true)
                else PHPhotoLibrary.requestAuthorization { status ->
                    onMain { done(status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited) }
                }
            }
        }
    }
}

private fun media(type: String?, done: (Boolean) -> Unit) {
    if (AVCaptureDevice.authorizationStatusForMediaType(type) == AVAuthorizationStatusAuthorized) { done(true); return }
    AVCaptureDevice.requestAccessForMediaType(type) { ok -> onMain { done(ok) } }
}

// ---------------------------------------------------------------------
// 打开附件：原生 Quick Look 预览（视频、PDF、Office、图片…）
// ---------------------------------------------------------------------

private class PreviewItem(private val url: NSURL, private val name: String) : NSObject(), QLPreviewItemProtocol {
    override fun previewItemURL(): NSURL = url
    override fun previewItemTitle(): String = name
}

private class PreviewSource(val item: PreviewItem) : NSObject(), QLPreviewControllerDataSourceProtocol {
    override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): NSInteger = 1
    override fun previewController(controller: QLPreviewController, previewItemAtIndex: NSInteger): QLPreviewItemProtocol = item
}

private var activePreviewSource: PreviewSource? = null

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberAttachmentOpener(): (ByteArray, String, String?) -> Unit = remember {
    { bytes, name, _ ->
        val dir = NSTemporaryDirectory() + "chat-open/"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val url = NSURL.fileURLWithPath(dir + name.ifBlank { "file" })
        if (bytes.toNSData().writeToURL(url, atomically = true)) {
            val source = PreviewSource(PreviewItem(url, name))
            activePreviewSource = source   // 数据源是弱引用，需要保持
            val controller = QLPreviewController()
            controller.dataSource = source
            topViewController()?.presentViewController(controller, animated = true, completion = null)
        }
    }
}

actual fun decodeImage(bytes: ByteArray): ImageBitmap? = runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()

actual fun editPhoto(bytes: ByteArray, quarterTurns: Int, squareCrop: Boolean): ByteArray? = skiaEditPhoto(bytes, quarterTurns, squareCrop)

actual fun avatarJpeg(bytes: ByteArray, side: Int): ByteArray? = skiaAvatarJpeg(bytes, side)

actual val hasChatCamera: Boolean = true
