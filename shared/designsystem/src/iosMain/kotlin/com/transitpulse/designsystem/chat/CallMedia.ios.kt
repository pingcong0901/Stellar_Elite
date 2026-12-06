package com.transitpulse.designsystem.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import com.transitpulse.core.model.CallCredential
import platform.UIKit.UIView

/**
 * iOS：腾讯云 TRTC 的 iOS SDK 只能在 Swift / Objective-C 里调用，
 * 由各 App 的 Swift 代码（shared/ios-bridge/swift/TrtcCallEngine.swift）实现 [IosCallEngine]，
 * 启动时经 `TrtcBridge.install(...)`（shared/ios-bridge/kotlin）登记到 [IosCallEngineRegistry]。
 * 没有登记时（例如尚未接入 TRTC 的 App）按不支持处理。
 */
interface IosCallEngine {
    fun join(sdkAppId: Int, userId: String, userSig: String, roomId: String, video: Boolean, speaker: Boolean)
    fun leave()
    fun setMuted(muted: Boolean)
    fun setSpeaker(on: Boolean)
    fun setCamera(on: Boolean, front: Boolean)
    fun makeVideoView(): UIView
    fun setLocalView(view: UIView)
    fun releaseLocalView(view: UIView)
    fun setRemoteView(view: UIView)
    fun releaseRemoteView(view: UIView)
    fun setEvents(events: IosCallEvents?)
}

/** Swift 回调（主线程）。 */
interface IosCallEvents {
    fun onRemoteJoined(joined: Boolean)
    fun onRemoteVideo(available: Boolean)
    fun onFailed()
}

object IosCallEngineRegistry {
    var engine: IosCallEngine? = null
}

private class IosCallMedia(val engine: IosCallEngine) : BaseCallMedia(), IosCallEvents {
    override val supported = true
    private var inRoom = false

    init { engine.setEvents(this) }

    override fun onRemoteJoined(joined: Boolean) {
        remoteJoinedState.value = joined
        if (!joined) remoteVideoState.value = false
    }
    override fun onRemoteVideo(available: Boolean) { remoteVideoState.value = available }
    override fun onFailed() { failedState.value = true }

    override fun join(credential: CallCredential, video: Boolean, speaker: Boolean) {
        if (inRoom) return
        inRoom = true
        failedState.value = false
        engine.join(credential.sdkAppId, credential.userId, credential.userSig, credential.roomId, video, speaker)
    }

    override fun leave() {
        engine.leave()
        inRoom = false
        resetState()
    }

    fun dispose() {
        leave()
        engine.setEvents(null)
    }

    override fun setMuted(muted: Boolean) = engine.setMuted(muted)
    override fun setSpeaker(on: Boolean) = engine.setSpeaker(on)
    override fun setCamera(on: Boolean, front: Boolean) = engine.setCamera(on, front)
}

@Composable
actual fun rememberCallMedia(): CallMedia {
    val media = remember { IosCallEngineRegistry.engine?.let { IosCallMedia(it) } ?: UnsupportedCallMedia() }
    DisposableEffect(media) { onDispose { (media as? IosCallMedia)?.dispose() } }
    return media
}

@Composable
actual fun CallLocalVideo(media: CallMedia, modifier: Modifier) {
    val m = media as? IosCallMedia ?: run { Box(modifier); return }
    UIKitView(
        factory = { m.engine.makeVideoView().also { m.engine.setLocalView(it) } },
        modifier = modifier,
        onRelease = { m.engine.releaseLocalView(it) },
        properties = UIKitInteropProperties(isNativeAccessibilityEnabled = false),
    )
}

@Composable
actual fun CallRemoteVideo(media: CallMedia, modifier: Modifier) {
    val m = media as? IosCallMedia ?: run { Box(modifier); return }
    UIKitView(
        factory = { m.engine.makeVideoView().also { m.engine.setRemoteView(it) } },
        modifier = modifier,
        onRelease = { m.engine.releaseRemoteView(it) },
        properties = UIKitInteropProperties(isNativeAccessibilityEnabled = false),
    )
}
