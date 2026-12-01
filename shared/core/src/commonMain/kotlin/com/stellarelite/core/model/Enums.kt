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

/** 车型等级，对应 public.vehicle_class。 */
@Serializable
enum class VehicleClass(val displayName: String) {
    @SerialName("comfort") COMFORT("臻享舒适"),
    @SerialName("premium") PREMIUM("臻选商务"),
    @SerialName("luxury") LUXURY("臻耀豪华"),
    @SerialName("business_van") BUSINESS_VAN("臻礼商务MPV"),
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
