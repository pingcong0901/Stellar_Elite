package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.CompanyDocumentKind
import com.transitpulse.core.model.CompanyRole
import com.transitpulse.core.model.CustomerChannel
import com.transitpulse.core.model.PlatformContact

/**
 * 协议与政策、联系我们、紧急求助、企业文件、取消订阅、操作日志、导出的界面文案。
 * 中英文写在同一处；通过 `strings.compliance` 取用。
 */
class ComplianceStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    // ---------- 注册勾选 / 补签 ----------
    val agreePrefix = tr("我已阅读并同意：", "I have read and agree to:")
    val agreeRequired = tr("请先勾选同意上述文件", "Please agree to the documents above first")
    val gateTitle = tr("请阅读并同意以下文件", "Please review and accept")
    val gateBody = tr(
        "继续使用前，请阅读并同意以下文件（新注册尚未确认，或文件已更新）。",
        "Before you continue, please review and accept the following documents (not yet accepted, or updated).",
    )
    val agreeContinue = tr("同意并继续", "Accept and continue")
    val declineSignOut = tr("不同意，退出登录", "Decline and sign out")
    val view = tr("查看", "View")
    fun versionLine(version: String, date: String) = tr("版本 $version · 生效日期 $date", "Version $version · Effective $date")
    val translationPending = tr("该语言版本暂未提供，以下显示其他语言版本。", "This language version is not available yet; another language version is shown below.")

    // ---------- 设置：语言与主题 ----------
    val followSystem = tr("跟随系统", "System")
    val theme = tr("主题", "Theme")
    val themeLight = tr("浅色", "Light")
    val themeDark = tr("深色", "Dark")

    // ---------- 协议中心 ----------
    val legalCenter = tr("协议与联系我们", "Policies & contact")
    val platformPolicies = tr("平台政策与协议", "Platform policies")
    val companyDocsForMe = tr("所属企业的文件", "Your company's documents")
    val companyDocEmpty = tr("企业尚未填写", "Not provided by the company yet")
    fun audience(a: String) = when (a) {
        "company" -> tr("入驻企业", "For companies")
        "end_user" -> tr("终端用户", "For end users")
        "manual" -> tr("使用手册", "Manuals")
        else -> tr("公开政策", "Public policies")
    }
    val contactUs = tr("联系我们 / 投诉", "Contact & complaints")
    val generalEmail = tr("通用咨询", "General enquiries")
    val supportEmail = tr("技术支持与投诉", "Support & complaints")
    val whatsapp = tr("紧急 WhatsApp（仅全平台故障）", "Emergency WhatsApp (platform outage only)")
    val website = tr("官网", "Website")
    val supportHours = tr("支持时段：周一至周五 09:00–18:00（UTC+8），周末及公共假期仅处理全平台紧急故障。",
        "Support hours: Mon–Fri 09:00–18:00 (UTC+8). Weekends and public holidays: platform-wide outages only.")
    val complaintHint = tr(
        "举报运输企业违规、无证营运、欺诈：请发邮件至 ${PlatformContact.SUPPORT_EMAIL} 并附上证据。行程、车费、退款、失物请直接联系该运输企业。",
        "To report a company for violations, unlicensed operation or fraud, email ${PlatformContact.SUPPORT_EMAIL} with evidence. For trips, fares, refunds and lost items, contact the transport company directly.",
    )
    val entityLine = "${PlatformContact.ENTITY} (SSM ${PlatformContact.SSM_NO}) · Johor, Malaysia"
    val complaintSubject = tr("途脉投诉 / 支持", "Transit Pulse support")
    val openFailed = tr("无法打开，请手动联系。", "Could not open it. Please contact manually.")

    fun companyDocKind(k: CompanyDocumentKind) = when (k) {
        CompanyDocumentKind.PASSENGER_TERMS -> tr("乘客服务协议", "Passenger terms")
        CompanyDocumentKind.PASSENGER_PRIVACY -> tr("乘客隐私政策", "Passenger privacy policy")
        CompanyDocumentKind.RIDE_RULES -> tr("乘车规则", "Ride rules")
        CompanyDocumentKind.DRIVER_AGREEMENT -> tr("司机协议", "Driver agreement")
        CompanyDocumentKind.INSURANCE_NOTE -> tr("保险说明", "Insurance information")
    }

    // ---------- 司机端 ----------
    val emergency = tr("紧急求助", "Emergency")
    val emergencyHint = tr("遇到事故、危险或乘客突发情况，请先确保安全，再联系所属公司。生命危险请直接拨打 999。",
        "In an accident, danger or passenger emergency, get to safety first, then contact your company. If life is at risk, call 999.")
    fun callCompany(name: String) = tr("致电 $name", "Call $name")
    val call999 = tr("拨打 999（警察 / 救护 / 消防）", "Call 999 (police / ambulance / fire)")
    val noCompanyPhone = tr("公司尚未填写客服电话，请联系公司管理员在后台“企业”中填写。", "Your company has not set a phone number yet.")
    val callCustomer = tr("拨打客户", "Call customer")
    val navigatePickup = tr("导航到上车点", "Navigate to pickup")
    val navigateDropoff = tr("导航到目的地", "Navigate to drop-off")

    // ---------- 后台：企业 ----------
    val tabCompany = tr("企业", "Company")
    val tabAudit = tr("日志", "Audit log")
    val subscription = tr("订阅", "Subscription")
    fun subscriptionLine(plan: String, end: String) = tr("方案：$plan　到期：$end", "Plan: $plan　Ends: $end")
    val cancelSubscription = tr("取消订阅", "Cancel subscription")
    fun cancelConfirm(end: String) = tr(
        "取消后，服务持续到 $end，到期后不再续费。已支付的订阅费不予退还（订阅协议第 3 条）。到期前可随时恢复。",
        "Service continues until $end and will not renew. Fees already paid are non-refundable (Subscription Agreement §3). You can resume any time before then.",
    )
    val confirmCancel = tr("确认取消", "Confirm cancellation")
    val keepSubscription = tr("暂不取消", "Keep subscription")
    val resumeSubscription = tr("恢复订阅", "Resume subscription")
    fun cancelledLine(end: String) = tr("已取消订阅：服务到 $end 结束，到期不再续费。", "Cancelled: service ends on $end and will not renew.")
    val cancelledChip = tr("已取消订阅", "Cancelled")
    val renewHint = tr("续费、发票请联系 ${PlatformContact.SUPPORT_EMAIL}", "For renewals and invoices, email ${PlatformContact.SUPPORT_EMAIL}")

    val contactTitle = tr("企业联系方式", "Company contact")
    val contactHint = tr("司机端“紧急求助”会拨打这里的客服电话。", "The driver app's Emergency button calls this phone number.")
    val contactSaved = tr("已保存", "Saved")

    val companyDocsTitle = tr("企业文件", "Company documents")
    val companyDocsHint = tr(
        "以下文件由贵公司自行编写，并对内容的真实合法负责；平台不审核、不背书。司机可在司机端查看司机协议、乘车规则、保险说明；乘客协议与乘客隐私政策为客户端开放预留。",
        "Your company writes these documents and is responsible for their accuracy and legality; the platform does not review or endorse them. Drivers can read the driver agreement, ride rules and insurance information in the driver app. Passenger documents are reserved for the future customer app.",
    )
    fun docUpdated(date: String) = tr("更新于 $date", "Updated $date")

    val customerChannelTitle = tr("客户端（乘客端）", "Customer app")
    fun customerChannel(c: CustomerChannel) = when (c) {
        CustomerChannel.OFF -> tr("未开放（预留）", "Not available yet (reserved)")
        CustomerChannel.INVITE_ONLY -> tr("已开通：企业专属入口", "Enabled: company-only access")
    }
    val customerChannelExplain = tr(
        "客户端将来只以“企业专属入口”开放：乘客通过贵公司提供的专属链接或企业代码进入贵公司的订车页面，只能看到贵公司；平台不公开列出、不推荐、不撮合任何企业。开放前需先填写乘客服务协议、乘客隐私政策、乘车规则，并由平台开通。",
        "The customer app will only open in company-only mode: passengers reach your booking page through your own link or company code and see only your company. The platform does not list, recommend or match companies. Before it opens, fill in the passenger terms, passenger privacy policy and ride rules; the platform then enables it.",
    )
    fun customerReadiness(done: Int, total: Int) = tr("乘客文件已填写 $done / $total", "Passenger documents: $done / $total")

    // ---------- 操作日志 ----------
    val auditTitle = tr("操作日志", "Audit log")
    val auditHint = tr("记录本企业订单、司机、车辆、保养、价格、企业资料、企业文件、账号的新增、修改、删除。日志不能修改或删除。",
        "Records every create, update and delete of bookings, drivers, vehicles, maintenance, fares, company details, company documents and accounts. Entries cannot be edited or deleted.")
    val auditEmpty = tr("暂无记录", "No entries")
    val loadMore = tr("加载更多", "Load more")
    val systemActor = tr("系统", "System")
    fun entity(e: String) = when (e) {
        "orders" -> tr("订单", "Booking")
        "drivers" -> tr("司机", "Driver")
        "vehicles" -> tr("车辆", "Vehicle")
        "vehicle_maintenance" -> tr("保养", "Maintenance")
        "fare_rules" -> tr("价格", "Fare")
        "companies" -> tr("企业资料", "Company")
        "company_documents" -> tr("企业文件", "Company document")
        "profiles" -> tr("账号", "Account")
        else -> e
    }
    fun action(a: String) = when (a) {
        "insert" -> tr("新增", "Created")
        "update" -> tr("修改", "Updated")
        "delete" -> tr("删除", "Deleted")
        else -> a
    }

    // ---------- 导出 ----------
    val exportCsv = tr("导出 CSV", "Export CSV")
    val exportExcel = tr("导出 Excel", "Export Excel")
    val sheetBookings = tr("订单台账", "Bookings")
    val sheetReport = tr("营运报表", "Report")
    fun exportedTo(where: String) = tr("已导出：$where", "Exported: $where")
    val exportShared = tr("已打开系统分享，请选择保存位置或发送方式。", "The share sheet is open. Choose where to save or send it.")
    val exportFailed = tr("导出失败，请重试。", "Export failed. Please try again.")
    val exportNothing = tr("当前列表没有可导出的数据", "Nothing to export in the current list")
    val bookingHeader = if (zh) listOf(
        "订单号", "用车时间", "服务类型", "状态", "客户", "客户电话", "人数", "航班", "上车地点", "目的地", "司机", "车牌",
        "币种", "金额", "收款状态", "已收", "收款方式", "实际开始", "实际结束", "里程(km)", "过路费", "油费", "停车费", "其他费用", "费用合计",
        "内部备注", "行程备注",
    ) else listOf(
        "Booking no.", "Service time", "Service", "Status", "Customer", "Customer phone", "Pax", "Flight", "Pickup", "Drop-off", "Driver", "Plate",
        "Currency", "Amount", "Payment", "Paid", "Method", "Actual start", "Actual end", "Distance (km)", "Toll", "Fuel", "Parking", "Other", "Expenses",
        "Internal note", "Trip note",
    )
    val reportHeader = if (zh) listOf("维度", "项目", "币种", "订单", "完成", "取消", "营收", "已收", "未收", "费用", "里程(km)")
    else listOf("Dimension", "Item", "Currency", "Bookings", "Completed", "Cancelled", "Revenue", "Collected", "Outstanding", "Expenses", "Distance (km)")
    fun dimension(d: String) = when (d) {
        "total" -> tr("总计", "Total")
        "driver" -> tr("司机", "Driver")
        "vehicle" -> tr("车辆", "Vehicle")
        "service" -> tr("服务类型", "Service")
        else -> d
    }

    // ---------- 企业角色与员工 ----------
    fun companyRole(r: CompanyRole?) = when (r) {
        CompanyRole.OWNER -> tr("企业老板", "Owner")
        CompanyRole.MANAGER -> tr("管理者", "Manager")
        null -> ""
    }
    val signUpAsOwner = tr("企业入驻（老板）", "New company (owner)")
    val signUpAsManager = tr("管理者（邀请码）", "Manager (invite code)")
    val managerSignUpHint = tr("请填写企业老板在后台“企业 → 员工”中生成的邀请码。邀请码一次性使用，7 天内有效。",
        "Enter the invite code your company owner created under Company → Staff. Each code works once and expires after 7 days.")
    val inviteCode = tr("邀请码", "Invite code")
    val signUpRejected = tr(
        "注册失败：邀请码无效或已过期，或公司资料未填写完整。请检查后重试。",
        "Sign-up failed: the invite code is invalid or expired, or the company details are incomplete. Please check and try again.",
    )
    val ownerOnlySubscription = tr("取消或恢复订阅请联系企业老板。", "Ask your company owner to cancel or resume the subscription.")
    val staffTitle = tr("员工（后台账号）", "Staff (back-office accounts)")
    val staffHint = tr(
        "管理者可以使用除“订阅”和“员工”以外的全部后台功能。邀请管理者：生成邀请码发给对方，对方在后台端注册时选择“管理者（邀请码）”并填写。",
        "Managers can use every back-office feature except Subscription and Staff. To invite one, create a code and send it to them; they choose “Manager (invite code)” when signing up in the admin app.",
    )
    val createInvite = tr("生成邀请码", "Create invite code")
    val activeInvites = tr("未使用的邀请码", "Unused invite codes")
    fun inviteExpires(date: String) = tr("有效期至 $date", "Expires $date")
    val revoke = tr("撤销", "Revoke")
    val removeManager = tr("移除", "Remove")
    fun removeManagerConfirm(name: String) = tr(
        "确定移除管理者“$name”？移除后该账号立即失去本企业后台权限，之后可重新邀请。",
        "Remove manager “$name”? The account immediately loses access to your company's back office. You can invite them again later.",
    )
    val copied = tr("已复制", "Copied")
    val copy = tr("复制", "Copy")

    // ---------- 平台管理员 ----------
    val viewAudit = tr("操作日志", "Audit log")
    val viewCompanyDocs = tr("企业文件", "Documents")

    companion object {
        private val ZH = ComplianceStrings(AppLanguage.ZH)
        private val EN = ComplianceStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) ZH else EN
    }
}

/** 合规与运营支持文案。 */
val Strings.compliance: ComplianceStrings get() = ComplianceStrings.of(language)
