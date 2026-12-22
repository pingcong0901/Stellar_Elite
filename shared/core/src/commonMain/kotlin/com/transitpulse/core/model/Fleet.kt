package com.transitpulse.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.todayIn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Instant

// =====================================================================
// 车队数字化 SaaS：订单台账、车队、司机人事、行程台账、营运报表、公司入驻
// 枚举取值与 supabase/migrations/20261206000000_fleet_saas.sql 中的 check 约束一致。
// =====================================================================

/** 公司入驻状态。 */
@Serializable
enum class CompanyStatus {
    @SerialName("pending") PENDING,
    @SerialName("active") ACTIVE,
    @SerialName("rejected") REJECTED,
}

/** 订单来源：乘客 App 下单 / 公司自己录入。 */
@Serializable
enum class BookingSource {
    @SerialName("app") APP,
    @SerialName("manual") MANUAL,
}

/** 服务类型。 */
@Serializable
enum class ServiceType {
    @SerialName("airport_pickup") AIRPORT_PICKUP,
    @SerialName("airport_dropoff") AIRPORT_DROPOFF,
    @SerialName("transfer") TRANSFER,
    @SerialName("charter") CHARTER,
    @SerialName("tour") TOUR,
    @SerialName("cross_border") CROSS_BORDER,
}

/** 收款状态（只是公司自己的记录，平台不经手资金）。 */
@Serializable
enum class PaymentStatus {
    @SerialName("unpaid") UNPAID,
    @SerialName("partial") PARTIAL,
    @SerialName("paid") PAID,
}

/** 司机在职状态。 */
@Serializable
enum class EmploymentStatus {
    @SerialName("active") ACTIVE,
    @SerialName("on_leave") ON_LEAVE,
    /** 停职：不能上班。 */
    @SerialName("suspended") SUSPENDED,
    @SerialName("resigned") RESIGNED,
}

/** 车辆状态。 */
@Serializable
enum class FleetStatus {
    @SerialName("active") ACTIVE,
    @SerialName("maintenance") MAINTENANCE,
    @SerialName("retired") RETIRED,
}

enum class VehicleDocument { ROAD_TAX, INSURANCE, PERMIT, INSPECTION }

enum class DriverDocument { LICENSE, PSV }

/** 证件到期提醒等级。 */
enum class ExpiryLevel { OK, SOON, EXPIRED }

/** 30 天内到期算“即将到期”。 */
const val EXPIRY_WARNING_DAYS = 30

fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

fun expiryLevel(date: LocalDate?, today: LocalDate = today()): ExpiryLevel? {
    date ?: return null
    val days = today.daysUntil(date)
    return when {
        days < 0 -> ExpiryLevel.EXPIRED
        days <= EXPIRY_WARNING_DAYS -> ExpiryLevel.SOON
        else -> ExpiryLevel.OK
    }
}

/** 司机人事档案中的证件到期日。 */
fun Driver.documents(): List<Pair<DriverDocument, LocalDate?>> =
    listOf(DriverDocument.LICENSE to licenseExpiry, DriverDocument.PSV to psvExpiry)

/** 车辆保养 / 维修记录。 */
@Serializable
data class VehicleMaintenance(
    val id: String? = null,
    @SerialName("company_id") val companyId: String,
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("service_date") val serviceDate: LocalDate,
    val kind: String,
    @SerialName("odometer_km") val odometerKm: Int? = null,
    val cost: Double? = null,
    val vendor: String? = null,
    val note: String? = null,
    @SerialName("next_due_date") val nextDueDate: LocalDate? = null,
)

/**
 * 录入 / 修改订单的内容，对应 RPC save_booking 的 p_data（整单覆盖）。
 * 价格是公司与客户约定的金额，以城市币种计。
 */
@Serializable
data class BookingInput(
    @SerialName("service_type") val serviceType: ServiceType = ServiceType.TRANSFER,
    @SerialName("customer_name") val customerName: String,
    @SerialName("customer_phone") val customerPhone: String? = null,
    @SerialName("customer_whatsapp") val customerWhatsapp: String? = null,
    @SerialName("customer_wechat") val customerWechat: String? = null,
    val pax: Int? = null,
    val luggage: Int? = null,
    @SerialName("flight_no") val flightNo: String? = null,
    @SerialName("pickup_address") val pickupAddress: String,
    @SerialName("dropoff_address") val dropoffAddress: String? = null,
    @SerialName("scheduled_at") val scheduledAt: Instant? = null,
    @SerialName("vehicle_class") val vehicleClass: VehicleClass,
    @SerialName("city_code") val cityCode: String,
    @SerialName("charter_hours") val charterHours: Double? = null,
    @SerialName("cross_border") val crossBorder: Boolean = false,
    @SerialName("agreed_price") val agreedPrice: Double? = null,
    @SerialName("passenger_note") val passengerNote: String? = null,
    @SerialName("internal_note") val internalNote: String? = null,
) {
    companion object {
        fun from(order: Order) = BookingInput(
            serviceType = order.serviceType,
            customerName = order.customerName ?: "",
            customerPhone = order.customerPhone,
            customerWhatsapp = order.customerWhatsapp,
            customerWechat = order.customerWechat,
            pax = order.pax,
            luggage = order.luggage,
            flightNo = order.flightNo,
            pickupAddress = order.pickupAddress,
            dropoffAddress = order.dropoffAddress,
            scheduledAt = order.scheduledAt,
            vehicleClass = order.vehicleClass,
            cityCode = order.cityCode,
            charterHours = order.charterHours,
            crossBorder = order.crossBorder,
            agreedPrice = order.agreedPrice,
            passengerNote = order.passengerNote,
            internalNote = order.internalNote,
        )
    }
}

/** 行程台账（里程与费用），对应 RPC save_trip_record 的 p_data。 */
@Serializable
data class TripRecordInput(
    @SerialName("odometer_start") val odometerStart: Int? = null,
    @SerialName("odometer_end") val odometerEnd: Int? = null,
    @SerialName("toll_fee") val tollFee: Double? = null,
    @SerialName("fuel_fee") val fuelFee: Double? = null,
    @SerialName("parking_fee") val parkingFee: Double? = null,
    @SerialName("other_fee") val otherFee: Double? = null,
    @SerialName("trip_note") val tripNote: String? = null,
) {
    /** 与数据库约束一致：结束里程不能小于开始里程，费用不能为负。 */
    val isValid: Boolean
        get() = (odometerStart == null || odometerEnd == null || odometerEnd >= odometerStart) &&
            listOfNotNull(odometerStart, odometerEnd).all { it >= 0 } &&
            listOfNotNull(tollFee, fuelFee, parkingFee, otherFee).all { it >= 0 }

    companion object {
        fun from(order: Order) = TripRecordInput(
            order.odometerStart, order.odometerEnd, order.tollFee, order.fuelFee, order.parkingFee, order.otherFee, order.tripNote,
        )
    }
}

/** 营运报表的一行（RPC company_report）。金额按币种分开。 */
@Serializable
data class ReportRow(
    /** total / driver / vehicle / service */
    val dimension: String,
    val key: String,
    val label: String,
    val currency: String,
    val bookings: Long,
    val completed: Long,
    val cancelled: Long,
    val revenue: Double,
    val collected: Double,
    val expenses: Double,
    @SerialName("distance_km") val distanceKm: Long,
) {
    /** 未收金额（营收 − 已收，不小于 0）。 */
    val outstanding: Double get() = maxOf(0.0, revenue - collected)

    companion object {
        const val TOTAL = "total"
        const val DRIVER = "driver"
        const val VEHICLE = "vehicle"
        const val SERVICE = "service"
    }
}

/** 公司入驻申请资料（后台 App 注册时填写）。 */
data class CompanyApplication(
    val nameZh: String,
    val nameEn: String,
    val shortCode: String,
    val licenseNo: String,
    val businessRegNo: String,
    val address: String,
) {
    val isValid: Boolean get() = nameZh.isNotBlank() || nameEn.isNotBlank()
}

/** 司机人事档案修改（公司管理员）。 */
/** 后台对司机档案只能改这些（驾照、证件、紧急联系人由司机本人填写，数据库 drivers_guard_profile 拦截）；部门 / 分行另经 assign_driver。 */
@Serializable
data class DriverHrUpdate(
    @SerialName("employee_no") val employeeNo: String?,
    @SerialName("employment_status") val employmentStatus: EmploymentStatus,
    @SerialName("hr_note") val hrNote: String?,
)

/** 司机统计（company_driver_stats）：期间内出勤 / 排班天数、完成任务数、履约失当数。 */
@Serializable
data class DriverStats(
    @SerialName("driver_id") val driverId: String,
    @SerialName("attendance_days") val attendanceDays: Int = 0,
    @SerialName("scheduled_days") val scheduledDays: Int = 0,
    val completed: Int = 0,
    val misconduct: Int = 0,
)

/** 司机证件资料（company_driver_identity，来自 KYC，只读）。 */
@Serializable
data class DriverIdentity(
    @SerialName("id_type") val idType: String? = null,
    @SerialName("id_number") val idNumber: String? = null,
    @SerialName("passport_expiry") val passportExpiry: LocalDate? = null,
    @SerialName("kyc_status") val kycStatus: String? = null,
) {
    val isPassport: Boolean get() = idType == "passport"
}

/** 行驶轨迹上的一点（driver_track）。 */
@Serializable
data class TrackPoint(
    val lat: Double,
    val lng: Double,
    val heading: Double? = null,
    val speed: Double? = null,
    @SerialName("recorded_at") val recordedAt: String? = null,
)

/** 司机本人填写的驾照与紧急联系人（update_my_driver_details）。 */
@Serializable
data class MyDriverDetails(
    @SerialName("license_number") val licenseNumber: String = "",
    @SerialName("license_class") val licenseClass: String = "",
    @SerialName("license_expiry") val licenseExpiry: String = "",
    @SerialName("psv_expiry") val psvExpiry: String = "",
    @SerialName("emergency_phone") val emergencyPhone: String = "",
    @SerialName("emergency_relation") val emergencyRelation: String = "",
)

/** 后台车辆档案可改的字段（车牌、品牌、型号、颜色、路税、保险跟随车辆认证，数据库 vehicles_guard_certified 拦截）。 */
@Serializable
data class VehicleProfileUpdate(
    @SerialName("odometer_km") val odometerKm: Int?,
    @SerialName("next_service_km") val nextServiceKm: Int?,
    @SerialName("fleet_status") val fleetStatus: FleetStatus,
    @SerialName("vehicle_class") val vehicleClass: VehicleClass,
    val seats: Int?,
    val note: String?,
)

/** 解析 YYYY-MM-DD；空字符串返回 null，格式错误抛异常由调用方提示。 */
fun parseDateOrNull(text: String): LocalDate? = text.trim().takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) }

/** 首页订单进度（RPC company_trip_progress）：剩余 / 总公里数按司机上班时上报的位置计算。 */
@Serializable
data class TripProgress(
    @SerialName("order_id") val orderId: String,
    @SerialName("order_no") val orderNo: String,
    val status: OrderStatus,
    @SerialName("created_at") val createdAt: Instant? = null,
    @SerialName("scheduled_at") val scheduledAt: Instant? = null,
    @SerialName("plate_number") val plateNumber: String? = null,
    @SerialName("pickup_city") val pickupCity: String? = null,
    @SerialName("dropoff_city") val dropoffCity: String? = null,
    @SerialName("total_km") val totalKm: Double? = null,
    @SerialName("remaining_km") val remainingKm: Double? = null,
    @SerialName("located_at") val locatedAt: Instant? = null,
    @SerialName("pickup_address") val pickupAddress: String = "",
    @SerialName("dropoff_address") val dropoffAddress: String = "",
    val country: String? = null,
    @SerialName("needs_geo") val needsGeo: Boolean = false,
) {
    /** 完成比例 0–1：已完成 = 1；没有里程数据 = 0。 */
    val fraction: Float get() = when {
        status == OrderStatus.COMPLETED -> 1f
        totalKm == null || totalKm <= 0.0 || remainingKm == null -> 0f
        else -> (1 - remainingKm / totalKm).toFloat().coerceIn(0f, 1f)
    }
}

/** 地址解析结果（Edge Function places 的 geocode）。 */
@Serializable
data class GeocodeResult(val found: Boolean = false, val lat: Double = 0.0, val lng: Double = 0.0, val city: String = "")
