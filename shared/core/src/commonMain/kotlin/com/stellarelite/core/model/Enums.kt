package com.stellarelite.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 账号角色，对应数据库枚举 public.user_role。 */
@Serializable
enum class UserRole {
    @SerialName("passenger") PASSENGER,
    @SerialName("driver") DRIVER,
    @SerialName("admin") ADMIN,
}

/** 车型等级，对应 public.vehicle_class。显示名称见 i18n.Strings.vehicleClass。 */
@Serializable
enum class VehicleClass {
    @SerialName("comfort") COMFORT,
    @SerialName("premium") PREMIUM,
    @SerialName("luxury") LUXURY,
    @SerialName("business_van") BUSINESS_VAN,
}

/** 司机资质审核状态，对应 public.driver_verification_status。只有后台可修改。 */
@Serializable
enum class DriverVerificationStatus {
    @SerialName("pending") PENDING,
    @SerialName("approved") APPROVED,
    @SerialName("rejected") REJECTED,
    @SerialName("suspended") SUSPENDED,
}

/** 司机在线状态，对应 public.driver_online_status。 */
@Serializable
enum class DriverOnlineStatus {
    @SerialName("offline") OFFLINE,
    @SerialName("online") ONLINE,
    @SerialName("busy") BUSY,
}
