package com.transitpulse.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * 运营公司（承运方）的公开信息，来自 RPC public_companies()，乘客端下单时选择。
 * 途脉只是技术平台，运输服务由这里的公司提供。
 */
@Serializable
data class PublicCompany(
    val id: String,
    val code: String,
    @SerialName("name_zh") val nameZh: String,
    @SerialName("name_en") val nameEn: String,
    @SerialName("license_no") val licenseNo: String? = null,
    @SerialName("contact_phone") val contactPhone: String? = null,
    /** 订阅有效且未被暂停：可以接新单。 */
    @SerialName("service_active") val serviceActive: Boolean,
    /** 已设置价格的城市。 */
    @SerialName("city_codes") val cityCodes: List<String> = emptyList(),
) {
    fun name(lang: AppLanguage) = if (lang == AppLanguage.ZH) nameZh else nameEn
}

/** public.companies 完整记录：平台管理员看全部，公司管理员只看自己公司。 */
@Serializable
data class Company(
    val id: String,
    val code: String,
    @SerialName("name_zh") val nameZh: String,
    @SerialName("name_en") val nameEn: String,
    @SerialName("license_no") val licenseNo: String? = null,
    @SerialName("contact_phone") val contactPhone: String? = null,
    @SerialName("contact_email") val contactEmail: String? = null,
    /** 司机邀请码：司机注册或在司机端输入后加入本公司。 */
    @SerialName("join_code") val joinCode: String,
    val plan: SubscriptionPlan = SubscriptionPlan.MONTHLY,
    @SerialName("subscription_ends_at") val subscriptionEndsAt: Instant,
    @SerialName("grace_days") val graceDays: Int = 7,
    val suspended: Boolean = false,
    val note: String? = null,
    /** 入驻状态：自助注册的公司先是 PENDING，平台审核通过后 ACTIVE 并开始试用。 */
    val status: CompanyStatus = CompanyStatus.ACTIVE,
    @SerialName("business_reg_no") val businessRegNo: String? = null,
    val address: String? = null,
    @SerialName("reject_reason") val rejectReason: String? = null,
    @SerialName("created_at") val createdAt: Instant? = null,
    /** 企业已取消订阅：服务持续到 [subscriptionEndsAt]，到期不再续费。 */
    @SerialName("cancel_at_period_end") val cancelAtPeriodEnd: Boolean = false,
    @SerialName("cancel_requested_at") val cancelRequestedAt: Instant? = null,
    /** 客户端入口（预留，默认未开放；只有平台能改）。 */
    @SerialName("customer_channel") val customerChannel: CustomerChannel = CustomerChannel.OFF,
    /** 套餐（配额与功能模块），见 [Tier]。 */
    val tier: Tier = Tier.BUSINESS,
) {
    fun name(lang: AppLanguage) = if (lang == AppLanguage.ZH) nameZh else nameEn

    /** 订阅状态，规则与数据库 company_service_active() 一致。 */
    fun subscriptionState(now: Instant = Clock.System.now()): SubscriptionState = when {
        status != CompanyStatus.ACTIVE -> SubscriptionState.NOT_APPROVED
        suspended -> SubscriptionState.SUSPENDED
        now < subscriptionEndsAt -> if (subscriptionEndsAt - now <= 7.days) SubscriptionState.EXPIRING_SOON else SubscriptionState.ACTIVE
        now < subscriptionEndsAt + graceDays.days -> SubscriptionState.GRACE
        else -> SubscriptionState.EXPIRED
    }
}

@Serializable
enum class SubscriptionPlan {
    @SerialName("trial") TRIAL,
    @SerialName("monthly") MONTHLY,
    @SerialName("yearly") YEARLY,
}

enum class SubscriptionState {
    /** 正常服务。 */
    ACTIVE,
    /** 7 天内到期，提醒续费。 */
    EXPIRING_SOON,
    /** 已到期但在宽限期内，仍可服务。 */
    GRACE,
    /** 超过宽限期，停止接新单。 */
    EXPIRED,
    /** 平台手动暂停。 */
    SUSPENDED,
    /** 入驻申请尚未通过审核。 */
    NOT_APPROVED;

    val canServe: Boolean get() = this == ACTIVE || this == EXPIRING_SOON || this == GRACE
}

/** public.fare_rules：某公司在某城市某车型的价格（金额以城市币种计）。 */
@Serializable
data class FareRule(
    @SerialName("company_id") val companyId: String,
    @SerialName("city_code") val cityCode: String,
    @SerialName("vehicle_class") val vehicleClass: VehicleClass,
    @SerialName("base_fare") val baseFare: Double,
    @SerialName("per_km") val perKm: Double,
    @SerialName("per_minute") val perMinute: Double = 0.0,
    @SerialName("minimum_fare") val minimumFare: Double = 0.0,
) {
    /** 与数据库 estimate_fare() 相同的估价公式（时长按 30 km/h 估算），用于下单前预览。 */
    fun estimate(km: Double): Double {
        val raw = baseFare + perKm * km + perMinute * (km / 30.0 * 60)
        return kotlin.math.round(maxOf(minimumFare, raw) * 100) / 100
    }
}

/** 公司管理员（profiles 中 role = admin 且属于该公司）。 */
@Serializable
data class CompanyAdmin(
    val id: String,
    @SerialName("full_name") val fullName: String? = null,
    val phone: String? = null,
    @SerialName("company_id") val companyId: String? = null,
)

/** 两点球面距离（公里），与数据库 distance_km() 一致，用于下单前预估价格。 */
fun distanceKm(a: GeoPoint, b: GeoPoint): Double {
    fun rad(d: Double) = d * kotlin.math.PI / 180
    val h = kotlin.math.sin(rad(b.lat - a.lat) / 2).let { it * it } +
        kotlin.math.cos(rad(a.lat)) * kotlin.math.cos(rad(b.lat)) * kotlin.math.sin(rad(b.lng - a.lng) / 2).let { it * it }
    return kotlin.math.round(2 * 6371 * kotlin.math.asin(kotlin.math.sqrt(h)) * 100) / 100
}
