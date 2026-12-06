package com.transitpulse.designsystem.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.transitpulse.core.model.CallCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// =====================================================================
// 通话音视频（腾讯云 TRTC）
// 信令（呼叫 / 接听 / 挂断）仍走数据库 `calls`；接通后双方凭 Edge Function `trtc-usersig`
// 签发的凭证进入同一个 TRTC 房间。Android / iOS 用 TRTC SDK，桌面版暂不支持（只显示提示）。
// =====================================================================

/** 一通电话的音视频引擎；由 [rememberCallMedia] 创建，离开通话界面时自动退出房间。 */
interface CallMedia {
    /** 本平台是否支持音视频（桌面版为 false）。 */
    val supported: Boolean
    /** 对方已进入房间（声音已接通）。 */
    val remoteJoined: StateFlow<Boolean>
    /** 对方镜头开着（有画面）。 */
    val remoteVideo: StateFlow<Boolean>
    /** 进房失败或连接出错。 */
    val failed: StateFlow<Boolean>

    /** 进入房间并开始发送声音；[video] = 视频通话（默认用扬声器）。 */
    fun join(credential: CallCredential, video: Boolean, speaker: Boolean)
    /** 退出房间、关闭麦克风和镜头（可重复调用）。 */
    fun leave()
    fun setMuted(muted: Boolean)
    fun setSpeaker(on: Boolean)
    /** 我方镜头：开 / 关、前置 / 后置（进房前也可以开，用来显示预览）。 */
    fun setCamera(on: Boolean, front: Boolean)
}

/** 共用的状态部分。 */
abstract class BaseCallMedia : CallMedia {
    protected val remoteJoinedState = MutableStateFlow(false)
    protected val remoteVideoState = MutableStateFlow(false)
    protected val failedState = MutableStateFlow(false)
    override val remoteJoined: StateFlow<Boolean> get() = remoteJoinedState
    override val remoteVideo: StateFlow<Boolean> get() = remoteVideoState
    override val failed: StateFlow<Boolean> get() = failedState

    protected fun resetState() {
        remoteJoinedState.value = false
        remoteVideoState.value = false
    }
}

/** 不支持音视频的平台（桌面）：所有操作都不做事。 */
class UnsupportedCallMedia : BaseCallMedia() {
    override val supported = false
    override fun join(credential: CallCredential, video: Boolean, speaker: Boolean) {}
    override fun leave() {}
    override fun setMuted(muted: Boolean) {}
    override fun setSpeaker(on: Boolean) {}
    override fun setCamera(on: Boolean, front: Boolean) {}
}

@Composable
expect fun rememberCallMedia(): CallMedia

/** 我方画面（由 TRTC 渲染）。 */
@Composable
expect fun CallLocalVideo(media: CallMedia, modifier: Modifier)

/** 对方画面（由 TRTC 渲染）。 */
@Composable
expect fun CallRemoteVideo(media: CallMedia, modifier: Modifier)
