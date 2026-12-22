import UIKit
import TXLiteAVSDK_TRTC
#if canImport(DriverApp)
import DriverApp
#elseif canImport(AdminApp)
import AdminApp
#endif

/// 通话音视频：腾讯云 TRTC iOS SDK（Swift Package `Tencent-RTC/TRTC_SwiftPM`，见各 iosApp/project.yml）。
/// 由 Kotlin 的通话界面通过 `TrtcEngine` 调用（shared/ios-bridge/kotlin/TrtcBridge.kt），App 启动时登记：
/// `TrtcBridge.shared.install(engine: TrtcCallEngine())`。
/// 进房凭证由 Edge Function `trtc-usersig` 签发，App 里没有任何密钥。所有调用与回调都在主线程。
final class TrtcCallEngine: NSObject, TrtcEngine, TRTCCloudDelegate {
    private var cloud: TRTCCloud?
    private var events: TrtcEvents?
    private var inRoom = false

    private var cameraOn = false
    private var front = true
    private var localView: UIView?
    private var previewView: UIView?

    private var remoteId: String?
    private var remoteVideo = false
    private var remoteView: UIView?
    private var renderingView: UIView?

    private func trtc() -> TRTCCloud {
        if let c = cloud { return c }
        let c = TRTCCloud.sharedInstance()
        c.delegate = self
        cloud = c
        return c
    }

    // MARK: - TrtcEngine

    func join(sdkAppId: Int32, userId: String, userSig: String, roomId: String, video: Bool, speaker: Bool) {
        if inRoom { return }
        inRoom = true
        let params = TRTCParams()
        params.sdkAppId = UInt32(sdkAppId)
        params.userId = userId
        params.userSig = userSig
        params.strRoomId = roomId
        params.role = .anchor
        let c = trtc()
        c.enterRoom(params, appScene: video ? .videoCall : .audioCall)
        c.startLocalAudio(.speech)
        setSpeaker(on: speaker)
    }

    func leave() {
        guard let c = cloud else { return }
        if previewView != nil { c.stopLocalPreview(); previewView = nil }
        stopRemote()
        if inRoom {
            c.stopLocalAudio()
            c.exitRoom()
            inRoom = false
        }
        cameraOn = false
        remoteId = nil
        remoteVideo = false
    }

    func setMuted(muted: Bool) {
        cloud?.muteLocalAudio(muted)
    }

    func setSpeaker(on: Bool) {
        trtc().getDeviceManager().setAudioRoute(on ? .speakerphone : .earpiece)
    }

    func setCamera(on: Bool, front: Bool) {
        let switchNeeded = previewView != nil && on && front != self.front
        cameraOn = on
        self.front = front
        if switchNeeded { trtc().getDeviceManager().switchCamera(front) }
        applyLocal()
    }

    func makeVideoView() -> UIView {
        let v = UIView()
        v.backgroundColor = .black
        v.clipsToBounds = true
        return v
    }

    func setLocalView(view: UIView) { localView = view; applyLocal() }
    func releaseLocalView(view: UIView) { if localView === view { localView = nil } }
    func setRemoteView(view: UIView) { remoteView = view; applyRemote() }
    func releaseRemoteView(view: UIView) { if remoteView === view { remoteView = nil } }

    func setEvents(events: TrtcEvents?) { self.events = events }

    // MARK: - 画面

    private func applyLocal() {
        if cameraOn, let v = localView {
            if previewView === v { return }
            let c = trtc()
            if previewView != nil { c.stopLocalPreview() }
            c.startLocalPreview(front, view: v)
            previewView = v
        } else if !cameraOn, previewView != nil {
            cloud?.stopLocalPreview()
            previewView = nil
        }
    }

    private func applyRemote() {
        guard let id = remoteId, let c = cloud else { return }
        if remoteVideo, let v = remoteView {
            if renderingView === v { return }
            if renderingView != nil { c.stopRemoteView(id, streamType: .big) }
            c.startRemoteView(id, streamType: .big, view: v)
            renderingView = v
        } else if !remoteVideo {
            stopRemote()
        }
    }

    private func stopRemote() {
        if renderingView != nil, let id = remoteId { cloud?.stopRemoteView(id, streamType: .big) }
        renderingView = nil
    }

    // MARK: - TRTCCloudDelegate

    func onEnterRoom(_ result: Int) {
        if result < 0 { events?.onFailed() }
    }

    func onError(_ errCode: TXLiteAVError, errMsg: String?, extInfo: [AnyHashable: Any]?) {
        events?.onFailed()
    }

    func onRemoteUserEnterRoom(_ userId: String) {
        remoteId = userId
        events?.onRemoteJoined(joined: true)
    }

    func onRemoteUserLeaveRoom(_ userId: String, reason: Int) {
        guard userId == remoteId else { return }
        stopRemote()
        remoteVideo = false
        events?.onRemoteJoined(joined: false)
    }

    func onUserVideoAvailable(_ userId: String, available: Bool) {
        remoteId = userId
        remoteVideo = available
        events?.onRemoteVideo(available: available)
        applyRemote()
    }
}
