package com.transitpulse.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/** public.profiles：所有账号的基础资料，id 与 auth.users.id 一致。 */
@Serializable
data class Profile(
    val id: String,
    val role: UserRole,
    @SerialName("full_name") val fullName: String? = null,
    val phone: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    /** 微信号（个人资料，可选）。 */
    val wechat: String? = null,
    @SerialName("preferred_language") val preferredLanguage: AppLanguage? = null,
    @SerialName("preferred_currency") val preferredCurrency: Currency? = null,
    /** 界面主题；null = 跟随系统。 */
    @SerialName("preferred_theme") val preferredTheme: ThemePreference? = null,
    /** 所属运营公司：司机、公司管理员有值；乘客、平台管理员为空。 */
    @SerialName("company_id") val companyId: String? = null,
    /** 企业后台角色：老板 / 管理者；只有企业后台账号有值。 */
    @SerialName("company_role") val companyRole: CompanyRole? = null,
    @SerialName("created_at") val createdAt: Instant? = null,
    /** 同步讯息：开启后聊天记录保存在服务器（换设备可看到）；关闭时服务器送达后删除，只存在本机。 */
    @SerialName("sync_messages") val syncMessages: Boolean = false,
    /** 同步数据：开启后通知与个人设置保存在服务器。 */
    @SerialName("sync_data") val syncData: Boolean = false,
    @SerialName("app_settings") val appSettings: kotlinx.serialization.json.JsonObject? = null,
    /** 单设备登录：当前登录会话（为空 = 尚未登记）。 */
    @SerialName("active_session_id") val activeSessionId: String? = null,
    @SerialName("active_device") val activeDevice: String? = null,
) {
    /**
     * 企业老板：可管理订阅与员工（权限以数据库 is_company_owner() 为准，这里只决定界面显示）。
     * company_role 为空只出现在角色迁移上线前的旧数据库，那时的企业管理员都是老板。
     */
    val isCompanyOwner: Boolean get() = role == UserRole.ADMIN && companyId != null && companyRole != CompanyRole.MANAGER
}

/** public.drivers：司机扩展资料，id 与 profiles.id 一致。 */
@Serializable
data class Driver(
    val id: String,
    @SerialName("license_number") val licenseNumber: String? = null,
    @SerialName("verification_status") val verificationStatus: DriverVerificationStatus = DriverVerificationStatus.PENDING,
    @SerialName("online_status") val onlineStatus: DriverOnlineStatus = DriverOnlineStatus.OFFLINE,
    @SerialName("current_lat") val currentLat: Double? = null,
    @SerialName("current_lng") val currentLng: Double? = null,
    val rating: Double? = null,
    /** 运营城市（由后台设置）；为空表示可接所有城市的单。 */
    @SerialName("city_code") val cityCode: String? = null,
    // ---- 人事档案（只有公司管理员能改）----
    @SerialName("employee_no") val employeeNo: String? = null,
    @SerialName("employment_status") val employmentStatus: EmploymentStatus = EmploymentStatus.ACTIVE,
    @SerialName("license_class") val licenseClass: String? = null,
    @SerialName("license_expiry") val licenseExpiry: LocalDate? = null,
    @SerialName("psv_expiry") val psvExpiry: LocalDate? = null,
    @SerialName("id_number") val idNumber: String? = null,
    @SerialName("joined_on") val joinedOn: LocalDate? = null,
    @SerialName("emergency_contact") val emergencyContact: String? = null,
    @SerialName("emergency_phone") val emergencyPhone: String? = null,
    @SerialName("emergency_relation") val emergencyRelation: String? = null,
    @SerialName("hr_note") val hrNote: String? = null,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("branch_id") val branchId: String? = null,
)

/** public.vehicles：公司车队里的车辆；[driverId] 为常用司机（可为空）。 */
@Serializable
data class Vehicle(
    val id: String,
    @SerialName("company_id") val companyId: String? = null,
    @SerialName("driver_id") val driverId: String? = null,
    @SerialName("plate_number") val plateNumber: String,
    val brand: String,
    val model: String,
    val color: String? = null,
    @SerialName("vehicle_class") val vehicleClass: VehicleClass,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("fleet_status") val fleetStatus: FleetStatus = FleetStatus.ACTIVE,
    val seats: Int? = null,
    val year: Int? = null,
    @SerialName("road_tax_expiry") val roadTaxExpiry: LocalDate? = null,
    @SerialName("insurance_expiry") val insuranceExpiry: LocalDate? = null,
    @SerialName("permit_no") val permitNo: String? = null,
    @SerialName("permit_expiry") val permitExpiry: LocalDate? = null,
    @SerialName("inspection_expiry") val inspectionExpiry: LocalDate? = null,
    @SerialName("odometer_km") val odometerKm: Int? = null,
    /** 下次保养公里数。 */
    @SerialName("next_service_km") val nextServiceKm: Int? = null,
    val note: String? = null,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("branch_id") val branchId: String? = null,
) {
    /** 各项证件到期日（用于到期提醒）。 */
    fun documents(): List<Pair<VehicleDocument, LocalDate?>> = listOf(
        VehicleDocument.ROAD_TAX to roadTaxExpiry,
        VehicleDocument.INSURANCE to insuranceExpiry,
        VehicleDocument.PERMIT to permitExpiry,
        VehicleDocument.INSPECTION to inspectionExpiry,
    )
}

@Serializable
data class GeoPoint(val lat: Double, val lng: Double)

/** public.orders：一次用车订单（台账）。乘客 App 下的单有 [passengerId]；公司录入的单只有客户姓名电话。 */
@Serializable
data class Order(
    val id: String,
    @SerialName("order_no") val orderNo: String,
    @SerialName("passenger_id") val passengerId: String? = null,
    @SerialName("driver_id") val driverId: String? = null,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("vehicle_class") val vehicleClass: VehicleClass,
    val status: OrderStatus,
    /** 承运公司（运营方）。 */
    @SerialName("company_id") val companyId: String,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("city_code") val cityCode: String,
    /** 计价币种 = 城市币种（吉隆坡 MYR、新加坡 SGD）。 */
    val currency: Currency,
    @SerialName("estimated_distance_km") val estimatedDistanceKm: Double? = null,
    @SerialName("pickup_address") val pickupAddress: String,
    @SerialName("pickup_lat") val pickupLat: Double? = null,
    @SerialName("pickup_lng") val pickupLng: Double? = null,
    @SerialName("dropoff_address") val dropoffAddress: String = "",
    @SerialName("dropoff_lat") val dropoffLat: Double? = null,
    @SerialName("dropoff_lng") val dropoffLng: Double? = null,
    @SerialName("scheduled_at") val scheduledAt: Instant? = null,
    @SerialName("estimated_fare") val estimatedFare: Double? = null,
    @SerialName("final_fare") val finalFare: Double? = null,
    @SerialName("passenger_note") val passengerNote: String? = null,
    @SerialName("cancel_reason") val cancelReason: String? = null,
    @SerialName("created_at") val createdAt: Instant? = null,
    @SerialName("updated_at") val updatedAt: Instant? = null,
    // ---- 台账 ----
    val source: BookingSource = BookingSource.APP,
    @SerialName("service_type") val serviceType: ServiceType = ServiceType.TRANSFER,
    @SerialName("customer_name") val customerName: String? = null,
    @SerialName("customer_phone") val customerPhone: String? = null,
    /** 客户 WhatsApp 号码（为空时司机端退回用客户电话）。 */
    @SerialName("customer_whatsapp") val customerWhatsapp: String? = null,
    @SerialName("customer_wechat") val customerWechat: String? = null,
    val pax: Int? = null,
    val luggage: Int? = null,
    @SerialName("flight_no") val flightNo: String? = null,
    @SerialName("charter_hours") val charterHours: Double? = null,
    @SerialName("cross_border") val crossBorder: Boolean = false,
    @SerialName("agreed_price") val agreedPrice: Double? = null,
    @SerialName("payment_status") val paymentStatus: PaymentStatus = PaymentStatus.UNPAID,
    @SerialName("paid_amount") val paidAmount: Double? = null,
    @SerialName("payment_method") val paymentMethod: String? = null,
    @SerialName("payment_note") val paymentNote: String? = null,
    @SerialName("internal_note") val internalNote: String? = null,
    // ---- 行程台账 ----
    @SerialName("actual_start_at") val actualStartAt: Instant? = null,
    @SerialName("actual_end_at") val actualEndAt: Instant? = null,
    @SerialName("odometer_start") val odometerStart: Int? = null,
    @SerialName("odometer_end") val odometerEnd: Int? = null,
    @SerialName("toll_fee") val tollFee: Double? = null,
    @SerialName("fuel_fee") val fuelFee: Double? = null,
    @SerialName("parking_fee") val parkingFee: Double? = null,
    @SerialName("other_fee") val otherFee: Double? = null,
    @SerialName("trip_note") val tripNote: String? = null,
) {
    /** 订单金额：完单价 > 约定价 > 预估价。 */
    val amount: Double? get() = finalFare ?: agreedPrice ?: estimatedFare

    /** 行程费用合计。 */
    val expenses: Double get() = (tollFee ?: 0.0) + (fuelFee ?: 0.0) + (parkingFee ?: 0.0) + (otherFee ?: 0.0)

    /** 按里程表计算的行驶公里数。 */
    val drivenKm: Int? get() = if (odometerStart != null && odometerEnd != null) odometerEnd - odometerStart else null

    /** 用车时间：预约时间，没有则为下单时间。 */
    val serviceTime: Instant? get() = scheduledAt ?: createdAt

    /** 显示用的客户名称。 */
    val customerLabel: String? get() = customerName

    /** 联系客户用的 WhatsApp 号码：单独填的优先，否则用客户电话。 */
    val whatsappNumber: String? get() = customerWhatsapp?.takeIf { it.isNotBlank() } ?: customerPhone?.takeIf { it.isNotBlank() }
}

/** 乘客下单请求，对应 RPC public.create_order 的参数。 */
@Serializable
data class CreateOrderRequest(
    @SerialName("p_company_id") val companyId: String,
    @SerialName("p_city_code") val cityCode: String,
    @SerialName("p_vehicle_class") val vehicleClass: VehicleClass,
    @SerialName("p_pickup_address") val pickupAddress: String,
    @SerialName("p_pickup_lat") val pickupLat: Double,
    @SerialName("p_pickup_lng") val pickupLng: Double,
    @SerialName("p_dropoff_address") val dropoffAddress: String,
    @SerialName("p_dropoff_lat") val dropoffLat: Double,
    @SerialName("p_dropoff_lng") val dropoffLng: Double,
    @SerialName("p_scheduled_at") val scheduledAt: Instant? = null,
    @SerialName("p_passenger_note") val passengerNote: String? = null,
)
