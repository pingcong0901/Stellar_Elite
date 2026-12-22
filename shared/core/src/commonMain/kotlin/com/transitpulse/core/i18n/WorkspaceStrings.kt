package com.transitpulse.core.i18n

import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.ExpenseStatus
import com.transitpulse.core.model.ExpenseCategory
import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.AppNotification
import com.transitpulse.core.model.ExpiryAlert
import com.transitpulse.core.model.Feature
import com.transitpulse.core.model.RequestStatus
import com.transitpulse.core.model.Tier

/** 五页框架（首页 / 讯息 / 订单 / 定位·财务 / 我）、套餐订阅、讯息、定位、财务的界面文案；通过 `strings.workspace` 取用。 */
class WorkspaceStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    // ---------- 底部导航 ----------
    val tabHome = tr("首页", "Home")
    val tabMessages = tr("讯息", "Messages")
    val tabOrders = tr("订单", "Orders")
    val tabLocation = tr("定位", "Location")
    val tabFinance = tr("财务", "Finance")
    val tabMe = tr("我", "Me")

    // ---------- 首页 ----------
    val todayOverview = tr("今日概览", "Today")
    val todayOrders = tr("今日订单", "Today's orders")
    val awaitingDispatch = tr("待派车", "To dispatch")
    val ongoing = tr("进行中", "Ongoing")
    val monthRevenue = tr("本月营收", "Revenue this month")
    val onDutyDrivers = tr("在班司机", "Drivers on duty")
    val quickEntries = tr("常用功能", "Shortcuts")
    val upcoming = tr("即将出发", "Upcoming")
    val noUpcoming = tr("暂无即将出发的订单", "No upcoming orders")
    val alertsTitle = tr("待办提醒", "Reminders")
    val viewAll = tr("查看全部", "View all")
    val back = tr("返回", "Back")
    val restrictedUntilApproved = tr("审核通过前可以浏览各页面，新建订单、派车、添加车辆与司机等操作将在审核通过后开放。", "You can browse every page now; creating orders, dispatching and adding vehicles or drivers open once your application is approved.")

    // ---------- 讯息 ----------
    val noMessages = tr("暂无讯息", "No messages")
    val markAllRead = tr("全部已读", "Mark all read")
    val notificationsTitle = tr("通知", "Notifications")

    fun alertTitle(a: ExpiryAlert): String {
        val what = when (a.kind) {
            "road_tax" -> tr("路税", "Road tax")
            "insurance" -> tr("保险", "Insurance")
            "permit" -> tr("准证", "Permit")
            "inspection" -> tr("验车", "Inspection")
            "driver_license" -> tr("驾照", "Driving licence")
            "driver_psv" -> tr("PSV 职业驾照", "PSV licence")
            "company_registration" -> tr("公司注册", "Company registration")
            "subscription" -> tr("订阅", "Subscription")
            "passport" -> tr("护照", "Passport")
            else -> a.kind
        }
        return listOfNotNull(a.subject, what).joinToString(" · ")
    }

    fun dueText(days: Int) = when {
        days < 0 -> tr("已过期 ${-days} 天", "Expired ${-days} days ago")
        days == 0 -> tr("今天到期", "Expires today")
        else -> tr("$days 天后到期", "Expires in $days days")
    }

    /** 讯息标题与内容。[statusName]：订单状态的显示名。 */
    fun notification(n: AppNotification, statusName: (String) -> String): Pair<String, String> {
        val no = n.param("order_no").orEmpty()
        val note = n.param("note")?.takeIf { it.isNotBlank() }
        val approved = n.param("status") in setOf("verified", "active")
        return when (n.kind) {
            "order_assigned" -> tr("新任务：$no", "New job: $no") to listOfNotNull(n.param("pickup"), n.param("dropoff")).joinToString(" → ")
            "order_unassigned" -> tr("任务已改派：$no", "Job reassigned: $no") to tr("该任务已不再由你执行。", "This job is no longer assigned to you.")
            "order_cancelled" -> tr("任务已取消：$no", "Job cancelled: $no") to listOfNotNull(n.param("pickup"), n.param("dropoff")).joinToString(" → ")
            "order_progress" -> tr("行程更新：$no", "Trip update: $no") to
                listOfNotNull(n.param("driver"), n.param("status")?.let(statusName)).joinToString(" · ")
            "kyc_reviewed" -> (if (approved) tr("KYC 复审通过", "KYC approved") else tr("KYC 被退回", "KYC returned")) to
                (note ?: tr("请在“我 → KYC 认证”查看。", "See Me → KYC verification."))
            "company_reviewed" -> (if (approved) tr("入驻审核通过，试用已开始", "Application approved, trial started")
                                   else tr("入驻申请被退回", "Application returned")) to (note ?: "")
            "company_profile_reviewed" -> (if (approved) tr("企业资料复审通过", "Company profile approved")
                                           else tr("企业资料被退回", "Company profile returned")) to (note ?: "")
            "vehicle_reviewed" -> (if (approved) tr("车辆认证通过：", "Vehicle approved: ") else tr("车辆认证被退回：", "Vehicle returned: ")) +
                n.param("plate").orEmpty() to (note ?: "")
            "driver_joined" -> tr("新司机加入", "New driver joined") to n.param("name").orEmpty()
            "manager_joined" -> tr("新管理者加入", "New manager joined") to n.param("name").orEmpty()
            "subscription_updated" -> tr("套餐已开通", "Plan activated") to
                listOfNotNull(n.param("tier")?.let { t -> Tier.entries.firstOrNull { it.dbValue == t }?.let(::tierName) },
                    n.param("ends_at")?.take(10)?.let { tr("有效期至 $it", "valid until $it") }).joinToString(" · ")
            "subscription_rejected" -> tr("套餐申请被退回", "Plan request returned") to (note ?: "")
            "shift_assigned", "shift_changed", "shift_cancelled" -> when (n.kind) {
                "shift_assigned" -> tr("新班次", "New shift")
                "shift_changed" -> tr("班次已调整", "Shift changed")
                else -> tr("班次已取消", "Shift cancelled")
            } to listOfNotNull(n.param("date"), listOfNotNull(n.param("start"), n.param("end")).joinToString("–"), n.param("plate"))
                .filter { it.isNotBlank() }.joinToString(" · ")
            "expense_submitted" -> tr("新的报销申请", "New expense claim") to
                listOfNotNull(n.param("driver"), money(n), n.param("category")?.let { c -> ExpenseCategory.fromDb(c)?.let(::categoryName) })
                    .joinToString(" · ")
            "expense_reviewed" -> when (n.param("status")) {
                "approved" -> tr("报销已批准", "Claim approved")
                "paid" -> tr("报销已付款", "Claim paid")
                else -> tr("报销被驳回", "Claim rejected")
            } to listOfNotNull(money(n), note).joinToString(" · ")
            "chat_report" -> tr("新的聊天举报", "New chat report") to n.param("reason").orEmpty()
            "privacy_request" -> tr("新的个人资料请求", "New personal data request") to
                n.param("kind")?.let { PrivacyStrings.of(language).kind(com.transitpulse.core.model.PrivacyRequestKind.fromDb(it)) }.orEmpty()
            "privacy_request_handled" -> tr("你的个人资料请求已处理", "Your personal data request was handled") to
                listOfNotNull(
                    n.param("status")?.let { PrivacyStrings.of(language).status(com.transitpulse.core.model.PrivacyRequestStatus.fromDb(it)) },
                    note,
                ).joinToString(" · ")
            else -> n.kind to ""
        }
    }

    private fun money(n: AppNotification): String? =
        n.param("amount")?.let { a -> (n.param("currency")?.let { Currency.entries.firstOrNull { c -> c.name == it }?.symbol } ?: "") + a }

    // ---------- 司机排班 ----------
    val schedule = tr("司机排班", "Driver shifts")
    val mySchedule = tr("我的排班", "My shifts")
    val addShift = tr("添加班次", "Add shift")
    val editShift = tr("修改班次", "Edit shift")
    val shiftDate = tr("日期", "Date")
    val shiftStart = tr("开始（如 08:00）", "Start (e.g. 08:00)")
    val shiftEnd = tr("结束（如 17:00，早于开始=跨夜）", "End (e.g. 17:00; earlier = overnight)")
    val shiftVehicle = tr("车辆（可不选）", "Vehicle (optional)")
    val noVehicle = tr("不指定车辆", "No vehicle")
    val shiftNote = tr("备注", "Note")
    val previousWeek = tr("上一周", "Previous week")
    val scheduleDriverColumn = tr("司机 / 车牌", "Driver / plate")
    val nextWeek = tr("下一周", "Next week")
    val thisWeek = tr("本周", "This week")
    val copyToNextWeek = tr("复制本周到下一周", "Copy this week to next")
    fun copiedShifts(n: Int) = tr("已复制 $n 个班次（时间冲突的已跳过）", "Copied $n shifts (overlaps skipped)")
    val noShifts = tr("这一天没有班次", "No shifts")
    val noUpcomingShifts = tr("近期没有排班", "No upcoming shifts")
    val invalidTime = tr("时间格式不正确，请填写如 08:00", "Invalid time, use e.g. 08:00")
    val shiftOverlapLocal = tr("该司机这段时间已有班次", "This driver already has a shift at that time")
    val pickDriver = tr("选择司机", "Choose driver")
    fun hours(minutes: Int) = tr("${minutes / 60} 小时" + (if (minutes % 60 > 0) " ${minutes % 60} 分" else ""),
        "${minutes / 60}h" + (if (minutes % 60 > 0) " ${minutes % 60}m" else ""))
    fun weekday(d: kotlinx.datetime.LocalDate) = if (language == AppLanguage.ZH)
        listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[d.dayOfWeek.ordinal]
    else listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[d.dayOfWeek.ordinal]
    val today = tr("今天", "Today")
    val onDutyNow = tr("上班中", "On duty")
    val offDutyNow = tr("未上班", "Off duty")

    // ---------- 费用报销及成本 ----------
    val expenses = tr("费用与报销", "Expenses & claims")
    val myClaims = tr("我的报销", "My claims")
    val newClaim = tr("申请报销", "New claim")
    val addExpense = tr("记录费用", "Add expense")
    val pendingClaims = tr("待审核报销", "Claims to review")
    val noPendingClaims = tr("没有待审核的报销", "No claims to review")
    val expenseList = tr("费用明细", "Expense entries")
    val costSummary = tr("成本汇总", "Cost summary")
    val tripCosts = tr("行程费用（订单里填写的过路 / 油 / 停车）", "Trip costs (toll / fuel / parking on bookings)")
    val totalCost = tr("总成本", "Total cost")
    val revenue = tr("营收", "Revenue")
    val grossProfit = tr("毛利（营收 − 成本）", "Gross profit (revenue − cost)")
    val amount = tr("金额", "Amount")
    val category = tr("类别", "Category")
    val expenseDate = tr("日期", "Date")
    val description = tr("说明", "Description")
    val relatedDriver = tr("相关司机（可不选）", "Driver (optional)")
    val approve = tr("批准", "Approve")
    val reject = tr("驳回", "Reject")
    val markPaid = tr("标记已付款", "Mark paid")
    val withdraw = tr("撤回", "Withdraw")
    val delete = tr("删除", "Delete")
    val noExpenses = tr("这段时间没有费用记录", "No expenses in this period")
    val claimHint = tr("填写金额与类别后提交，公司后台审核通过后会通知你。", "Submit the amount and category. You'll be notified once the company reviews it.")
    val invalidAmount = tr("请填写大于 0 的金额", "Enter an amount above 0")
    fun categoryName(c: ExpenseCategory) = when (c) {
        ExpenseCategory.FUEL -> tr("油费", "Fuel")
        ExpenseCategory.TOLL -> tr("过路费", "Toll")
        ExpenseCategory.PARKING -> tr("停车费", "Parking")
        ExpenseCategory.MAINTENANCE -> tr("维修保养", "Maintenance")
        ExpenseCategory.INSURANCE -> tr("保险", "Insurance")
        ExpenseCategory.ROAD_TAX -> tr("路税", "Road tax")
        ExpenseCategory.SALARY -> tr("工资", "Salary")
        ExpenseCategory.RENTAL -> tr("租金 / 车贷", "Rental / loan")
        ExpenseCategory.OFFICE -> tr("办公", "Office")
        ExpenseCategory.MEAL -> tr("餐费", "Meals")
        ExpenseCategory.OTHER -> tr("其他", "Other")
    }
    fun expenseStatus(s: ExpenseStatus) = when (s) {
        ExpenseStatus.PENDING -> tr("待审核", "Pending")
        ExpenseStatus.APPROVED -> tr("已批准", "Approved")
        ExpenseStatus.REJECTED -> tr("已驳回", "Rejected")
        ExpenseStatus.PAID -> tr("已付款", "Paid")
    }
    val claimTag = tr("报销", "Claim")
    val expenseHeader get() = if (language == AppLanguage.ZH)
        listOf("日期", "类别", "类型", "金额", "币种", "状态", "车辆", "司机", "说明", "审核备注")
    else listOf("Date", "Category", "Type", "Amount", "Currency", "Status", "Vehicle", "Driver", "Description", "Review note")
    val scheduleHeader get() = if (language == AppLanguage.ZH)
        listOf("日期", "星期", "司机", "开始", "结束", "时长(小时)", "车辆", "备注")
    else listOf("Date", "Day", "Driver", "Start", "End", "Hours", "Vehicle", "Note")
    val sheetExpenses = tr("费用明细", "Expenses")
    val sheetSchedule = tr("排班表", "Shifts")

    // ---------- 套餐 ----------
    val subscription = tr("订阅与套餐", "Subscription & plan")
    val currentPlan = tr("当前套餐", "Current plan")
    val usage = tr("配额使用", "Usage")
    val vehicles = tr("车辆", "Vehicles")
    val managers = tr("管理账号", "Admin accounts")
    val drivers = tr("司机账号", "Driver accounts")
    val perMonth = tr("/ 月", "/ month")
    val validUntil = tr("有效期至", "Valid until")
    val trial = tr("试用中", "Trial")
    val monthly = tr("月付", "Monthly")
    val yearly = tr("年付", "Yearly")
    val yearlyHint = tr("付 10 个月用 12 个月", "Pay 10 months, use 12")
    val extras = tr("增购配额", "Extra quota")
    val addonsTitle = tr("加购模块", "Add-on modules")
    val includedInPlan = tr("套餐已含", "Included")
    val featuresTitle = tr("已开通功能", "Enabled features")
    val monthlyTotal = tr("每月费用", "Monthly total")
    val periodTotal = tr("本期应付", "Amount due")
    val changePlan = tr("变更套餐 / 增购", "Change plan / add quota")
    val submitRequest = tr("提交申请", "Submit request")
    val requestNote = tr("备注（如转账参考号）", "Note (e.g. transfer reference)")
    val requestHint = tr(
        "提交后平台会与你确认报价与付款方式，确认收款后开通。已开通的配额与功能立即生效。",
        "After you submit, the platform confirms the quotation and payment with you, then activates it. New quota and features take effect immediately.",
    )
    val pendingRequest = tr("待平台处理的申请", "Request awaiting platform")
    val cancelRequest = tr("撤回申请", "Withdraw request")
    val requestSubmitted = tr("已提交，平台会尽快联系你。", "Submitted. The platform will contact you shortly.")
    val ownerOnlySubscription = tr("订阅只能由企业老板查看与变更。", "Only the company owner can view and change the subscription.")
    val recommended = tr("主推方案", "Recommended")
    val enterpriseFrom = tr("起 / 月", "from / month")
    val enterpriseQuote = tr("年费按实际需求制定", "Annual fee by quotation")
    val custom = tr("定制", "Custom")
    val upgradeToUse = tr("升级或加购后可用", "Upgrade or add on to use")
    val noAddonsForTier = tr("此套餐已包含全部模块，无需加购", "This plan already includes every module")

    // 功能入口拦截弹窗
    val notVerifiedTitle = tr("尚未完成认证", "Verification required")
    val notVerifiedCompany = tr("完成企业资料与 KYC 认证、并通过平台审核后即可使用此功能。", "Complete your company profile and KYC, and pass platform review, to use this feature.")
    val notVerifiedDriver = tr("完成 KYC 认证并经公司审核后即可使用此功能。", "Complete KYC and get approved by your company to use this feature.")
    val goVerify = tr("去认证", "Verify now")
    val pendingReviewTitle = tr("等待平台审核", "Waiting for platform review")
    val pendingReviewBody = tr("企业资料与 KYC 已通过，入驻申请正在等平台审核，审核开通后即可使用此功能。", "Your company profile and KYC are verified. Your application is waiting for platform review; this feature opens once it is approved.")
    val later = tr("稍后", "Later")
    val signOutConfirm = tr("确定要退出登录吗？", "Sign out of this account?")
    val gotIt = tr("知道了", "OK")
    val featureLockedTitle = tr("当前套餐未包含此功能", "Not included in your plan")
    fun featureIncludedIn(feature: String, tier: String?) =
        if (tier == null) tr("「$feature」暂未开放。", "\"$feature\" isn't available yet.")
        else tr("「$feature」包含在 $tier 及以上套餐。", "\"$feature\" is included in $tier and above.")
    fun featureAddable(price: Int) = tr("也可在当前套餐单独加购（RM$price / 月）。", "You can also add it to your current plan (RM$price / month).")
    fun yourPlan(tier: String) = tr("你目前的套餐：$tier", "Your plan: $tier")
    val askOwnerToUpgrade = tr("请联系企业老板升级套餐或加购。", "Ask the company owner to upgrade or add it on.")
    val goSubscribe = tr("去订阅", "View plans")
    val upgradeOrAddon = tr("升级或加购", "Upgrade or add on")

    // 忘记密码 / 邮箱确认
    val forgotPassword = tr("忘记密码？", "Forgot password?")
    val resetPasswordTitle = tr("重置密码", "Reset password")
    val resetPasswordHint = tr("输入注册邮箱，我们会发送一封重置密码的邮件，点开邮件里的链接即可设置新密码。", "Enter your sign-up email. We'll send a link to set a new password.")
    val sendResetLink = tr("发送邮件", "Send email")
    val resetLinkSent = tr("已发送。请查收邮件（也看看垃圾邮件箱），按链接设置新密码后回到 App 登录。", "Sent. Check your inbox (and spam), set a new password from the link, then sign in here.")
    val confirmEmailSent = tr("注册成功！请到邮箱点开确认链接，确认后回到 App 登录。", "Account created! Open the confirmation link in your email, then sign in here.")
    fun lockedFeature(f: Feature): String {
        val tier = Tier.lowestWith(f)?.let(::tierName).orEmpty()
        return tr("$tier 功能", "$tier feature") + (f.addonPrice?.let { tr(" · 也可单独加购 RM$it / 月", " · or add on for RM$it / month") } ?: "")
    }
    fun quotaFull(what: String, limit: Int) = tr("$what 已达上限（$limit），请增购或升级套餐", "$what limit reached ($limit). Add quota or upgrade.")

    fun tierName(t: Tier) = when (t) {
        Tier.STARTER -> tr("Starter 入门版", "Starter")
        Tier.BUSINESS -> tr("Business 商业版", "Business")
        Tier.PROFESSIONAL -> tr("Professional 专业版", "Professional")
        Tier.ENTERPRISE -> tr("Enterprise 企业定制版", "Enterprise")
    }
    fun tierAudience(t: Tier) = when (t) {
        Tier.STARTER -> tr("小型企业", "Small business")
        Tier.BUSINESS -> tr("主推方案", "Recommended")
        Tier.PROFESSIONAL -> tr("规模型企业", "Growing fleet")
        Tier.ENTERPRISE -> tr("大型企业", "Large enterprise")
    }
    fun tierDescription(t: Tier) = when (t) {
        Tier.STARTER -> tr("适合刚开始数字化管理的小型包车及运输企业。", "For small charter and transport companies starting to go digital.")
        Tier.BUSINESS -> tr("适合拥有多名司机及数辆至十辆车的成长型运输企业。", "For growing companies with several drivers and up to ten vehicles.")
        Tier.PROFESSIONAL -> tr("适合中大型车队及具有多个管理团队的运输企业。", "For mid-to-large fleets with multiple management teams.")
        Tier.ENTERPRISE -> tr("适合大型运输企业、集团及多分支机构。", "For large transport companies, groups and multi-branch organisations.")
    }
    fun tierHighlights(t: Tier): List<String> = when (t) {
        Tier.STARTER -> listOf(tr("订单台账管理", "Order ledger"), tr("司机档案管理", "Driver records"), tr("车辆档案管理", "Vehicle records"),
            tr("企业自主调度管理", "Self-dispatch"), tr("行程记录管理", "Trip records"), tr("基础营运数据报表", "Basic reports"),
            tr("基础角色权限管理", "Basic roles"))
        Tier.BUSINESS -> listOf(tr("包含 Starter 全部功能", "Everything in Starter"), tr("司机排班及工作状态管理", "Driver shifts & duty status"),
            tr("车辆维修及保养记录", "Maintenance records"), tr("费用及财务台账", "Expense & finance ledger"), tr("Excel 数据导出", "Excel export"),
            tr("进阶营运数据报表", "Advanced reports"), tr("更完整的角色权限管理", "Fuller role permissions"))
        Tier.PROFESSIONAL -> listOf(tr("包含 Business 全部功能", "Everything in Business"), tr("多部门及团队管理", "Departments & teams"),
            tr("进阶角色与权限控制", "Advanced permissions"), tr("多维度营运数据报表", "Multi-dimensional reports"),
            tr("进阶财务数据管理", "Advanced finance"), tr("优先技术支持", "Priority support"), tr("更多可选功能模块", "More optional modules"))
        Tier.ENTERPRISE -> listOf(tr("包含 Professional 全部功能", "Everything in Professional"), tr("多分行 / 多企业单位管理", "Multi-branch / multi-entity"),
            tr("定制功能模块", "Custom modules"), tr("系统 API 整合", "API integration"), tr("专属技术支持", "Dedicated support"),
            tr("特殊业务流程配置", "Custom workflows"), tr("可根据需求制定资源及部署方案", "Tailored resources & deployment"))
    }
    fun featureName(f: Feature) = when (f) {
        Feature.EXCEL_EXPORT -> tr("Excel 导出", "Excel export")
        Feature.ADVANCED_REPORTS -> tr("进阶数据分析报表", "Advanced analytics")
        Feature.MAINTENANCE -> tr("车辆维修及保养管理", "Maintenance management")
        Feature.FINANCE_LEDGER -> tr("费用报销及成本管理", "Expenses & cost management")
        Feature.DRIVER_SCHEDULE -> tr("司机排班及工作状态", "Driver shifts & duty status")
        Feature.DEPARTMENTS -> tr("多部门及团队管理", "Departments & teams")
        Feature.ADVANCED_PERMISSIONS -> tr("进阶角色与权限", "Advanced permissions")
        Feature.ADVANCED_FINANCE -> tr("进阶财务及对账管理", "Advanced finance & reconciliation")
        Feature.MULTI_REPORTS -> tr("多维度营运报表", "Multi-dimensional reports")
        Feature.PRIORITY_SUPPORT -> tr("优先技术支持", "Priority support")
        Feature.BRANCHES -> tr("多分行管理", "Multi-branch management")
        Feature.API -> tr("系统 API 整合", "API integration")
    }
    fun requestStatus(s: RequestStatus) = when (s) {
        RequestStatus.PENDING -> tr("待处理", "Pending")
        RequestStatus.APPROVED -> tr("已开通", "Activated")
        RequestStatus.REJECTED -> tr("已退回", "Returned")
        RequestStatus.CANCELLED -> tr("已撤回", "Withdrawn")
    }

    // ---------- 平台：套餐设置 ----------
    val planSettings = tr("套餐设置", "Plan settings")
    val pendingPlanRequests = tr("套餐申请", "Plan requests")
    val noPlanRequests = tr("暂无待处理的套餐申请", "No pending plan requests")
    val extendMonths = tr("同时续期（月）", "Also extend (months)")
    val customFee = tr("定制月费（企业版，可空）", "Custom monthly fee (Enterprise, optional)")
    val applyPlan = tr("确认收款并开通", "Confirm payment & activate")
    val saveWithoutExtend = tr("只改套餐（不续期）", "Change plan only (no extension)")
    val rejectRequest = tr("退回申请", "Return request")
    val rejectReason = tr("退回原因", "Reason")
    val loadFromRequest = tr("按此申请填写", "Fill from this request")

    // ---------- 定位 ----------
    val locationTitle = tr("司机定位", "Driver locations")
    val locationHint = tr(
        "只显示上班中的司机位置（司机端打开时每 30 秒上报一次），下班后位置自动清除。",
        "Only drivers on duty are shown (the driver app reports every 30 seconds while open); locations are cleared when they go off duty.",
    )
    val onDuty = tr("上班中", "On duty")
    val onTrip = tr("行程中", "On a trip")
    val offDuty = tr("下班", "Off duty")
    val noLocation = tr("暂无位置", "No location yet")
    val openInMaps = tr("在地图中查看", "Open in Maps")
    val lastSeen = tr("最后上报", "Last update")
    val noDrivers = tr("暂无司机", "No drivers")
    fun minutesAgo(m: Long) = when {
        m < 1 -> tr("刚刚", "just now")
        m < 60 -> tr("$m 分钟前", "$m min ago")
        else -> tr("${m / 60} 小时前", "${m / 60} h ago")
    }
    val mapPending = tr("本设备暂时无法显示地图，可点“在地图中查看”。", "The map isn't available on this device; use \"Open in Maps\".")
    val mapUnavailable = tr("地图暂时无法加载", "Map unavailable right now")
    val showMap = tr("显示地图", "Show map")
    val hideMap = tr("收起地图", "Hide map")

    // ---------- 司机：上下班与位置 ----------
    val goOnDuty = tr("上班", "Go on duty")
    val goOffDuty = tr("下班", "Go off duty")
    val dutyHint = tr("上班后公司可看到你的位置；下班后位置立即清除。", "While on duty your company can see your location; it is cleared when you go off duty.")
    val locationDenied = tr("未授权定位，公司将看不到你的位置。请在系统设置中允许定位。", "Location permission denied, so your company cannot see your location. Allow it in system settings.")
    val locationSharing = tr("位置共享中", "Sharing location")

    // ---------- 司机：财务 ----------
    val financeTitle = tr("我的行程收入", "My trip earnings")
    val financeHint = tr(
        "按公司录入的订单金额统计，仅供对账参考；工资与结算以公司为准。途脉不代收任何车费。",
        "Based on order amounts recorded by your company, for reference only; pay and settlement are decided by your company. Transit Pulse does not collect fares.",
    )
    val periodToday = tr("今天", "Today")
    val periodWeek = tr("本周", "This week")
    val periodMonth = tr("本月", "This month")
    val tripsDone = tr("完成行程", "Trips completed")
    val tripAmount = tr("行程金额", "Trip amount")
    val tripExpenses = tr("行程费用（过路 / 油 / 停车）", "Trip expenses (toll / fuel / parking)")
    val tripDetails = tr("行程明细", "Trip details")
    val historyOrders = tr("历史订单", "History")
    val cancelledShort = tr("已取消", "Cancelled")
    val noTrips = tr("这段时间没有完成的行程", "No completed trips in this period")

    // ---------- 我 ----------
    val account = tr("账号", "Account")
    val company = tr("企业", "Company")
    val companyCenter = tr("企业管理", "Company management")
    val fleetCenter = tr("车队管理", "Fleet management")
    val settingsAndHelp = tr("设置与帮助", "Settings & help")

    companion object {
        private val zh = WorkspaceStrings(AppLanguage.ZH)
        private val en = WorkspaceStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) zh else en
    }
}

val Strings.workspace: WorkspaceStrings get() = WorkspaceStrings.of(language)
