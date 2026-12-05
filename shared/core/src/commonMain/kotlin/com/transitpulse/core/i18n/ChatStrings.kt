package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage

/** 讯息 / 聊天 / 通话，以及新版订单页与定位页的文案；通过 `strings.chat` 取用。 */
class ChatStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    // ---------- 通用 ----------
    val search = tr("搜索", "Search")
    val all = tr("全部", "All")
    val read = tr("已读", "Read")
    val unread = tr("未读", "Unread")
    val cancel = tr("取消", "Cancel")
    val send = tr("发送", "Send")
    val done = tr("完成", "Done")
    val back = tr("返回", "Back")
    val more = tr("更多", "More")

    // ---------- 订单页 ----------
    val export = tr("导出", "Export")
    val exportExcel = tr("导出 Excel", "Export Excel")
    val exportCsv = tr("导出 CSV", "Export CSV")
    val period = tr("时间范围", "Period")
    val searchOrders = tr("搜索单号、客户、地址、司机、车牌", "Search no., customer, address, driver, plate")
    val pendingDispatch = tr("待派车", "To dispatch")
    val ongoing = tr("进行中", "Ongoing")
    val completed = tr("已完成", "Done")
    val cancelled = tr("已取消", "Cancelled")
    val orderDetail = tr("订单详情", "Booking details")
    val newOrder = tr("新建订单", "New booking")

    // ---------- 定位页 ----------
    val myLocation = tr("我的位置", "My location")
    val driversOnMap = tr("在班司机", "Drivers on duty")

    // ---------- 讯息页 ----------
    val messages = tr("讯息", "Messages")
    val notifications = tr("通知", "Notifications")
    val searchChats = tr("搜索聊天", "Search chats")
    val newChat = tr("新建聊天", "New chat")
    val newGroup = tr("新建群聊", "New group")
    val noChats = tr("还没有聊天。点右下角 + 和同事或司机开始聊天。", "No chats yet. Tap + to start chatting with colleagues or drivers.")
    val noResults = tr("没有符合的结果", "No results")
    val groupName = tr("群名称", "Group name")
    val chooseMembers = tr("选择成员", "Choose members")
    val chooseContact = tr("选择联系人", "Choose a contact")
    val create = tr("创建", "Create")
    fun groupMembers(n: Int) = tr("$n 位成员", "$n members")
    val roleOwner = tr("老板", "Owner")
    val roleManager = tr("管理者", "Manager")
    val roleDriver = tr("司机", "Driver")
    val noContacts = tr("公司里还没有其他成员", "No other members in your company yet")
    val you = tr("你", "You")
    val yesterday = tr("昨天", "Yesterday")

    // ---------- 消息预览 ----------
    val previewPhoto = tr("[图片]", "[Photo]")
    val previewVideo = tr("[视频]", "[Video]")
    val previewVoice = tr("[语音]", "[Voice]")
    val previewFile = tr("[文件]", "[File]")
    val previewLocation = tr("[位置]", "[Location]")
    val previewLiveLocation = tr("[实时位置]", "[Live location]")
    val previewVoiceCall = tr("[语音通话]", "[Voice call]")
    val previewVideoCall = tr("[视频通话]", "[Video call]")

    // ---------- 聊天窗 ----------
    val messagePlaceholder = tr("输入讯息", "Message")
    val voiceCall = tr("语音通话", "Voice call")
    val videoCall = tr("视频通话", "Video call")
    val camera = tr("相机", "Camera")
    val album = tr("相册", "Photos")
    val file = tr("文件", "File")
    val location = tr("位置", "Location")
    val recording = tr("正在录音… 松开发送，左滑取消", "Recording… release to send")
    val tapToStop = tr("点 ■ 结束并发送，点 ✕ 取消", "Tap ■ to send, ✕ to cancel")
    val micDenied = tr("没有麦克风权限，请到系统设置中允许", "Microphone access is off. Allow it in Settings.")
    val sending = tr("发送中", "Sending")
    val failed = tr("发送失败，点按重试", "Not sent. Tap to retry")
    val earlier = tr("加载更早的讯息", "Load earlier messages")
    val fileTooLarge = tr("文件超过 50MB，无法发送", "Files over 50 MB can't be sent")
    val openFile = tr("打开", "Open")
    val download = tr("下载", "Download")
    val today = tr("今天", "Today")
    val emptyChat = tr("还没有讯息，打个招呼吧", "No messages yet. Say hello!")

    // ---------- 相机 ----------
    val cameraHint = tr("轻点拍照，按住录像（最长 1 分钟）", "Tap for photo, hold for video (up to 1 min)")
    val cameraDenied = tr("没有相机权限，请到系统设置中允许", "Camera access is off. Allow it in Settings.")
    val retake = tr("重拍", "Retake")

    // ---------- 相册 ----------
    val recents = tr("最近项目", "Recents")
    val favorites = tr("个人收藏", "Favorites")
    val videos = tr("视频", "Videos")
    val addCaption = tr("添加配文…", "Add a caption…")
    val edit = tr("编辑", "Edit")
    fun selectedCount(n: Int) = tr("已选 $n / 10", "$n / 10 selected")
    val maxTen = tr("一次最多选 10 项", "Up to 10 items at a time")
    val photosDenied = tr("没有相册权限，请到系统设置中允许", "Photo access is off. Allow it in Settings.")
    val rotate = tr("旋转", "Rotate")
    val crop = tr("裁成正方形", "Square crop")
    val trim = tr("截取前 60 秒", "Keep first 60 s")
    val reset = tr("还原", "Reset")

    // ---------- 位置 ----------
    val shareLive = tr("共享实时位置", "Share live location")
    val sendCurrent = tr("发送当前位置", "Send current location")
    val nearby = tr("周边地点", "Nearby places")
    val liveFor = tr("共享多久？", "Share for how long?")
    val min30 = tr("30 分钟", "30 minutes")
    val hour1 = tr("1 小时", "1 hour")
    val hour8 = tr("8 小时", "8 hours")
    val locating = tr("正在定位…", "Locating…")
    val locationDenied = tr("没有定位权限，请到系统设置中允许", "Location access is off. Allow it in Settings.")
    val liveSharing = tr("正在共享实时位置", "Sharing live location")
    val liveEnded = tr("实时位置已结束", "Live location ended")
    val stopSharing = tr("停止共享", "Stop sharing")
    fun liveUntil(time: String) = tr("共享至 $time", "Until $time")
    val openInMaps = tr("在地图中打开", "Open in Maps")

    // ---------- 通话 ----------
    val calling = tr("正在呼叫…", "Calling…")
    val incomingVoice = tr("邀请你语音通话", "Voice call")
    val incomingVideo = tr("邀请你视频通话", "Video call")
    val mute = tr("静音", "Mute")
    val hangUp = tr("挂断", "Hang up")
    val speaker = tr("扬声器", "Speaker")
    val answer = tr("接听", "Answer")
    val cameraOff = tr("关闭镜头", "Camera off")
    val cameraOn = tr("开启镜头", "Camera on")
    val callEnded = tr("通话已结束", "Call ended")
    val callDeclined = tr("对方已拒绝", "Declined")
    val callMissed = tr("未接听", "No answer")
    val callCancelled = tr("已取消", "Cancelled")
    val callBusy = tr("对方忙线中", "Busy")
    val callMediaPending = tr("通话服务（腾讯云 TRTC）尚未开通，暂时只能呼叫、接听，没有声音和画面。",
        "The call service (Tencent TRTC) isn't set up yet: calls connect but carry no audio or video.")
    fun callDuration(text: String) = tr("通话时长 $text", "Duration $text")
    val groupCallUnsupported = tr("群聊暂不支持通话", "Group calls aren't supported yet")

    companion object {
        private val zhStrings = ChatStrings(AppLanguage.ZH)
        private val enStrings = ChatStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) zhStrings else enStrings
    }
}

val Strings.chat: ChatStrings get() = ChatStrings.of(language)
