package com.transitpulse.callbridge

import com.transitpulse.designsystem.chat.IosCallEngine
import com.transitpulse.designsystem.chat.IosCallEngineRegistry
import com.transitpulse.designsystem.chat.IosCallEvents
import platform.UIKit.UIView

// 这个文件同时编进司机端与后台端的 iOS 框架（见各 app 的 build.gradle.kts：iosMain 额外源码目录），
// 让 Swift 能直接看到 TrtcEngine / TrtcEvents / TrtcBridge（designsystem 模块不导出给 Swift）。
// Swift 实现见 shared/ios-bridge/swift/TrtcCallEngine.swift。

/** 由 Swift 用腾讯云 TRTC iOS SDK 实现。 */
interface TrtcEngine {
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
    fun setEvents(events: TrtcEvents?)
}

/** Swift 在主线程回调。 */
interface TrtcEvents {
    fun onRemoteJoined(joined: Boolean)
    fun onRemoteVideo(available: Boolean)
    fun onFailed()
}

object TrtcBridge {
    /** App 启动时调用：`TrtcBridge.shared.install(engine: TrtcCallEngine())`。 */
    fun install(engine: TrtcEngine) {
        IosCallEngineRegistry.engine = object : IosCallEngine {
            override fun join(sdkAppId: Int, userId: String, userSig: String, roomId: String, video: Boolean, speaker: Boolean) =
                engine.join(sdkAppId, userId, userSig, roomId, video, speaker)
            override fun leave() = engine.leave()
            override fun setMuted(muted: Boolean) = engine.setMuted(muted)
            override fun setSpeaker(on: Boolean) = engine.setSpeaker(on)
            override fun setCamera(on: Boolean, front: Boolean) = engine.setCamera(on, front)
            override fun makeVideoView(): UIView = engine.makeVideoView()
            override fun setLocalView(view: UIView) = engine.setLocalView(view)
            override fun releaseLocalView(view: UIView) = engine.releaseLocalView(view)
            override fun setRemoteView(view: UIView) = engine.setRemoteView(view)
            override fun releaseRemoteView(view: UIView) = engine.releaseRemoteView(view)
            override fun setEvents(events: IosCallEvents?) = engine.setEvents(events?.let { e ->
                object : TrtcEvents {
                    override fun onRemoteJoined(joined: Boolean) = e.onRemoteJoined(joined)
                    override fun onRemoteVideo(available: Boolean) = e.onRemoteVideo(available)
                    override fun onFailed() = e.onFailed()
                }
            })
        }
    }
}
