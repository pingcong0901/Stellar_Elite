package com.transitpulse.core.model

import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// =====================================================================
// 套餐、配额与功能模块（与迁移 20261211000000_plans_messages_location.sql 的
// tier_quota / tier_features / addon_price / subscription_monthly_fee 同步）
// =====================================================================

@Serializable
enum class Tier(val vehicles: Int, val managers: Int, val drivers: Int, val monthlyFee: Int) {
    @SerialName("starter") STARTER(3, 2, 3, 129),
    @SerialName("business") BUSINESS(10, 5, 10, 249),
    @SerialName("professional") PROFESSIONAL(30, 10, 30, 449),
    /** 企业定制版：月费 RM899 起，配额按合同（平台填写）。 */
    @SerialName("enterprise") ENTERPRISE(50, 20, 50, 899);

    val dbValue get() = name.lowercase()

    /** 套餐自带的功能模块。 */
    val features: Set<Feature>
        get() = when (this) {
            STARTER -> emptySet()
            BUSINESS -> setOf(Feature.EXCEL_EXPORT, Feature.ADVANCED_REPORTS, Feature.MAINTENANCE, Feature.FINANCE_LEDGER, Feature.DRIVER_SCHEDULE)
            PROFESSIONAL -> BUSINESS.features + setOf(Feature.DEPARTMENTS, Feature.ADVANCED_PERMISSIONS, Feature.ADVANCED_FINANCE,
                Feature.MULTI_REPORTS, Feature.PRIORITY_SUPPORT)
            ENTERPRISE -> PROFESSIONAL.features + setOf(Feature.BRANCHES, Feature.API)
        }

    /** 可单独加购的模块（与迁移 tier_addon_options 同步；套餐已含的不在其中）。 */
    val addonOptions: List<Feature>
        get() = when (this) {
            STARTER -> listOf(Feature.FINANCE_LEDGER, Feature.MAINTENANCE, Feature.ADVANCED_REPORTS)
            BUSINESS -> listOf(Feature.ADVANCED_FINANCE, Feature.BRANCHES)
            PROFESSIONAL -> listOf(Feature.BRANCHES)
            ENTERPRISE -> emptyList()
        }

    /** 包含该功能的最低套餐。 */
    companion object {
        fun lowestWith(feature: Feature): Tier? = entries.firstOrNull { feature in it.features }
    }
}

/** 功能模块；[addonPrice] 不为空的可以单独加购（月费 RM）。 */
@Serializable
enum class Feature(val addonPrice: Int? = null) {
    @SerialName("excel_export") EXCEL_EXPORT,
    @SerialName("advanced_reports") ADVANCED_REPORTS(39),
    @SerialName("maintenance") MAINTENANCE(29),
    @SerialName("finance_ledger") FINANCE_LEDGER(49),
    @SerialName("driver_schedule") DRIVER_SCHEDULE,
    @SerialName("departments") DEPARTMENTS,
    @SerialName("advanced_permissions") ADVANCED_PERMISSIONS,
    @SerialName("advanced_finance") ADVANCED_FINANCE(49),
    @SerialName("multi_reports") MULTI_REPORTS,
    @SerialName("priority_support") PRIORITY_SUPPORT,
    @SerialName("branches") BRANCHES(99),
    @SerialName("api") API;

    val dbValue get() = name.lowercase()
    val isAddon get() = addonPrice != null

    companion object {
        val addons = entries.filter { it.isAddon }
        fun fromDb(value: String) = entries.firstOrNull { it.dbValue == value }
    }
}

/** 每月增购单价（RM）。 */
object ExtraPrice {
    const val VEHICLE = 8
    const val MANAGER = 12
    const val DRIVER = 4
}

/** 订阅内容：套餐 + 增购 + 加购模块；用于计价与提交变更申请。 */
data class SubscriptionSelection(
    val tier: Tier = Tier.BUSINESS,
    val yearly: Boolean = false,
    val extraVehicles: Int = 0,
    val extraManagers: Int = 0,
    val extraDrivers: Int = 0,
    val addons: Set<Feature> = emptySet(),
    val customMonthlyFee: Double? = null,
) {
    /** 只计入该套餐可加购、且套餐未含的模块。 */
    val chargedAddons get() = addons.filter { it in tier.addonOptions }

    /** 换套餐时去掉新套餐不能加购（或已含）的模块。 */
    fun withTier(newTier: Tier) = copy(tier = newTier, addons = addons.filter { it in newTier.addonOptions }.toSet())

    val monthlyFee: Double
        get() = (customMonthlyFee ?: tier.monthlyFee.toDouble()) +
            ExtraPrice.VEHICLE * extraVehicles + ExtraPrice.MANAGER * extraManagers + ExtraPrice.DRIVER * extraDrivers +
            chargedAddons.sumOf { it.addonPrice ?: 0 }

    /** 年付 = 月费 × 10（付 10 个月用 12 个月）。 */
    val yearlyFee get() = monthlyFee * 10
    val periodFee get() = if (yearly) yearlyFee else monthlyFee

    val vehicleLimit get() = tier.vehicles + extraVehicles
    val managerLimit get() = tier.managers + extraManagers
    val driverLimit get() = tier.drivers + extraDrivers
    val features get() = tier.features + addons

    fun toJson() = kotlinx.serialization.json.buildJsonObject {
        put("tier", kotlinx.serialization.json.JsonPrimitive(tier.dbValue))
        put("plan", kotlinx.serialization.json.JsonPrimitive(if (yearly) "yearly" else "monthly"))
        put("extra_vehicles", kotlinx.serialization.json.JsonPrimitive(extraVehicles))
        put("extra_managers", kotlinx.serialization.json.JsonPrimitive(extraManagers))
        put("extra_drivers", kotlinx.serialization.json.JsonPrimitive(extraDrivers))
        put("addons", kotlinx.serialization.json.JsonArray(chargedAddons.map { kotlinx.serialization.json.JsonPrimitive(it.dbValue) }))
    }
}

/** 本公司当前订阅与用量（company_entitlements）。 */
@Serializable
data class Entitlements(
    @SerialName("company_id") val companyId: String,
    val tier: Tier = Tier.BUSINESS,
    val plan: SubscriptionPlan = SubscriptionPlan.MONTHLY,
    @SerialName("subscription_ends_at") val subscriptionEndsAt: Instant? = null,
    @SerialName("vehicle_limit") val vehicleLimit: Int = 0,
    @SerialName("manager_limit") val managerLimit: Int = 0,
    @SerialName("driver_limit") val driverLimit: Int = 0,
    @SerialName("vehicles_used") val vehiclesUsed: Int = 0,
    @SerialName("managers_used") val managersUsed: Int = 0,
    @SerialName("drivers_used") val driversUsed: Int = 0,
    @SerialName("extra_vehicles") val extraVehicles: Int = 0,
    @SerialName("extra_managers") val extraManagers: Int = 0,
    @SerialName("extra_drivers") val extraDrivers: Int = 0,
    val addons: List<String> = emptyList(),
    @SerialName("features") val featureKeys: List<String>? = null,
    @SerialName("monthly_fee") val monthlyFee: Double = 0.0,
    @SerialName("yearly_fee") val yearlyFee: Double = 0.0,
) {
    val features: Set<Feature> get() = featureKeys.orEmpty().mapNotNull(Feature::fromDb).toSet()
    fun has(feature: Feature) = feature in features

    fun selection() = SubscriptionSelection(
        tier = tier, yearly = plan == SubscriptionPlan.YEARLY, extraVehicles = extraVehicles, extraManagers = extraManagers,
        extraDrivers = extraDrivers, addons = addons.mapNotNull(Feature::fromDb).toSet(),
    )
}

@Serializable
enum class RequestStatus {
    @SerialName("pending") PENDING,
    @SerialName("approved") APPROVED,
    @SerialName("rejected") REJECTED,
    @SerialName("cancelled") CANCELLED,
}

@Serializable
data class SubscriptionRequest(
    val id: String,
    @SerialName("company_id") val companyId: String,
    val tier: Tier,
    val plan: String = "monthly",
    @SerialName("extra_vehicles") val extraVehicles: Int = 0,
    @SerialName("extra_managers") val extraManagers: Int = 0,
    @SerialName("extra_drivers") val extraDrivers: Int = 0,
    val addons: List<String> = emptyList(),
    val note: String? = null,
    @SerialName("monthly_fee") val monthlyFee: Double = 0.0,
    val status: RequestStatus = RequestStatus.PENDING,
    @SerialName("platform_note") val platformNote: String? = null,
    @SerialName("created_at") val createdAt: Instant? = null,
) {
    val yearly get() = plan == "yearly"
    fun selection() = SubscriptionSelection(tier, yearly, extraVehicles, extraManagers, extraDrivers, addons.mapNotNull(Feature::fromDb).toSet())
}
