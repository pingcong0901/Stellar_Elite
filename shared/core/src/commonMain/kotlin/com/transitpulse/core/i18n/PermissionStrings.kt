package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage

/** 权限页文案；通过 `strings.permissions` 取用。 */
class PermissionStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    val title = tr("权限管理", "Permissions")
    val intro = tr(
        "途脉需要以下权限才能正常工作。你可以随时在这里或系统设置中更改；拒绝某项权限只会影响对应功能。",
        "Transit Pulse needs these permissions to work properly. You can change them here or in system settings at any time; declining one only affects that feature.",
    )
    val allowAll = tr("逐项允许", "Allow step by step")
    val done = tr("完成", "Done")
    val later = tr("以后再说", "Not now")
    val allow = tr("允许", "Allow")
    val openSettings = tr("去设置", "Settings")

    val granted = tr("已允许", "Allowed")
    val limited = tr("部分允许", "Limited")
    val denied = tr("未允许", "Not allowed")
    val notAsked = tr("未设置", "Not set")
    val notRequired = tr("无需授权", "Not required")

    val location = tr("位置（使用 App 期间）", "Location (while using the app)")
    val locationDriver = tr("上班时把位置共享给所属运输公司，用于调度与一键导航；在聊天中发送位置。",
        "Share your location with your transport company while on duty for dispatch and navigation; send locations in chat.")
    val locationAdmin = tr("在司机定位地图上显示你所在的位置；在聊天中发送位置。",
        "Show where you are on the driver map; send locations in chat.")
    val locationAlways = tr("位置（始终允许）", "Location (always)")
    /** Google Play 要求的后台位置显著披露：说明收集什么、何时、即使 App 关闭或未使用、用途。 */
    val locationAlwaysDisclosure = tr(
        "途脉司机会在你上班期间收集位置信息，即使 App 在后台运行或未在使用中，用于把你的位置共享给所属运输公司进行调度。下班后立即停止收集并清除位置；平台管理员看不到你的位置。",
        "Transit Pulse Driver collects location data while you are on duty, even when the app is in the background or not in use, to share your location with your transport company for dispatch. Collection stops and your location is cleared as soon as you go off duty; platform staff cannot see your location.",
    )
    val photos = tr("照片", "Photos")
    val photosDesc = tr("上传证件照片完成认证；在聊天中发送照片和视频。", "Upload documents for verification; send photos and videos in chat.")
    val files = tr("文件", "Files")
    val filesDesc = tr("通过系统文件选择器挑选要发送或上传的文件，只读取你选中的文件。",
        "Pick files to send or upload with the system file picker; only the files you choose are read.")
    val microphone = tr("麦克风", "Microphone")
    val microphoneDesc = tr("语音讯息、录制小视频、语音 / 视频通话。", "Voice messages, short videos, voice / video calls.")
    val camera = tr("相机", "Camera")
    val cameraDesc = tr("拍摄证件、在聊天中拍照或录像、视频通话。", "Photograph documents, take photos or videos in chat, video calls.")
    val notifications = tr("通知", "Notifications")
    val notificationsDesc = tr("新讯息、来电、派车与认证到期等提醒。", "New messages, incoming calls, assignments and verification reminders.")
    val backgroundRefresh = tr("后台 App 刷新", "Background app refresh")
    val backgroundRefreshDesc = tr("App 在后台时继续接收讯息与来电、保持上班位置共享。",
        "Keep receiving messages and calls and keep on-duty location sharing while the app is in the background.")
    val backgroundRefreshAndroid = tr("请在系统设置中把本 App 的“电池”设为“不受限制”，以免后台被系统停止。",
        "In system settings, set this app's Battery usage to \"Unrestricted\" so it isn't stopped in the background.")

    // 通知栏常驻提示（Android 前台服务）
    val dutyChannel = tr("上班位置共享", "On-duty location sharing")
    val dutyNotificationTitle = tr("上班中 · 正在共享位置", "On duty · Sharing location")
    val dutyNotificationText = tr("下班后自动停止", "Stops automatically when you go off duty")
    val callChannel = tr("通话", "Calls")
    val callNotificationTitle = tr("通话中", "In a call")
    val callNotificationText = tr("点按返回通话", "Tap to return to the call")
    // 推送通知渠道（Android 系统设置里显示）
    val channelMessages = tr("聊天讯息", "Chat messages")
    val channelGeneral = tr("站内通知", "Notifications")

    companion object {
        private val zhStrings = PermissionStrings(AppLanguage.ZH)
        private val enStrings = PermissionStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) zhStrings else enStrings
    }
}

val Strings.permissions: PermissionStrings get() = PermissionStrings.of(language)
