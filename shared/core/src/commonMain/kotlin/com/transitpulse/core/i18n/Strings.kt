package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.DriverOnlineStatus
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.SubscriptionState
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.model.VehicleClass

/** 三端界面文案（中文 / 英文）。新增文案时两种语言都要补上，编译器会检查。 */
interface Strings {
    val language: AppLanguage

    // ---------- 通用 ----------
    val appName: String
    val signOut: String
    val settings: String
    val close: String
    val refresh: String
    val loading: String
    val all: String
    val languageLabel: String
    val displayCurrency: String
    val displayCurrencyHint: String
    val orderCurrencyOnly: String
    val notConfiguredTitle: String
    val notConfiguredMessage: String

    // ---------- 登录注册 ----------
    val fullName: String
    val email: String
    val password: String
    val phone: String
    val countryCode: String
    val signIn: String
    val signUp: String
    val toSignIn: String
    val toSignUp: String
    val phoneInvalid: String
    val passwordRule: String

    // ---------- 更新 ----------
    fun updateTitle(version: String): String
    fun updateBody(size: String?): String
    val updateNow: String
    val updateLater: String

    // ---------- 订单 ----------
    fun status(s: OrderStatus): String
    fun vehicleClass(c: VehicleClass): String
    fun pickupLine(address: String): String
    fun dropoffLine(address: String): String
    fun distance(km: Double): String

    // ---------- 乘客 ----------
    val passengerTagline: String
    fun greeting(name: String?): String
    fun passengerHint(s: OrderStatus): String
    val cancelOrder: String
    val passengerCancelReason: String
    val city: String
    val pickup: String
    val dropoff: String
    val vehicleType: String
    val noteHint: String
    val callNow: String
    val history: String

    // ---------- 司机 ----------
    val driverTitle: String
    val driverTagline: String
    val driverDefaultName: String
    val onDuty: String
    val offDuty: String
    val awaitingVerification: String
    fun myVehicles(list: String): String
    fun passengerNote(note: String): String
    fun driverNextStep(next: OrderStatus): String
    fun pendingOrders(count: Int): String
    val noPendingOrders: String
    val acceptNow: String
    fun verification(s: DriverVerificationStatus): String
    val registerVehicle: String
    val plateNumber: String
    val brandHint: String
    val modelHint: String
    val colorOptional: String
    val submit: String
    val noMatchingVehicle: String
    fun passengerCancelled(orderNo: String): String
    fun operatingCity(name: String?): String

    // ---------- 后台 ----------
    val adminTitle: String
    val adminTagline: String
    val adminDefaultName: String
    val tabOrders: String
    val tabDrivers: String
    val adminCancel: String
    val adminCancelReason: String
    val noOrders: String
    val noDrivers: String
    val unnamed: String
    fun driverContact(phone: String?, license: String?): String
    fun driverState(v: DriverVerificationStatus, online: DriverOnlineStatus): String
    fun adminVerification(s: DriverVerificationStatus): String
    val approve: String
    val reject: String
    val suspend: String
    val restore: String
    val unassignedCity: String

    // ---------- 多公司（承运方） ----------
    fun carrier(name: String): String
    val operator: String
    val noOperatorInCity: String
    fun operatorInfo(license: String?, phone: String?): String
    val platformDisclaimer: String
    fun estimate(amount: String): String
    val joinCompanyTitle: String
    val joinCompanyHint: String
    val joinCode: String
    val join: String
    fun myCompany(name: String): String
    val changeCompany: String
    val changeCompanyHint: String
    val companyPaused: String
    val tabCompanies: String
    val tabFares: String
    val platformAdmin: String
    fun subscriptionState(s: SubscriptionState): String
    fun subscriptionUntil(date: String): String
    fun companyBanner(s: SubscriptionState, date: String): String
    fun joinCodeLabel(code: String): String
    val newCompany: String
    val companyCode: String
    val nameZh: String
    val nameEn: String
    val licenseNo: String
    val contactPhone: String
    val contactEmail: String
    val initialTerm: String
    val oneMonth: String
    val oneYear: String
    val create: String
    val extendMonth: String
    val extendYear: String
    val suspendCompany: String
    val resumeCompany: String
    val companyAdmins: String
    val noAdmins: String
    val adminEmailHint: String
    val makeAdmin: String
    val remove: String
    val noCompanies: String
    val notOffered: String
    val baseFare: String
    val perKm: String
    val perMinute: String
    val minimumFare: String
    val save: String
    val edit: String
    val disable: String
    val enable: String
    val faresHint: String

    // ---------- 错误 ----------
    fun wrongRole(role: UserRole): String
    val invalidCredentials: String
    val alreadyRegistered: String
    val emailNotConfirmed: String
    val genericError: String
    /** 数据库函数抛出的中文提示，在英文界面下翻译。 */
    fun serverMessage(zh: String): String
}

fun stringsFor(lang: AppLanguage): Strings = if (lang == AppLanguage.ZH) ZhStrings else EnStrings

object ZhStrings : Strings {
    override val language = AppLanguage.ZH
    override val appName = "途脉"
    override val signOut = "退出"
    override val settings = "设置"
    override val close = "关闭"
    override val refresh = "刷新"
    override val loading = "加载中…"
    override val all = "全部"
    override val languageLabel = "语言"
    override val displayCurrency = "参考币种"
    override val displayCurrencyHint = "订单按所在城市币种收费，参考币种仅用于显示换算金额。"
    override val orderCurrencyOnly = "不换算"
    override val notConfiguredTitle = "尚未配置 Supabase"
    override val notConfiguredMessage = "请复制 local.properties.example 为 local.properties，填写 supabase.url 与 supabase.anonKey 后重新构建。"

    override val fullName = "姓名"
    override val email = "邮箱"
    override val password = "密码"
    override val phone = "手机号"
    override val countryCode = "区号"
    override val signIn = "登录"
    override val signUp = "注册"
    override val toSignIn = "已有账号？去登录"
    override val toSignUp = "没有账号？立即注册"
    override val phoneInvalid = "手机号格式不正确"
    override val passwordRule = "密码至少 6 位"

    override fun updateTitle(version: String) = "发现新版本 $version"
    override fun updateBody(size: String?) = buildString {
        append("建议更新到最新版本以获得最新功能和修复。")
        size?.let { append("\n安装包大小：$it") }
        append("\n\n下载完成后点击安装包即可覆盖安装，无需卸载旧版。")
    }
    override val updateNow = "立即更新"
    override val updateLater = "稍后"

    override fun status(s: OrderStatus) = when (s) {
        OrderStatus.PENDING -> "待接单"
        OrderStatus.ASSIGNED -> "已接单"
        OrderStatus.DRIVER_ARRIVING -> "司机前往中"
        OrderStatus.DRIVER_ARRIVED -> "司机已到达"
        OrderStatus.IN_PROGRESS -> "行程中"
        OrderStatus.COMPLETED -> "已完成"
        OrderStatus.CANCELLED -> "已取消"
    }
    override fun vehicleClass(c: VehicleClass) = when (c) {
        VehicleClass.COMFORT -> "舒适型"
        VehicleClass.PREMIUM -> "商务型"
        VehicleClass.LUXURY -> "豪华型"
        VehicleClass.BUSINESS_VAN -> "商务 MPV"
    }
    override fun pickupLine(address: String) = "起：$address"
    override fun dropoffLine(address: String) = "终：$address"
    override fun distance(km: Double) = "约 ${(km * 10).toLong() / 10.0} 公里"

    override val passengerTagline = "每一程，从容抵达"
    override fun greeting(name: String?) = "您好，${name ?: "尊贵的客人"}"
    override fun passengerHint(s: OrderStatus) = when (s) {
        OrderStatus.PENDING -> "正在为您匹配专属司机…"
        OrderStatus.ASSIGNED -> "司机已接单，即将出发"
        OrderStatus.DRIVER_ARRIVING -> "司机正在赶来"
        OrderStatus.DRIVER_ARRIVED -> "司机已到达上车点，请尽快上车"
        OrderStatus.IN_PROGRESS -> "行程进行中，祝您旅途愉快"
        else -> ""
    }
    override val cancelOrder = "取消订单"
    override val passengerCancelReason = "乘客取消"
    override val city = "城市"
    override val pickup = "上车地点"
    override val dropoff = "目的地"
    override val vehicleType = "车型"
    override val noteHint = "备注（选填，如航班号、举牌接机）"
    override val callNow = "立即用车"
    override val history = "历史行程"

    override val driverTitle = "途脉 · 司机"
    override val driverTagline = "专业 · 守时 · 用心服务"
    override val driverDefaultName = "司机"
    override val onDuty = "接单中"
    override val offDuty = "已下线"
    override val awaitingVerification = "所属公司审核通过后，调度派给你的任务会显示在这里。"
    override fun myVehicles(list: String) = "我的车辆：$list"
    override fun passengerNote(note: String) = "乘客备注：$note"
    override fun driverNextStep(next: OrderStatus) = when (next) {
        OrderStatus.DRIVER_ARRIVING -> "出发去接乘客"
        OrderStatus.DRIVER_ARRIVED -> "已到达上车点"
        OrderStatus.IN_PROGRESS -> "乘客已上车，开始行程"
        OrderStatus.COMPLETED -> "到达目的地，结束行程"
        else -> status(next)
    }
    override fun pendingOrders(count: Int) = "待接订单（$count）"
    override val noPendingOrders = "暂无匹配订单，系统每 10 秒自动刷新"
    override val acceptNow = "立即接单"
    override fun verification(s: DriverVerificationStatus) = when (s) {
        DriverVerificationStatus.PENDING -> "审核中"
        DriverVerificationStatus.APPROVED -> "已认证"
        DriverVerificationStatus.REJECTED -> "未通过"
        DriverVerificationStatus.SUSPENDED -> "已停用"
    }
    override val registerVehicle = "登记车辆"
    override val plateNumber = "车牌号"
    override val brandHint = "品牌（如 Mercedes-Benz）"
    override val modelHint = "型号（如 E 300）"
    override val colorOptional = "颜色（选填）"
    override val submit = "提交"
    override val noMatchingVehicle = "没有与该订单车型匹配的可用车辆"
    override fun passengerCancelled(orderNo: String) = "乘客已取消订单 $orderNo"
    override fun operatingCity(name: String?) = "运营城市：${name ?: "未分配"}"

    override val adminTitle = "途脉 · 车队管理"
    override val adminTagline = "旅游运输·车队数字化 SaaS 管理工具"
    override val adminDefaultName = "管理员"
    override val tabOrders = "订单监控"
    override val tabDrivers = "司机审核"
    override val adminCancel = "客服取消"
    override val adminCancelReason = "平台客服取消"
    override val noOrders = "暂无订单"
    override val noDrivers = "暂无司机"
    override val unnamed = "未填写姓名"
    override fun driverContact(phone: String?, license: String?) = "电话：${phone ?: "-"}　驾驶证：${license ?: "-"}"
    override fun driverState(v: DriverVerificationStatus, online: DriverOnlineStatus) =
        "状态：${adminVerification(v)}　在线：${when (online) { DriverOnlineStatus.OFFLINE -> "离线"; DriverOnlineStatus.ONLINE -> "在线"; DriverOnlineStatus.BUSY -> "服务中" }}"
    override fun adminVerification(s: DriverVerificationStatus) = when (s) {
        DriverVerificationStatus.PENDING -> "待审核"
        DriverVerificationStatus.APPROVED -> "已通过"
        DriverVerificationStatus.REJECTED -> "已驳回"
        DriverVerificationStatus.SUSPENDED -> "已停用"
    }
    override val approve = "通过"
    override val reject = "驳回"
    override val suspend = "停用"
    override val restore = "恢复"
    override val unassignedCity = "未分配城市"

    override fun carrier(name: String) = "承运：$name"
    override val operator = "承运公司"
    override val noOperatorInCity = "该城市暂无可用的运营公司"
    override fun operatorInfo(license: String?, phone: String?) =
        listOfNotNull(license?.let { "执照号 $it" }, phone?.let { "客服 $it" }).joinToString("　").ifEmpty { "未提供执照号与客服电话" }
    override val platformDisclaimer = "途脉是技术服务平台，运输服务由所选承运公司提供并承担相应责任。"
    override fun estimate(amount: String) = "预估 $amount"
    override val joinCompanyTitle = "加入运营公司"
    override val joinCompanyHint = "向所属运营公司索取司机邀请码，加入后由该公司审核你的资质。"
    override val joinCode = "邀请码"
    override val join = "加入"
    override fun myCompany(name: String) = "所属公司：$name"
    override val changeCompany = "更换公司"
    override val changeCompanyHint = "更换后需由新公司重新审核。"
    override val companyPaused = "所属公司暂停服务，暂时无法上线接单。"
    override val tabCompanies = "公司"
    override val tabFares = "价格"
    override val platformAdmin = "平台管理员"
    override fun subscriptionState(s: SubscriptionState) = when (s) {
        SubscriptionState.ACTIVE -> "正常"
        SubscriptionState.EXPIRING_SOON -> "即将到期"
        SubscriptionState.GRACE -> "宽限期"
        SubscriptionState.EXPIRED -> "已停服"
        SubscriptionState.SUSPENDED -> "已暂停"
        SubscriptionState.NOT_APPROVED -> "待审核"
    }
    override fun subscriptionUntil(date: String) = "服务期至 $date"
    override fun companyBanner(s: SubscriptionState, date: String) = when (s) {
        SubscriptionState.ACTIVE -> "服务期至 $date"
        SubscriptionState.EXPIRING_SOON -> "服务将于 $date 到期，请联系平台续费"
        SubscriptionState.GRACE -> "服务已于 $date 到期，宽限期内仍可使用，请尽快续费"
        SubscriptionState.EXPIRED -> "服务已停止（$date 到期），暂时不能录单和派车，请联系平台续费"
        SubscriptionState.SUSPENDED -> "服务已被平台暂停，请联系平台"
        SubscriptionState.NOT_APPROVED -> "入驻申请审核中"
    }
    override fun joinCodeLabel(code: String) = "司机邀请码：$code"
    override val newCompany = "新建公司"
    override val companyCode = "简称（2～8 位大写字母或数字，用于订单号）"
    override val nameZh = "中文名称"
    override val nameEn = "英文名称"
    override val licenseNo = "运营执照号（选填，由公司提供）"
    override val contactPhone = "客服电话（选填，乘客可见）"
    override val contactEmail = "联系邮箱（选填）"
    override val initialTerm = "首期"
    override val oneMonth = "1 个月"
    override val oneYear = "1 年"
    override val create = "创建"
    override val extendMonth = "续 1 个月"
    override val extendYear = "续 1 年"
    override val suspendCompany = "暂停服务"
    override val resumeCompany = "恢复服务"
    override val companyAdmins = "公司管理员"
    override val noAdmins = "暂无管理员"
    override val adminEmailHint = "已在 App 注册的账号邮箱"
    override val makeAdmin = "设为管理员"
    override val remove = "移除"
    override val noCompanies = "还没有公司"
    override val notOffered = "未开通"
    override val baseFare = "起步价"
    override val perKm = "每公里"
    override val perMinute = "每分钟"
    override val minimumFare = "最低消费"
    override val save = "保存"
    override val edit = "修改"
    override val disable = "停用"
    override val enable = "开通"
    override val faresHint = "金额以城市币种计，乘客下单时按此估价。"

    override fun wrongRole(role: UserRole) = "该账号不能登录本端（角色：${role.name.lowercase()}）"
    override val invalidCredentials = "邮箱或密码错误"
    override val alreadyRegistered = "该邮箱已注册"
    override val emailNotConfirmed = "请先到邮箱完成验证"
    override val genericError = "操作失败，请稍后重试"
    override fun serverMessage(zh: String) = when {
        "vehicles_company_plate_key" in zh -> "车队里已有这个车牌"
        "orders_odometer_order" in zh -> "结束里程不能小于开始里程"
        else -> zh
    }
}

object EnStrings : Strings {
    override val language = AppLanguage.EN
    override val appName = "Transit Pulse"
    override val signOut = "Sign out"
    override val settings = "Settings"
    override val close = "Close"
    override val refresh = "Refresh"
    override val loading = "Loading…"
    override val all = "All"
    override val languageLabel = "Language"
    override val displayCurrency = "Reference currency"
    override val displayCurrencyHint = "Trips are charged in the local currency of the city. The reference currency only shows a converted amount."
    override val orderCurrencyOnly = "None"
    override val notConfiguredTitle = "Supabase is not configured"
    override val notConfiguredMessage = "Copy local.properties.example to local.properties, fill in supabase.url and supabase.anonKey, then rebuild."

    override val fullName = "Full name"
    override val email = "Email"
    override val password = "Password"
    override val phone = "Mobile number"
    override val countryCode = "Code"
    override val signIn = "Sign in"
    override val signUp = "Sign up"
    override val toSignIn = "Already have an account? Sign in"
    override val toSignUp = "New here? Create an account"
    override val phoneInvalid = "Invalid mobile number"
    override val passwordRule = "At least 6 characters"

    override fun updateTitle(version: String) = "New version $version available"
    override fun updateBody(size: String?) = buildString {
        append("Update to get the latest features and fixes.")
        size?.let { append("\nDownload size: $it") }
        append("\n\nOpen the downloaded file to install over the current version. No need to uninstall.")
    }
    override val updateNow = "Update now"
    override val updateLater = "Later"

    override fun status(s: OrderStatus) = when (s) {
        OrderStatus.PENDING -> "Finding driver"
        OrderStatus.ASSIGNED -> "Accepted"
        OrderStatus.DRIVER_ARRIVING -> "Driver on the way"
        OrderStatus.DRIVER_ARRIVED -> "Driver arrived"
        OrderStatus.IN_PROGRESS -> "On trip"
        OrderStatus.COMPLETED -> "Completed"
        OrderStatus.CANCELLED -> "Cancelled"
    }
    override fun vehicleClass(c: VehicleClass) = when (c) {
        VehicleClass.COMFORT -> "Comfort"
        VehicleClass.PREMIUM -> "Business"
        VehicleClass.LUXURY -> "Luxury"
        VehicleClass.BUSINESS_VAN -> "Business MPV"
    }
    override fun pickupLine(address: String) = "From: $address"
    override fun dropoffLine(address: String) = "To: $address"
    override fun distance(km: Double) = "About ${(km * 10).toLong() / 10.0} km"

    override val passengerTagline = "Every journey, effortlessly"
    override fun greeting(name: String?) = "Hello, ${name ?: "valued guest"}"
    override fun passengerHint(s: OrderStatus) = when (s) {
        OrderStatus.PENDING -> "Finding your chauffeur…"
        OrderStatus.ASSIGNED -> "Your driver has accepted and will set off shortly"
        OrderStatus.DRIVER_ARRIVING -> "Your driver is on the way"
        OrderStatus.DRIVER_ARRIVED -> "Your driver has arrived at the pickup point"
        OrderStatus.IN_PROGRESS -> "Enjoy your ride"
        else -> ""
    }
    override val cancelOrder = "Cancel ride"
    override val passengerCancelReason = "Cancelled by passenger"
    override val city = "City"
    override val pickup = "Pickup"
    override val dropoff = "Destination"
    override val vehicleType = "Vehicle"
    override val noteHint = "Note (optional, e.g. flight number, name sign)"
    override val callNow = "Book now"
    override val history = "Past trips"

    override val driverTitle = "Transit Pulse Driver"
    override val driverTagline = "Professional · Punctual · Personal"
    override val driverDefaultName = "Driver"
    override val onDuty = "On duty"
    override val offDuty = "Off duty"
    override val awaitingVerification = "Once your company approves you, jobs assigned by the dispatcher will appear here."
    override fun myVehicles(list: String) = "My vehicles: $list"
    override fun passengerNote(note: String) = "Passenger note: $note"
    override fun driverNextStep(next: OrderStatus) = when (next) {
        OrderStatus.DRIVER_ARRIVING -> "Head to pickup"
        OrderStatus.DRIVER_ARRIVED -> "Arrived at pickup"
        OrderStatus.IN_PROGRESS -> "Passenger on board, start trip"
        OrderStatus.COMPLETED -> "Arrived, end trip"
        else -> status(next)
    }
    override fun pendingOrders(count: Int) = "Available rides ($count)"
    override val noPendingOrders = "No matching rides yet. Refreshes every 10 seconds."
    override val acceptNow = "Accept"
    override fun verification(s: DriverVerificationStatus) = when (s) {
        DriverVerificationStatus.PENDING -> "Under review"
        DriverVerificationStatus.APPROVED -> "Verified"
        DriverVerificationStatus.REJECTED -> "Rejected"
        DriverVerificationStatus.SUSPENDED -> "Suspended"
    }
    override val registerVehicle = "Register vehicle"
    override val plateNumber = "Plate number"
    override val brandHint = "Make (e.g. Mercedes-Benz)"
    override val modelHint = "Model (e.g. E 300)"
    override val colorOptional = "Colour (optional)"
    override val submit = "Submit"
    override val noMatchingVehicle = "You have no active vehicle of this class"
    override fun passengerCancelled(orderNo: String) = "The passenger cancelled ride $orderNo"
    override fun operatingCity(name: String?) = "City: ${name ?: "not assigned"}"

    override val adminTitle = "Transit Pulse Fleet"
    override val adminTagline = "A Digital SaaS Management Tool for Fleet & Transport"
    override val adminDefaultName = "Admin"
    override val tabOrders = "Rides"
    override val tabDrivers = "Drivers"
    override val adminCancel = "Cancel (support)"
    override val adminCancelReason = "Cancelled by support"
    override val noOrders = "No rides"
    override val noDrivers = "No drivers"
    override val unnamed = "No name"
    override fun driverContact(phone: String?, license: String?) = "Phone: ${phone ?: "-"}   Licence: ${license ?: "-"}"
    override fun driverState(v: DriverVerificationStatus, online: DriverOnlineStatus) =
        "Status: ${adminVerification(v)}   ${when (online) { DriverOnlineStatus.OFFLINE -> "Offline"; DriverOnlineStatus.ONLINE -> "Online"; DriverOnlineStatus.BUSY -> "On trip" }}"
    override fun adminVerification(s: DriverVerificationStatus) = when (s) {
        DriverVerificationStatus.PENDING -> "Pending"
        DriverVerificationStatus.APPROVED -> "Approved"
        DriverVerificationStatus.REJECTED -> "Rejected"
        DriverVerificationStatus.SUSPENDED -> "Suspended"
    }
    override val approve = "Approve"
    override val reject = "Reject"
    override val suspend = "Suspend"
    override val restore = "Restore"
    override val unassignedCity = "No city"

    override fun carrier(name: String) = "Operator: $name"
    override val operator = "Operator"
    override val noOperatorInCity = "No operators available in this city yet"
    override fun operatorInfo(license: String?, phone: String?) =
        listOfNotNull(license?.let { "Licence $it" }, phone?.let { "Hotline $it" }).joinToString("   ").ifEmpty { "No licence number or hotline provided" }
    override val platformDisclaimer = "Transit Pulse is a technology platform. Rides are provided by, and are the responsibility of, the selected operator."
    override fun estimate(amount: String) = "Est. $amount"
    override val joinCompanyTitle = "Join an operator"
    override val joinCompanyHint = "Ask your operator for a driver invite code. After joining, the operator will verify your documents."
    override val joinCode = "Invite code"
    override val join = "Join"
    override fun myCompany(name: String) = "Operator: $name"
    override val changeCompany = "Change operator"
    override val changeCompanyHint = "The new operator will need to verify you again."
    override val companyPaused = "Your operator's service is paused. You cannot go online for now."
    override val tabCompanies = "Operators"
    override val tabFares = "Fares"
    override val platformAdmin = "Platform admin"
    override fun subscriptionState(s: SubscriptionState) = when (s) {
        SubscriptionState.ACTIVE -> "Active"
        SubscriptionState.EXPIRING_SOON -> "Expiring soon"
        SubscriptionState.GRACE -> "Grace period"
        SubscriptionState.EXPIRED -> "Expired"
        SubscriptionState.SUSPENDED -> "Suspended"
        SubscriptionState.NOT_APPROVED -> "Pending review"
    }
    override fun subscriptionUntil(date: String) = "Subscription until $date"
    override fun companyBanner(s: SubscriptionState, date: String) = when (s) {
        SubscriptionState.ACTIVE -> "Subscription until $date"
        SubscriptionState.EXPIRING_SOON -> "Your subscription ends on $date. Please contact the platform to renew."
        SubscriptionState.GRACE -> "Your subscription ended on $date. You can still take rides during the grace period. Please renew soon."
        SubscriptionState.EXPIRED -> "Service stopped (ended $date). You cannot add or dispatch bookings until you renew."
        SubscriptionState.SUSPENDED -> "Your service has been suspended by the platform. Please contact the platform."
        SubscriptionState.NOT_APPROVED -> "Your application is under review"
    }
    override fun joinCodeLabel(code: String) = "Driver invite code: $code"
    override val newCompany = "New operator"
    override val companyCode = "Code (2–8 capital letters or digits, used in order numbers)"
    override val nameZh = "Chinese name"
    override val nameEn = "English name"
    override val licenseNo = "Operating licence no. (optional, provided by the operator)"
    override val contactPhone = "Hotline (optional, shown to passengers)"
    override val contactEmail = "Contact email (optional)"
    override val initialTerm = "Initial term"
    override val oneMonth = "1 month"
    override val oneYear = "1 year"
    override val create = "Create"
    override val extendMonth = "+1 month"
    override val extendYear = "+1 year"
    override val suspendCompany = "Suspend"
    override val resumeCompany = "Resume"
    override val companyAdmins = "Operator admins"
    override val noAdmins = "No admins yet"
    override val adminEmailHint = "Email of an account registered in the app"
    override val makeAdmin = "Make admin"
    override val remove = "Remove"
    override val noCompanies = "No operators yet"
    override val notOffered = "Not offered"
    override val baseFare = "Base fare"
    override val perKm = "Per km"
    override val perMinute = "Per minute"
    override val minimumFare = "Minimum fare"
    override val save = "Save"
    override val edit = "Edit"
    override val disable = "Disable"
    override val enable = "Enable"
    override val faresHint = "Amounts are in the city's currency. Passengers see estimates based on these fares."

    override fun wrongRole(role: UserRole) = "This account cannot sign in here (role: ${role.name.lowercase()})"
    override val invalidCredentials = "Incorrect email or password"
    override val alreadyRegistered = "This email is already registered"
    override val emailNotConfirmed = "Please verify your email first"
    override val genericError = "Something went wrong. Please try again."

    private val server = mapOf(
        "请填写公司名称" to "Please enter the company name",
        "没有可修改的入驻申请" to "There is no application to update",
        "试用天数不正确" to "Invalid trial period",
        "退回申请需填写原因" to "Please give a reason for returning the application",
        "该申请不存在或已处理" to "This application does not exist or was already processed",
        "常用司机必须是本公司司机" to "The default driver must belong to your company",
        "无权修改审核状态、运营城市或人事档案" to "You cannot change verification, city or HR records",
        "仅本公司管理员可操作" to "Only your company's admins can do this",
        "仅本公司管理员可查看" to "Only your company's admins can view this",
        "请填写客户、上车地点、车型和城市" to "Please fill in the customer, pickup, vehicle class and city",
        "订单不存在或无权操作" to "Booking not found or not allowed",
        "订单不存在" to "Booking not found",
        "已取消的订单不能修改" to "Cancelled bookings cannot be edited",
        "已指派的订单不能更换城市" to "Assigned bookings cannot change city",
        "行程已开始或已结束，不能改派" to "The trip has started or ended and cannot be reassigned",
        "司机不可用（需本公司、已审核、在职）" to "Driver not available (must be your approved, active driver)",
        "车辆不可用（需本公司、可用状态）" to "Vehicle not available (must be your active vehicle)",
        "只有已指派、未出发的订单可以撤回" to "Only assigned bookings not yet started can be unassigned",
        "收款状态不正确" to "Invalid payment status",
        "未指派或已取消的订单不能填写行程记录" to "Trip records need an assigned, not-cancelled booking",
        "duplicate key value violates unique constraint \"vehicles_company_plate_key\"" to "This plate number already exists in your fleet",
        "new row for relation \"orders\" violates check constraint \"orders_odometer_order\"" to "End odometer cannot be less than start odometer",
        "无权修改账号角色或所属公司" to "You cannot change account roles or operator",
        "所属公司未开通或已暂停服务" to "Your operator's service is paused",
        "该公司在此城市未开通此车型" to "This operator does not offer this vehicle class in this city",
        "该公司暂停服务" to "This operator's service is paused",
        "只有司机账号可以加入公司" to "Only driver accounts can join an operator",
        "行程进行中不能更换公司" to "You cannot change operator during a trip",
        "邀请码无效" to "Invalid invite code",
        "仅平台管理员可操作" to "Platform administrators only",
        "续费月数不正确" to "Invalid renewal period",
        "公司不存在" to "Operator not found",
        "找不到该邮箱的账号" to "No account with this email. Ask them to sign up in the app first.",
        "司机账号不能设为管理员" to "Driver accounts cannot be made admins",
        "该账号是平台管理员" to "This account is a platform administrator",
        "该账号不是公司管理员" to "This account is not an operator admin",
        "只有乘客账号可以下单" to "Only passenger accounts can book rides",
        "该城市暂未开通服务" to "Service is not available in this city yet",
        "该城市暂未开通此车型" to "This vehicle class is not available in this city",
        "您有进行中的订单" to "You already have an ongoing ride",
        "需审核通过且在线才能接单" to "You must be approved and online to accept rides",
        "车辆不可用" to "Vehicle not available",
        "订单已被接走或车型不匹配" to "This ride was taken or does not match your vehicle",
        "无权修改账号角色" to "You cannot change account roles",
        "无权修改审核状态、评分或运营城市" to "You cannot change verification, rating or city",
        "无权修改审核状态或评分" to "You cannot change verification or rating",
        "行程进行中不能手动切换状态" to "You cannot change status during a trip",
        "资质审核通过后才能上线" to "You can go online after approval",
        "非法的订单状态流转" to "Invalid ride status change",
        "仅管理员可操作" to "Administrators only",
        "司机不存在" to "Driver not found",
        "订单不存在或不属于你" to "Ride not found",
        "订单不存在或无权取消" to "Ride not found or cannot be cancelled",
        "该接口不能设置状态" to "This status cannot be set here",
    )
    override fun serverMessage(zh: String) = server.entries.firstOrNull { zh.startsWith(it.key) }?.value ?: zh
}
