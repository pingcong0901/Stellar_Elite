package com.transitpulse.designsystem.chat

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.Desktop
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.LineEvent
import javax.sound.sampled.TargetDataLine
import org.jetbrains.skia.Image as SkiaImage

private class DesktopRecorder : VoiceRecorder {
    private val format = AudioFormat(Wav.SAMPLE_RATE.toFloat(), 16, 1, true, false)
    private var line: TargetDataLine? = null
    private var thread: Thread? = null
    private val pcm = ByteArrayOutputStream()
    private val levels = mutableListOf<Float>()
    @Volatile private var current = 0f
    @Volatile private var running = false

    override fun start(): Boolean = runCatching {
        val l = AudioSystem.getTargetDataLine(format)
        l.open(format); l.start()
        line = l; pcm.reset(); levels.clear(); running = true
        thread = Thread {
            val buf = ByteArray(1600)
            while (running) {
                val n = l.read(buf, 0, buf.size)
                if (n > 0) { pcm.write(buf, 0, n); current = Wav.level(buf, n); synchronized(levels) { levels += current } }
            }
        }.apply { isDaemon = true; start() }
        true
    }.getOrDefault(false)

    override fun level() = current

    private fun close() {
        running = false
        thread?.join(500)
        line?.run { stop(); close() }
        line = null
    }

    override fun stop(): RecordedAudio? {
        close()
        val bytes = pcm.toByteArray()
        if (bytes.size < Wav.SAMPLE_RATE / 2) return null   // 不到 0.25 秒
        return RecordedAudio(Wav.encode(bytes), Wav.durationMs(bytes.size), synchronized(levels) { levels.toList() })
    }

    override fun cancel() { close() }
}

private class DesktopPlayer : AudioPlayer {
    private var clip: Clip? = null
    override fun play(bytes: ByteArray, onEnd: () -> Unit) {
        stop()
        runCatching {
            val stream = AudioSystem.getAudioInputStream(ByteArrayInputStream(bytes))
            val c = AudioSystem.getClip()
            c.open(stream)
            c.addLineListener { e -> if (e.type == LineEvent.Type.STOP) onEnd() }
            c.start()
            clip = c
        }.onFailure { onEnd() }
    }
    override fun stop() { clip?.run { stop(); close() }; clip = null }
    override fun positionMs() = (clip?.microsecondPosition ?: 0) / 1000
}

@Composable
actual fun rememberVoiceRecorder(): VoiceRecorder = remember { DesktopRecorder() }

@Composable
actual fun rememberAudioPlayer(): AudioPlayer = remember { DesktopPlayer() }

@Composable
actual fun rememberPermissionRequest(kind: PermissionKind): ((Boolean) -> Unit) -> Unit = remember { { done -> done(true) } }

@Composable
actual fun rememberAttachmentOpener(): (ByteArray, String, String?) -> Unit = remember {
    { bytes, name, _ ->
        runCatching {
            val dir = File(System.getProperty("java.io.tmpdir"), "TransitPulse").apply { mkdirs() }
            val file = File(dir, name.ifBlank { "file" })
            file.writeBytes(bytes)
            Desktop.getDesktop().open(file)
        }
    }
}

actual fun decodeImage(bytes: ByteArray): ImageBitmap? = runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()

private object NoLibrary : MediaLibrary {
    override val available = false
    override suspend fun albums() = emptyList<MediaAlbum>()
    override suspend fun items(albumId: String?, limit: Int) = emptyList<MediaItem>()
    override suspend fun thumbnail(item: MediaItem, sizePx: Int): ImageBitmap? = null
    override suspend fun load(item: MediaItem): PickedMedia? = null
}

/** 桌面没有系统照片库：相册入口改用文件选择（可多选图片 / 视频）。 */
@Composable
actual fun rememberMediaLibrary(): MediaLibrary = NoLibrary

actual val hasChatCamera: Boolean = false

@Composable
actual fun ChatCameraView(maxVideoMs: Long, onCaptured: (CapturedMedia) -> Unit, onClose: () -> Unit) { onClose() }

actual fun editPhoto(bytes: ByteArray, quarterTurns: Int, squareCrop: Boolean): ByteArray? = skiaEditPhoto(bytes, quarterTurns, squareCrop)

actual fun avatarJpeg(bytes: ByteArray, side: Int): ByteArray? = skiaAvatarJpeg(bytes, side)

@androidx.compose.runtime.Composable
actual fun CameraPreview(front: Boolean, modifier: androidx.compose.ui.Modifier) {
    androidx.compose.foundation.layout.Box(modifier.background(androidx.compose.ui.graphics.Color.Black))
}
