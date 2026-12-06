package com.transitpulse.designsystem.chat

import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.tencent.liteav.device.TXDeviceManager
import com.tencent.rtmp.ui.TXCloudVideoView
import com.tencent.trtc.TRTCCloud
import com.tencent.trtc.TRTCCloudDef
import com.tencent.trtc.TRTCCloudListener
import com.transitpulse.core.i18n.PermissionStrings
import com.transitpulse.core.i18n.permissions
import com.transitpulse.core.model.CallCredential
import com.transitpulse.designsystem.BackgroundServices
import com.transitpulse.designsystem.strings

/**
 * Android：腾讯云 TRTC（com.tencent.liteav:LiteAVSDK_TRTC）。
 * 所有调用与回调都在主线程；画面用 TXCloudVideoView（内部是 TextureView，可以叠放小窗）。
 */
private class TrtcCallMedia(context: Context, private val texts: PermissionStrings) : BaseCallMedia() {
    override val supported = true
    private val app = context.applicationContext
    private val trtc: TRTCCloud = TRTCCloud.sharedInstance(app)

    private var inRoom = false
    private var cameraOn = false
    private var front = true
    private var previewing = false
    private var localView: TXCloudVideoView? = null

    private var remoteId: String? = null
    private var remoteView: TXCloudVideoView? = null
    private var remoteRendering = false

    private val listener = object : TRTCCloudListener() {
        override fun onEnterRoom(result: Long) { if (result < 0) failedState.value = true }
        override fun onError(errCode: Int, errMsg: String?, extraInfo: Bundle?) { failedState.value = true }
        override fun onRemoteUserEnterRoom(userId: String) {
            remoteId = userId
            remoteJoinedState.value = true
        }
        override fun onRemoteUserLeaveRoom(userId: String, reason: Int) {
            if (userId != remoteId) return
            stopRemote()
            remoteJoinedState.value = false
            remoteVideoState.value = false
        }
        override fun onUserVideoAvailable(userId: String, available: Boolean) {
            remoteId = userId
            remoteVideoState.value = available
            applyRemote()
        }
    }

    init { trtc.addListener(listener) }

    override fun join(credential: CallCredential, video: Boolean, speaker: Boolean) {
        if (inRoom) return
        inRoom = true
        failedState.value = false
        val params = TRTCCloudDef.TRTCParams().apply {
            sdkAppId = credential.sdkAppId
            userId = credential.userId
            userSig = credential.userSig
            strRoomId = credential.roomId
            role = TRTCCloudDef.TRTCRoleAnchor
        }
        trtc.enterRoom(params, if (video) TRTCCloudDef.TRTC_APP_SCENE_VIDEOCALL else TRTCCloudDef.TRTC_APP_SCENE_AUDIOCALL)
        trtc.startLocalAudio(TRTCCloudDef.TRTC_AUDIO_QUALITY_SPEECH)
        setSpeaker(speaker)
        // 前台服务：通话中切到后台麦克风 / 镜头不被系统停用
        BackgroundServices.startCall(app, video, texts.callNotificationTitle, texts.callNotificationText, texts.callChannel)
    }

    override fun leave() {
        if (previewing) { trtc.stopLocalPreview(); previewing = false }
        stopRemote()
        if (inRoom) {
            trtc.stopLocalAudio()
            trtc.exitRoom()
            inRoom = false
            BackgroundServices.stopCall(app)
        }
        cameraOn = false
        resetState()
    }

    fun dispose() {
        leave()
        trtc.removeListener(listener)
    }

    override fun setMuted(muted: Boolean) = trtc.muteLocalAudio(muted)

    override fun setSpeaker(on: Boolean) {
        trtc.deviceManager.setAudioRoute(
            if (on) TXDeviceManager.TXAudioRoute.TXAudioRouteSpeakerphone else TXDeviceManager.TXAudioRoute.TXAudioRouteEarpiece)
    }

    override fun setCamera(on: Boolean, front: Boolean) {
        val switch = previewing && on && front != this.front
        cameraOn = on
        this.front = front
        if (switch) trtc.deviceManager.switchCamera(front)
        applyLocal()
    }

    fun bindLocal(view: TXCloudVideoView) { localView = view; applyLocal() }
    fun releaseLocal(view: TXCloudVideoView) { if (localView === view) localView = null }
    fun bindRemote(view: TXCloudVideoView) { remoteView = view; applyRemote() }
    fun releaseRemote(view: TXCloudVideoView) { if (remoteView === view) remoteView = null }

    private fun applyLocal() {
        val view = localView
        when {
            cameraOn && view != null && !previewing -> { trtc.startLocalPreview(front, view); previewing = true }
            cameraOn && view != null -> trtc.updateLocalView(view)
            !cameraOn && previewing -> { trtc.stopLocalPreview(); previewing = false }
        }
    }

    private fun applyRemote() {
        val id = remoteId ?: return
        val view = remoteView
        when {
            remoteVideoState.value && view != null && !remoteRendering -> {
                trtc.startRemoteView(id, TRTCCloudDef.TRTC_VIDEO_STREAM_TYPE_BIG, view); remoteRendering = true
            }
            remoteVideoState.value && view != null -> trtc.updateRemoteView(id, TRTCCloudDef.TRTC_VIDEO_STREAM_TYPE_BIG, view)
            !remoteVideoState.value -> stopRemote()
        }
    }

    private fun stopRemote() {
        val id = remoteId
        if (remoteRendering && id != null) trtc.stopRemoteView(id, TRTCCloudDef.TRTC_VIDEO_STREAM_TYPE_BIG)
        remoteRendering = false
    }
}

@Composable
actual fun rememberCallMedia(): CallMedia {
    val context = LocalContext.current
    val texts = strings.permissions
    val media = remember { TrtcCallMedia(context, texts) }
    DisposableEffect(media) { onDispose { media.dispose() } }
    return media
}

@Composable
actual fun CallLocalVideo(media: CallMedia, modifier: Modifier) {
    val m = media as? TrtcCallMedia ?: run { Box(modifier); return }
    AndroidView(factory = { TXCloudVideoView(it).also(m::bindLocal) }, modifier = modifier, onRelease = m::releaseLocal)
}

@Composable
actual fun CallRemoteVideo(media: CallMedia, modifier: Modifier) {
    val m = media as? TrtcCallMedia ?: run { Box(modifier); return }
    AndroidView(factory = { TXCloudVideoView(it).also(m::bindRemote) }, modifier = modifier, onRelease = m::releaseRemote)
}
