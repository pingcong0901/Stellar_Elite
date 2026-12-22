package com.transitpulse.core.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 站内讯息：由数据库触发器写入，[kind] + [params] 由客户端按语言渲染。 */
@Serializable
data class AppNotification(
    val id: String,
    val kind: String,
    val params: JsonObject = JsonObject(emptyMap()),
    @SerialName("ref_id") val refId: String? = null,
    @SerialName("read_at") val readAt: Instant? = null,
    @SerialName("created_at") val createdAt: Instant,
) {
    val unread get() = readAt == null
    fun param(key: String): String? = (params[key] as? JsonPrimitive)?.contentOrNull
}

/** 到期提醒（实时计算）。 */
@Serializable
data class ExpiryAlert(
    val kind: String,
    val subject: String? = null,
    @SerialName("due_on") val dueOn: LocalDate,
    @SerialName("ref_id") val refId: String? = null,
)

/** 后台“定位”：本公司司机位置与当前行程。 */
@Serializable
data class DriverLocation(
    @SerialName("driver_id") val driverId: String,
    @SerialName("full_name") val fullName: String? = null,
    val phone: String? = null,
    @SerialName("online_status") val onlineStatus: DriverOnlineStatus = DriverOnlineStatus.OFFLINE,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracy: Double? = null,
    /** 米 / 秒。 */
    val speed: Double? = null,
    val heading: Double? = null,
    @SerialName("located_at") val locatedAt: Instant? = null,
    @SerialName("order_id") val orderId: String? = null,
    @SerialName("order_no") val orderNo: String? = null,
    @SerialName("order_status") val orderStatus: OrderStatus? = null,
    @SerialName("plate_number") val plateNumber: String? = null,
    @SerialName("pickup_address") val pickupAddress: String? = null,
    @SerialName("dropoff_address") val dropoffAddress: String? = null,
) {
    val hasLocation get() = lat != null && lng != null
    val speedKmh get() = speed?.let { it * 3.6 }

    /** 在 Google 地图 / 系统地图中打开（免费跳转链接，不需要 API Key）。 */
    fun mapsUrl(): String? = if (hasLocation) "https://www.google.com/maps/search/?api=1&query=$lat,$lng" else null
}

/** 导航跳转（Google 地图 / Waze），按地址或坐标。 */
object NavigationLinks {
    private fun enc(s: String) = buildString {
        s.encodeToByteArray().forEach { b ->
            val c = b.toInt().toChar()
            if (c.isLetterOrDigit() && b >= 0 || c in "-_.~") append(c) else append('%' + (b.toInt() and 0xff).toString(16).uppercase().padStart(2, '0'))
        }
    }

    fun googleMaps(destination: String) = "https://www.google.com/maps/dir/?api=1&destination=${enc(destination)}"
    fun waze(destination: String) = "https://waze.com/ul?q=${enc(destination)}&navigate=yes"
}
