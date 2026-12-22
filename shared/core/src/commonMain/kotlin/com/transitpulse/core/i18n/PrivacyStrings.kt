package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.BreachStatus
import com.transitpulse.core.model.PrivacyRequestKind
import com.transitpulse.core.model.PrivacyRequestStatus

/** 隐私与个人资料（PDPA）界面文案；通过 `strings.privacy` 取用。 */
class PrivacyStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    // ---------- 用户：隐私中心 ----------
    val center = tr("隐私与个人资料", "Privacy & personal data")
    val intro = tr(
        "途脉依照马来西亚《2010 年个人资料保护法》（PDPA，含 2024 年修订）处理你的个人资料。你可以查阅、导出、更正、删除你的资料，或撤回同意；我们会在 21 天内答复。",
        "Transit Pulse processes your personal data under Malaysia's Personal Data Protection Act 2010 (PDPA, as amended in 2024). You may access, export, correct or delete your data, or withdraw consent. We reply within 21 days.",
    )
    val controller = tr("资料使用者", "Data controller")
    val dpo = tr("资料保护官（DPO）", "Data Protection Officer (DPO)")
    val privacyEmail = tr("隐私事务邮箱", "Privacy email")
    val dataLocation = tr("资料存放地点", "Data location")
    val retention = tr("资料保存期限", "Retention periods")
    val exportData = tr("导出我的资料", "Export my data")
    val exportHint = tr("生成一份 JSON 文件，包含账号、个人资料、订单行程、聊天讯息等本人资料。", "Creates a JSON file with your account, profile, trips, chat messages and other personal data.")
    val exporting = tr("正在生成…", "Preparing…")
    val newRequest = tr("提交请求", "Submit a request")
    val requestKind = tr("请求类型", "Request type")
    val details = tr("说明（选填）", "Details (optional)")
    val submit = tr("提交", "Submit")
    val submitted = tr("已提交，我们会在 21 天内答复", "Submitted. We will reply within 21 days.")
    val myRequests = tr("我的请求", "My requests")
    val noRequests = tr("暂无请求", "No requests")
    val cancel = tr("撤回请求", "Withdraw request")
    val dismiss = tr("取消", "Cancel")
    val deleteAccount = tr("注销账号", "Delete my account")
    val deleteWarning = tr(
        "注销后个人资料会被匿名化，聊天讯息、证件照片、通知会被删除，登录账号停用且无法恢复。法律要求保存的订单、财务与同意记录会保留至法定期限（一般 7 年）后删除。企业老板需先取消订阅或转交企业。",
        "Your profile will be anonymised; chat messages, ID photos and notifications will be deleted and your login disabled permanently. Orders, financial and consent records required by law are kept until the statutory period ends (usually 7 years). Company owners must cancel the subscription or hand over the company first.",
    )
    val deleteConfirm = tr("确认申请注销", "Request deletion")
    fun due(date: String) = tr("答复期限 $date", "Reply by $date")
    fun requestedAt(date: String) = tr("提交于 $date", "Submitted $date")
    val response = tr("答复", "Response")

    fun kind(k: PrivacyRequestKind) = when (k) {
        PrivacyRequestKind.ACCESS -> tr("查阅我的资料", "Access my data")
        PrivacyRequestKind.CORRECTION -> tr("更正资料", "Correct my data")
        PrivacyRequestKind.DELETION -> tr("注销账号 / 删除资料", "Delete account / data")
        PrivacyRequestKind.PORTABILITY -> tr("资料携带（转给其他机构）", "Data portability")
        PrivacyRequestKind.WITHDRAW_CONSENT -> tr("撤回同意", "Withdraw consent")
        PrivacyRequestKind.OTHER -> tr("其他", "Other")
    }

    fun status(s: PrivacyRequestStatus) = when (s) {
        PrivacyRequestStatus.PENDING -> tr("待处理", "Pending")
        PrivacyRequestStatus.PROCESSING -> tr("处理中", "Processing")
        PrivacyRequestStatus.COMPLETED -> tr("已完成", "Completed")
        PrivacyRequestStatus.REJECTED -> tr("已驳回", "Rejected")
    }

    // ---------- 平台：合规 ----------
    val tab = tr("合规", "Compliance")
    val requestsTitle = tr("资料当事人请求", "Data subject requests")
    val overdue = tr("已逾期", "Overdue")
    val applicant = tr("申请人", "Applicant")
    val markProcessing = tr("标记处理中", "Mark processing")
    val complete = tr("完成", "Complete")
    val reject = tr("驳回", "Reject")
    val responseHint = tr("答复内容（驳回必须写原因）", "Response (required when rejecting)")
    val runDeletion = tr("执行注销", "Run deletion")
    val runDeletionConfirm = tr(
        "将匿名化该用户资料、删除其讯息与证件照片并停用登录账号，无法撤销。请先核实申请人身份。",
        "This anonymises the user, deletes their messages and ID photos and disables their login. It cannot be undone. Verify the applicant's identity first.",
    )
    val done = tr("已完成", "Done")
    val breachesTitle = tr("资料外泄事件登记", "Data breach register")
    val breachHint = tr(
        "发现外泄后 72 小时内通报个人资料保护专员（PDPA s.12B）；可能造成重大伤害时还须尽快通知受影响用户。事件记录不能删除。",
        "Notify the Personal Data Protection Commissioner within 72 hours of discovery (PDPA s.12B), and affected users without undue delay where significant harm is likely. Records cannot be deleted.",
    )
    val newBreach = tr("登记事件", "Record incident")
    val breachTitle = tr("事件标题", "Title")
    val breachDescription = tr("经过", "Description")
    val detectedAt = tr("发现时间（YYYY-MM-DD HH:MM，马来西亚时间）", "Detected at (YYYY-MM-DD HH:MM, Malaysia time)")
    val categories = tr("涉及资料类别（逗号分隔）", "Data categories (comma separated)")
    val affected = tr("受影响人数", "People affected")
    val significant = tr("可能造成重大伤害", "Significant harm likely")
    val commissionerNotified = tr("已通报专员", "Commissioner notified")
    val subjectsNotified = tr("已通知受影响用户", "Affected users notified")
    val containment = tr("处置措施", "Containment / remediation")
    fun commissionerDue(date: String) = tr("通报期限 $date", "Notify Commissioner by $date")
    fun breachStatus(s: BreachStatus) = when (s) {
        BreachStatus.OPEN -> tr("处理中", "Open")
        BreachStatus.CONTAINED -> tr("已控制", "Contained")
        BreachStatus.CLOSED -> tr("已结案", "Closed")
    }
    val settingsTitle = tr("资料使用者与 DPO", "Controller & DPO")
    val controllerName = tr("资料使用者名称", "Controller name")
    val registrationNo = tr("注册号（SSM）", "Registration no. (SSM)")
    val address = tr("地址", "Address")
    val dpoName = tr("DPO 姓名", "DPO name")
    val dpoEmail = tr("DPO 邮箱", "DPO email")
    val dpoPhone = tr("DPO 电话", "DPO phone")
    val purgeTitle = tr("到期资料清理", "Expired data clean-up")
    val purgeHint = tr("系统每天 03:17（UTC）自动清理超过保存期限的资料；也可以立即执行。", "Expired data is cleaned up automatically every day at 03:17 UTC. You can also run it now.")
    val purgeNow = tr("立即清理", "Run now")
    val purgeQueue = tr("处理待删除文件 / 账号", "Process deletion queue")
    fun result(text: String) = tr("结果：$text", "Result: $text")
    val invalidTime = tr("时间格式不正确", "Invalid time format")

    // ---------- 错误 ----------
    val requestOpen = tr("同类请求尚未处理完，请等待答复", "A request of this type is still open")
    val ownerActive = tr("该用户仍是营运中企业的老板，需先取消订阅或转交企业", "This user still owns an active company; cancel or hand over the company first")
    val reasonRequired = tr("驳回时请写明原因", "Please give a reason for rejecting")

    companion object {
        private val zhStrings = PrivacyStrings(AppLanguage.ZH)
        private val enStrings = PrivacyStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) zhStrings else enStrings
    }
}

val Strings.privacy: PrivacyStrings get() = PrivacyStrings.of(language)
