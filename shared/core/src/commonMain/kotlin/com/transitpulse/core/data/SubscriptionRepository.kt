package com.transitpulse.core.data

import io.github.jan.supabase.auth.auth

import io.ktor.client.statement.bodyAsText
import io.github.jan.supabase.functions.functions
import com.transitpulse.core.model.AppNotification
import com.transitpulse.core.model.DriverLocation
import com.transitpulse.core.model.Entitlements
import com.transitpulse.core.model.ExpiryAlert
import com.transitpulse.core.model.SubscriptionRequest
import com.transitpulse.core.model.SubscriptionSelection
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 订阅：套餐、配额用量、变更申请（老板）与平台开通。
 * 权限与配额全部由数据库保证（见迁移 20261211000000_plans_messages_location.sql）。
 */
class SubscriptionRepository(private val supabase: SupabaseClient) {

    suspend fun entitlements(companyId: String? = null): Entitlements? =
        supabase.postgrest.rpc(Db.RPC_COMPANY_ENTITLEMENTS, buildJsonObject { companyId?.let { put("p_company", it) } })
            .decodeList<Entitlements>().firstOrNull()

    suspend fun requests(companyId: String? = null, pendingOnly: Boolean = false): List<SubscriptionRequest> =
        supabase.from(Db.SUBSCRIPTION_REQUESTS).select {
            filter {
                companyId?.let { eq("company_id", it) }
                if (pendingOnly) eq("status", "pending")
            }
            order("created_at", Order.DESCENDING)
            limit(50)
        }.decodeList()

    suspend fun requestChange(selection: SubscriptionSelection, note: String): SubscriptionRequest =
        supabase.postgrest.rpc(Db.RPC_REQUEST_SUBSCRIPTION, buildJsonObject {
            put("p", JsonObject(selection.toJson() + ("note" to JsonPrimitive(note))))
        }).decodeAs()

    suspend fun cancelRequest(id: String) {
        supabase.postgrest.rpc(Db.RPC_CANCEL_SUBSCRIPTION_REQUEST, buildJsonObject { put("p_id", id) })
    }

    /** 平台：确认收款后开通（[months] > 0 时同时续期）。 */
    suspend fun apply(companyId: String, selection: SubscriptionSelection, months: Int, requestId: String?,
                      customMonthlyFee: Double? = null, note: String? = null) {
        val p = selection.toJson().toMutableMap()
        if (customMonthlyFee != null) p["custom_monthly_fee"] = JsonPrimitive(customMonthlyFee)
        note?.let { p["note"] = JsonPrimitive(it) }
        supabase.postgrest.rpc(Db.RPC_APPLY_SUBSCRIPTION, buildJsonObject {
            put("p_company_id", companyId)
            put("p", JsonObject(p))
            put("p_months", months)
            requestId?.let { put("p_request_id", it) }
        })
    }

    suspend fun rejectRequest(id: String, note: String) {
        supabase.postgrest.rpc(Db.RPC_REJECT_SUBSCRIPTION_REQUEST, buildJsonObject { put("p_id", id); put("p_note", note) })
    }
}

/** 站内讯息与到期提醒。 */
class MessageRepository(private val supabase: SupabaseClient) {

    private fun localCache(): NotificationLocalCache? = supabase.auth.currentUserOrNull()?.id?.let { NotificationLocalCache(it) }

    /** 通知：服务器上的 + 本机保存的较早通知（关闭“同步数据”时服务器只保存 30 天）。 */
    suspend fun notifications(limit: Long = 100): List<AppNotification> {
        val server = supabase.from(Db.NOTIFICATIONS).select {
            order("created_at", Order.DESCENDING)
            limit(limit)
        }.decodeList<AppNotification>()
        return localCache()?.merge(server, limit.toInt()) ?: server
    }

    suspend fun alerts(): List<ExpiryAlert> = supabase.postgrest.rpc(Db.RPC_MY_ALERTS).decodeList()

    suspend fun unreadCount(): Int = supabase.postgrest.rpc(Db.RPC_UNREAD_COUNT).decodeAs()

    suspend fun markRead(ids: List<String>? = null) {
        supabase.postgrest.rpc(Db.RPC_MARK_READ, buildJsonObject {
            ids?.let { put("p_ids", JsonArray(it.map(::JsonPrimitive))) }
        })
        if (ids == null) localCache()?.markAllRead(kotlinx.datetime.Instant.fromEpochMilliseconds(kotlin.time.Clock.System.now().toEpochMilliseconds()))
    }
}

/** 司机位置：司机上报（只在上班时记录），公司后台查看。 */
class LocationRepository(private val supabase: SupabaseClient) {

    suspend fun report(lat: Double, lng: Double, accuracy: Float?, speed: Float?, heading: Float?): Boolean =
        supabase.postgrest.rpc(Db.RPC_REPORT_LOCATION, buildJsonObject {
            put("p_lat", lat); put("p_lng", lng)
            accuracy?.let { put("p_accuracy", it) }
            speed?.let { put("p_speed", it) }
            heading?.let { put("p_heading", it) }
        }).decodeAs()

    suspend fun companyDrivers(): List<DriverLocation> = supabase.postgrest.rpc(Db.RPC_DRIVER_LOCATIONS).decodeList()

    /** 桌面版：服务器生成的司机位置静态地图（PNG）与每位司机的图上字母。 */
    /** [trackDriver]：同时画出该司机今天的行驶轨迹（服务器用调用者的令牌经 driver_track 读取，权限由数据库决定）。 */
    suspend fun staticMap(width: Int, height: Int, dark: Boolean, language: String, trackDriver: String? = null): StaticMap {
        val text = supabase.functions.invoke("static-map", buildJsonObject {
            put("width", width); put("height", height); put("dark", dark); put("language", language)
            if (trackDriver != null) put("track_driver", trackDriver)
        }).bodyAsText()
        val r = staticMapJson.decodeFromString<StaticMapResponse>(text)
        @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
        return StaticMap(kotlin.io.encoding.Base64.decode(r.image), r.labels.associate { it.driverId to it.label })
    }
}

class StaticMap(val png: ByteArray, val labels: Map<String, String>)

private val staticMapJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

@kotlinx.serialization.Serializable
private data class StaticMapResponse(val image: String, val labels: List<StaticMapLabel> = emptyList())

@kotlinx.serialization.Serializable
private data class StaticMapLabel(@kotlinx.serialization.SerialName("driver_id") val driverId: String, val label: String)
