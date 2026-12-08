package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.CompanyStatus
import com.transitpulse.core.model.DriverDocument
import com.transitpulse.core.model.EmploymentStatus
import com.transitpulse.core.model.ExpiryLevel
import com.transitpulse.core.model.FleetStatus
import com.transitpulse.core.model.PaymentStatus
import com.transitpulse.core.model.ServiceType
import com.transitpulse.core.model.VehicleDocument

/**
 * 车队管理（订单台账、调度、车队、人事、行程、报表、入驻）的界面文案。
 * 中英文写在同一处，避免漏翻；通过 `strings.fleet` 取用。
 */
class FleetStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    // ---------- 定位与免责声明 ----------
    val positioning = tr("旅游运输·车队数字化 SaaS 管理工具", "A Digital SaaS Management Tool for Fleet & Transport")
    val disclaimer = tr(
        "途脉 Transit Pulse 为纯软件技术工具。本平台不提供客运服务、不参与派单履约、不代收车费。所有运输资质、派单决策、定价收款、安全责任及跨境合规，均由使用本软件的运输企业独立承担。",
        "Transit Pulse is a software tool only. The platform does not provide passenger transport, does not dispatch or fulfil trips, and does not collect fares. Licensing, dispatch decisions, pricing and collection, safety and cross-border compliance are solely the responsibility of the transport company using the software.",
    )

    // ---------- 入驻 ----------
    val companySignUp = tr("运输公司入驻注册", "Register your transport company")
    val companySignUpHint = tr("提交公司资料后由平台审核，通过后可免费试用。", "The platform reviews your details. Once approved you can start a free trial.")
    val applicantName = tr("联系人姓名", "Contact person")
    val companyShortCode = tr("公司简称（2–8 位字母或数字，用于订单号，可留空）", "Short code (2–8 letters/digits, used in booking numbers, optional)")
    val businessRegNo = tr("公司注册号（如 SSM）", "Business registration no. (e.g. SSM)")
    val transportLicense = tr("运输执照号（如有）", "Transport licence no. (if any)")
    val address = tr("公司地址", "Company address")
    val companyNameRequired = tr("请至少填写一个公司名称", "Please enter the company name")
    fun companyStatus(s: CompanyStatus) = when (s) {
        CompanyStatus.PENDING -> tr("审核中", "Under review")
        CompanyStatus.ACTIVE -> tr("已开通", "Active")
        CompanyStatus.REJECTED -> tr("已退回", "Returned")
    }
    val pendingTitle = tr("入驻申请审核中", "Application under review")
    val pendingBody = tr("平台会尽快审核你的公司资料，审核通过后即可开始试用。可以先检查或修改资料。",
        "We will review your company details shortly. You can start your trial once approved. You may check or edit your details meanwhile.")
    val rejectedTitle = tr("入驻申请被退回", "Application returned")
    fun rejectReason(reason: String) = tr("原因：$reason", "Reason: $reason")
    val resubmit = tr("修改后重新提交", "Update and resubmit")
    val saveApplication = tr("保存资料", "Save details")
    val applications = tr("待审核的入驻申请", "Pending applications")
    val noApplications = tr("暂无待审核申请", "No pending applications")
    fun applicantInfo(regNo: String?, license: String?, address: String?) = listOfNotNull(
        regNo?.let { tr("注册号 $it", "Reg. $it") },
        license?.let { tr("执照 $it", "Licence $it") },
        address,
    ).joinToString(" · ")
    fun appliedOn(date: String) = tr("申请于 $date", "Applied $date")
    fun approveTrial(days: Int) = tr("通过（试用 $days 天）", "Approve ($days-day trial)")
    val returnApplication = tr("退回", "Return")
    val returnReason = tr("退回原因", "Reason for returning")
    val trialPlan = tr("试用", "Trial")

    // ---------- 标签页 ----------
    val tabBookings = tr("订单台账", "Bookings")
    val tabDrivers = tr("司机人事", "Drivers")
    val tabVehicles = tr("车辆车队", "Fleet")
    val tabReports = tr("营运报表", "Reports")

    // ---------- 订单台账 ----------
    val newBooking = tr("新建订单", "New booking")
    val editBooking = tr("编辑订单", "Edit booking")
    val today = tr("今天", "Today")
    val tomorrow = tr("明天", "Tomorrow")
    val next7Days = tr("未来 7 天", "Next 7 days")
    val last7Days = tr("过去 7 天", "Past 7 days")
    val thisMonth = tr("本月", "This month")
    val lastMonth = tr("上月", "Last month")
    val thisYear = tr("今年", "This year")
    val toDispatch = tr("待派车", "To dispatch")
    fun serviceType(s: ServiceType) = when (s) {
        ServiceType.AIRPORT_PICKUP -> tr("接机", "Airport pickup")
        ServiceType.AIRPORT_DROPOFF -> tr("送机", "Airport drop-off")
        ServiceType.TRANSFER -> tr("点对点接送", "Transfer")
        ServiceType.CHARTER -> tr("包车", "Charter")
        ServiceType.TOUR -> tr("旅游团", "Tour")
        ServiceType.CROSS_BORDER -> tr("跨境", "Cross-border")
    }
    fun payment(s: PaymentStatus) = when (s) {
        PaymentStatus.UNPAID -> tr("未收款", "Unpaid")
        PaymentStatus.PARTIAL -> tr("部分收款", "Partly paid")
        PaymentStatus.PAID -> tr("已收款", "Paid")
    }
    val customerName = tr("客户 / 团名", "Customer / group")
    val customerPhone = tr("客户电话", "Customer phone")
    val pax = tr("人数", "Pax")
    val luggage = tr("行李", "Luggage")
    val flightNo = tr("航班号", "Flight no.")
    val pickupAddress = tr("上车地点", "Pickup")
    val dropoffAddress = tr("目的地", "Destination")
    val date = tr("日期 (YYYY-MM-DD)", "Date (YYYY-MM-DD)")
    val time = tr("时间 (HH:mm)", "Time (HH:mm)")
    val dateInvalid = tr("日期或时间格式不正确", "Invalid date or time")
    val charterHours = tr("包车时长（小时）", "Charter hours")
    val crossBorder = tr("跨境", "Cross-border")
    val agreedPrice = tr("约定价格", "Agreed price")
    val customerNote = tr("客户备注（司机可见）", "Customer note (visible to driver)")
    val internalNote = tr("内部备注", "Internal note")
    val cancel = tr("取消", "Cancel")
    val cancelBooking = tr("取消订单", "Cancel booking")
    val cancelReason = tr("取消原因", "Cancellation reason")
    val noBookings = tr("这段时间没有订单", "No bookings in this period")
    val noTime = tr("未定时间", "No time set")
    fun paxLine(pax: Int?, luggage: Int?, flight: String?, hours: Double?) = listOfNotNull(
        pax?.let { tr("$it 人", "$it pax") },
        luggage?.let { tr("$it 件行李", "$it bags") },
        flight?.let { tr("航班 $it", "Flight $it") },
        hours?.let { tr("包车 ${trimNumber(it)} 小时", "${trimNumber(it)} h charter") },
    ).joinToString(" · ")
    fun customerLine(name: String?, phone: String?) = listOfNotNull(name, phone).joinToString("　")
    fun assignedTo(driver: String?, plate: String?) = tr("司机：${driver ?: "-"}　车辆：${plate ?: "-"}", "Driver: ${driver ?: "-"}  Vehicle: ${plate ?: "-"}")
    fun sourceApp() = tr("乘客 App 下单", "Booked in passenger app")
    fun expensesLine(amount: String, km: Int?) = tr("行程费用 $amount", "Trip expenses $amount") + (km?.let { tr("　行驶 $it 公里", "  Driven $it km") } ?: "")

    // ---------- 派车 ----------
    val dispatch = tr("派车", "Dispatch")
    val reassign = tr("改派", "Reassign")
    val unassign = tr("撤回指派", "Unassign")
    val chooseDriver = tr("选择司机", "Choose driver")
    val chooseVehicle = tr("选择车辆", "Choose vehicle")
    val confirmDispatch = tr("确认派车", "Confirm")
    val noDispatchableDrivers = tr("没有可派的司机（需已审核、在职）", "No available drivers (approved and active)")
    val noActiveVehicles = tr("没有可用车辆，请先在“车辆车队”添加", "No available vehicles. Add one under Fleet first.")
    fun busyWarning(orderNo: String, time: String) = tr("注意：该司机同一天已有任务 $orderNo（$time）", "Note: this driver already has $orderNo on the same day ($time)")
    fun vehicleWarning(orderNo: String) = tr("注意：该车辆同一天已派给 $orderNo", "Note: this vehicle is already on $orderNo that day")
    val defaultDriverTag = tr("常用", "Default")
    val advanceForDriver = tr("代司机更新状态", "Update status for driver")

    // ---------- 收款 ----------
    val recordPayment = tr("收款记录", "Payment")
    val paidAmount = tr("已收金额", "Amount received")
    val paymentMethod = tr("收款方式（现金 / 转账 / 刷卡…）", "Method (cash / transfer / card…)")
    val paymentNote = tr("收款备注", "Payment note")
    val paymentHint = tr("仅记录贵公司自行收取的款项，途脉不经手任何资金。", "Records only what your company collected. Transit Pulse never handles funds.")

    // ---------- 行程台账 ----------
    val tripRecord = tr("行程记录", "Trip record")
    val odometerStart = tr("出发里程（公里）", "Odometer start (km)")
    val odometerEnd = tr("结束里程（公里）", "Odometer end (km)")
    val tollFee = tr("过路费", "Tolls")
    val fuelFee = tr("油费", "Fuel")
    val parkingFee = tr("停车费", "Parking")
    val otherFee = tr("其他费用", "Other")
    val tripNote = tr("行程备注", "Trip note")
    val odometerInvalid = tr("结束里程不能小于出发里程", "End odometer cannot be less than start")
    fun actualTimes(start: String?, end: String?) = tr("实际开始 ${start ?: "-"}　实际结束 ${end ?: "-"}", "Started ${start ?: "-"}  Ended ${end ?: "-"}")

    // ---------- 司机人事 ----------
    fun employment(s: EmploymentStatus) = when (s) {
        EmploymentStatus.ACTIVE -> tr("在职", "Active")
        EmploymentStatus.ON_LEAVE -> tr("休假", "On leave")
        EmploymentStatus.SUSPENDED -> tr("停职", "Suspended")
        EmploymentStatus.RESIGNED -> tr("离职", "Resigned")
    }
    // 司机卡片 / 档案
    val driverProfile = tr("司机档案", "Driver profile")
    fun attendance(done: Int, scheduled: Int) = tr("本月出勤 $done/$scheduled 天", "Attendance $done/$scheduled days")
    fun completedJobs(n: Int) = tr("完成任务 $n", "Completed $n")
    fun misconduct(n: Int) = tr("履约失当 $n", "Service issues $n")
    val misconductHint = tr("本月统计。履约失当 = 开始时间比预约晚 15 分钟以上，或预约时间已过 1 小时仍未开始的订单。",
        "This month. Service issues = trips started over 15 min late, or assigned trips not started 1 hour after the booked time.")
    val idCard = tr("身份证号码", "IC no.")
    val passportNo = tr("护照号码", "Passport no.")
    val passportExpiry = tr("护照到期日", "Passport expiry")
    val licenseType = tr("驾照类型", "Licence type")
    val emergencyPhone = tr("紧急联系人号码", "Emergency contact no.")
    val emergencyRelation = tr("紧急联系人关系", "Relationship")
    val department = tr("部门", "Department")
    val branch = tr("分行", "Branch")
    val employmentState = tr("在职状态", "Employment")
    val readOnlyDriverHint = tr("驾照、证件与紧急联系人由司机本人在司机端填写（证件来自 KYC 认证），后台只能查看。",
        "Licence, ID and emergency contact are entered by the driver in the driver app (ID from KYC); the back office can only view them.")
    val deactivate = tr("停用", "Deactivate")
    val reactivate = tr("恢复启用", "Reactivate")
    val notFilled = tr("未填写", "Not provided")
    // 司机端：我的驾照与紧急联系人
    val myDriverDetails = tr("驾照与紧急联系人", "Licence & emergency contact")
    val myDriverDetailsHint = tr("公司后台只能查看，不能修改；请如实填写。", "Your company can view but not change these. Please fill them in accurately.")
    val emergencyPhoneHint = tr("含国家区号，如 +60123456789", "With country code, e.g. +60123456789")
    // 车辆卡片 / 档案
    val vehicleProfile = tr("车辆档案", "Vehicle profile")
    val currentDriver = tr("当前司机", "Current driver")
    val nextServiceKm = tr("下次保养公里数", "Next service (km)")
    val currentKm = tr("当前公里数", "Current odometer (km)")
    fun kmText(n: Int) = "${n.toString().reversed().chunked(3).joinToString(",").reversed()} km"
    fun kmLeft(n: Int) = if (n >= 0) tr("距保养 ${kmText(n)}", "${kmText(n)} to service") else tr("保养已超 ${kmText(-n)}", "Service overdue by ${kmText(-n)}")
    val statusLabel = tr("状态", "Status")
    val seatsLabel = tr("座位数", "Seats")
    val vehicleClassLabel = tr("车型", "Class")
    val colorLabel = tr("颜色", "Colour")
    val certifiedFieldsHint = tr("车牌、品牌、型号、颜色、路税与保险到期日跟随车辆认证，只能由老板重新认证修改。",
        "Plate, make, model, colour, road tax and insurance follow the vehicle verification; only the owner can change them by re-verifying.")
    val reverify = tr("重新认证", "Re-verify")
    val addVehicleOwnerOnly = tr("新增车辆需要通过车辆认证，只有企业老板可以操作。", "New vehicles are added through vehicle verification, which only the company owner can do.")
    val maintenanceRecords = tr("保养记录", "Maintenance records")
    // 定位
    val todayRoute = tr("今日路线", "Today's route")
    fun routePoints(n: Int) = tr("今日轨迹 $n 个点", "$n points today")
    val noRoute = tr("今天还没有行驶轨迹", "No route recorded today")
    val hideRoute = tr("收起路线", "Hide route")
    val editHr = tr("人事档案", "HR record")
    val employeeNo = tr("工号", "Employee no.")
    val idNumber = tr("身份证 / 护照号", "IC / passport no.")
    val licenseNumber = tr("驾照号码", "Licence no.")
    val licenseClass = tr("驾照类别", "Licence class")
    val licenseExpiry = tr("驾照到期日", "Licence expiry")
    val psvExpiry = tr("职业驾照（PSV 等）到期日", "Vocational licence (PSV etc.) expiry")
    val joinedOn = tr("入职日期", "Joined on")
    val emergencyContact = tr("紧急联系人", "Emergency contact")
    val hrNote = tr("人事备注", "HR note")
    val dateHint = tr("YYYY-MM-DD", "YYYY-MM-DD")
    fun driverDoc(d: DriverDocument) = when (d) {
        DriverDocument.LICENSE -> tr("驾照", "Licence")
        DriverDocument.PSV -> tr("职业驾照", "Vocational licence")
    }
    fun upcomingJobs(n: Int) = tr("未来 7 天任务 $n 个", "$n jobs in next 7 days")
    val schedule = tr("排班", "Schedule")
    val inviteDriversHint = tr("司机在司机端注册时填写邀请码即可加入本公司，审核通过后才能派车。",
        "Drivers join by entering this invite code in the driver app. Approve them before dispatching.")

    // ---------- 车辆车队 ----------
    val newVehicle = tr("添加车辆", "Add vehicle")
    val searchVehicles = tr("搜索车牌、品牌、车款、司机", "Search plate, make, model, driver")
    val searchDrivers = tr("搜索姓名、工号、电话、驾照、车牌", "Search name, staff no., phone, licence, plate")
    val editVehicle = tr("编辑车辆", "Edit vehicle")
    fun fleetStatus(s: FleetStatus) = when (s) {
        FleetStatus.ACTIVE -> tr("可用", "Available")
        FleetStatus.MAINTENANCE -> tr("维修中", "In maintenance")
        FleetStatus.RETIRED -> tr("停用", "Retired")
    }
    fun vehicleDoc(d: VehicleDocument) = when (d) {
        VehicleDocument.ROAD_TAX -> tr("路税", "Road tax")
        VehicleDocument.INSURANCE -> tr("保险", "Insurance")
        VehicleDocument.PERMIT -> tr("营运准证", "Permit")
        VehicleDocument.INSPECTION -> tr("验车", "Inspection")
    }
    fun expiryChip(doc: String, level: ExpiryLevel, date: String) = when (level) {
        ExpiryLevel.EXPIRED -> tr("$doc 已过期 $date", "$doc expired $date")
        ExpiryLevel.SOON -> tr("$doc 将于 $date 到期", "$doc expires $date")
        ExpiryLevel.OK -> tr("$doc 至 $date", "$doc until $date")
    }
    fun expiryField(doc: String) = tr("$doc 到期日", "$doc expiry")
    val plateNumber = tr("车牌", "Plate no.")
    val brand = tr("品牌", "Make")
    val model = tr("型号", "Model")
    val color = tr("颜色", "Colour")
    val seats = tr("座位数", "Seats")
    val year = tr("年份", "Year")
    val permitNo = tr("准证号", "Permit no.")
    val odometer = tr("当前里程（公里）", "Odometer (km)")
    val note = tr("备注", "Note")
    val defaultDriver = tr("常用司机", "Default driver")
    val none = tr("无", "None")
    fun vehicleSummary(seats: Int?, year: Int?, km: Int?) = listOfNotNull(
        seats?.let { tr("$it 座", "$it seats") }, year?.toString(), km?.let { tr("$it 公里", "$it km") },
    ).joinToString(" · ")
    val maintenance = tr("保养记录", "Maintenance")
    val addMaintenance = tr("添加保养 / 维修", "Add service record")
    val serviceDate = tr("日期", "Date")
    val maintenanceKind = tr("项目（保养 / 维修 / 换胎…）", "Type (service / repair / tyres…)")
    val cost = tr("费用", "Cost")
    val vendor = tr("维修厂", "Workshop")
    val nextDue = tr("下次到期日", "Next due")
    val noMaintenance = tr("暂无记录", "No records yet")
    val noVehicles = tr("还没有车辆", "No vehicles yet")
    fun expiringSummary(n: Int) = tr("$n 项证件已过期或 30 天内到期", "$n documents expired or expiring within 30 days")

    // ---------- 营运报表 ----------
    val bookings = tr("订单", "Bookings")
    val completed = tr("完成", "Completed")
    val cancelled = tr("取消", "Cancelled")
    val revenue = tr("营收", "Revenue")
    val collected = tr("已收", "Collected")
    val outstanding = tr("未收", "Outstanding")
    val expenses = tr("费用", "Expenses")
    val distance = tr("里程", "Distance")
    val byDriver = tr("按司机", "By driver")
    val byVehicle = tr("按车辆", "By vehicle")
    val byService = tr("按服务类型", "By service type")
    val reportHint = tr("按用车时间统计；营收为已完成订单金额，金额按币种分开。", "Based on service date. Revenue counts completed bookings; amounts are split by currency.")
    val noReport = tr("这段时间没有数据", "No data for this period")

    // ---------- 司机端 ----------
    val myJobs = tr("我的任务", "My jobs")
    val noJobs = tr("暂时没有指派给你的任务", "No jobs assigned to you yet")
    val recentDone = tr("最近完成", "Recently completed")
    val callCustomer = tr("客户电话", "Customer")
    fun vehicleLine(plate: String) = tr("车辆 $plate", "Vehicle $plate")
    val currentTask = tr("当前任务", "Current job")
    val customerWhatsapp = tr("WhatsApp 号码", "WhatsApp number")
    val customerWechat = tr("微信号", "WeChat ID")
    val whatsappInvalid = tr("WhatsApp 号码格式不正确（8–15 位数字，可带 +）", "Invalid WhatsApp number (8–15 digits, + allowed)")
    val wechatInvalid = tr("微信号格式不正确（5–40 位字母、数字、_ 或 -）", "Invalid WeChat ID (5–40 letters, digits, _ or -)")
    val openWhatsapp = tr("打开 WhatsApp", "Open WhatsApp")
    val copy = tr("复制", "Copy")
    val copied = tr("已复制", "Copied")
    val openWechat = tr("打开微信", "Open WeChat")
    val wechatCopiedHint = tr("微信号已复制，在微信里搜索添加", "WeChat ID copied. Search it in WeChat")
    val pickupLabel = tr("上车地址", "Pickup")
    val dropoffLabel = tr("目的地", "Destination")
    val notBoarded = tr("未上车", "Not boarded")
    val onTrip = tr("任务中", "On trip")
    val alighted = tr("已下车", "Dropped off")
    val slideToStart = tr("右滑：乘客已上车", "Slide right: passenger on board")
    val slideToFinish = tr("右滑：乘客已下车", "Slide right: passenger dropped off")
    val driverWaitHint = tr("任务由公司调度派给你，有新任务会显示在这里。", "Jobs are assigned by your company's dispatcher and appear here.")

    companion object {
        private val ZH = FleetStrings(AppLanguage.ZH)
        private val EN = FleetStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) ZH else EN

        private fun trimNumber(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
    }
}

/** 车队管理文案。 */
val Strings.fleet: FleetStrings get() = FleetStrings.of(language)
