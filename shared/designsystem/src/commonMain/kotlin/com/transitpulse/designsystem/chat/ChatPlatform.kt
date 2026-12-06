package com.transitpulse.designsystem.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

// =====================================================================
// 聊天用到的系统能力（各平台实现）
// =====================================================================

/** 录好的语音：16 kHz 单声道 WAV（四个平台都能直接播放）。 */
class RecordedAudio(val bytes: ByteArray, val durationMs: Long, val levels: List<Float>)

/** 语音讯息录音机。[level] 为当前音量 0–1，用来画实时波形。 */
interface VoiceRecorder {
    fun start(): Boolean
    fun level(): Float
    fun stop(): RecordedAudio?
    fun cancel()
}

/** 语音讯息播放器。 */
interface AudioPlayer {
    fun play(bytes: ByteArray, onEnd: () -> Unit)
    fun stop()
    fun positionMs(): Long
}

@Composable
expect fun rememberVoiceRecorder(): VoiceRecorder

@Composable
expect fun rememberAudioPlayer(): AudioPlayer

enum class PermissionKind { MICROPHONE, CAMERA, PHOTOS }

/** 申请系统权限；已允许时直接回调 true。桌面端始终为 true。 */
@Composable
expect fun rememberPermissionRequest(kind: PermissionKind): ((Boolean) -> Unit) -> Unit

/** 用系统查看器打开附件（视频、PDF、文档等）：iOS = 原生预览（Quick Look），Android = 系统选择打开方式，桌面 = 默认程序。 */
@Composable
expect fun rememberAttachmentOpener(): (bytes: ByteArray, fileName: String, mime: String?) -> Unit

/** 解码图片（JPEG / PNG / HEIC 由各平台处理）。 */
expect fun decodeImage(bytes: ByteArray): ImageBitmap?

// ---------- 相册（我们自己的相册界面，数据来自系统照片库） ----------

data class MediaAlbum(val id: String, val title: String, val count: Int)

data class MediaItem(val id: String, val isVideo: Boolean, val durationMs: Long = 0, val width: Int = 0, val height: Int = 0)

/** 选好的照片 / 视频（原始数据）。 */
class PickedMedia(val bytes: ByteArray, val fileName: String, val mime: String, val isVideo: Boolean,
                  val width: Int = 0, val height: Int = 0, val durationMs: Long = 0)

/**
 * 系统照片库。[available] 为 false（桌面）时调用方改用文件选择。
 * 相簿第一项固定为“最近项目”，其后是“个人收藏”、“视频”与用户相簿。
 */
interface MediaLibrary {
    val available: Boolean
    suspend fun albums(): List<MediaAlbum>
    suspend fun items(albumId: String?, limit: Int = 600): List<MediaItem>
    suspend fun thumbnail(item: MediaItem, sizePx: Int): ImageBitmap?
    suspend fun load(item: MediaItem): PickedMedia?
}

@Composable
expect fun rememberMediaLibrary(): MediaLibrary

// ---------- 相机（我们自己的相机界面） ----------

/** 拍到的照片或小视频。 */
class CapturedMedia(val bytes: ByteArray, val isVideo: Boolean, val durationMs: Long = 0, val width: Int = 0, val height: Int = 0)

/** 是否有内置相机（桌面为 false）。 */
expect val hasChatCamera: Boolean

/**
 * 全屏相机预览：底部居中快门，轻点拍照、按住录像（最长 [maxVideoMs]）。
 * 拍完回调 [onCaptured]；[onClose] 关闭。
 */
@Composable
expect fun ChatCameraView(maxVideoMs: Long, onCaptured: (CapturedMedia) -> Unit, onClose: () -> Unit)

// ---------- 照片编辑 ----------

/** 旋转（90° 的倍数）并可裁成正方形，重新编码成 JPEG。 */
expect fun editPhoto(bytes: ByteArray, quarterTurns: Int, squareCrop: Boolean): ByteArray?

/** 只有画面的摄像头预览（通话里显示我方画面；音视频接入 TRTC 后改由 TRTC 渲染）。桌面版没有摄像头则显示黑底。 */
@Composable
expect fun CameraPreview(front: Boolean, modifier: androidx.compose.ui.Modifier)

/** 头像：居中裁成正方形并缩小到 [side] 像素，重新编码成 JPEG（通常 < 100KB）。 */
expect fun avatarJpeg(bytes: ByteArray, side: Int = 512): ByteArray?
