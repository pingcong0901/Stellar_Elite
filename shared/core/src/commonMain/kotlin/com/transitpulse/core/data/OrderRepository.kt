package com.transitpulse.core.data

import com.transitpulse.core.model.CreateOrderRequest
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import io.github.jan.supabase.postgrest.query.Order as SortOrder

/**
 * 订单读写。所有会改变订单状态的操作都走数据库 RPC（台账录入与派车见 FleetRepository）（security definer 函数），
 * 由服务端统一校验身份与状态机，客户端不直接 UPDATE orders 表。
 */
class OrderRepository(private val supabase: SupabaseClient) {

    // ---------- 乘客 ----------

    suspend fun createOrder(request: CreateOrderRequest): Order =
        supabase.postgrest.rpc(Db.RPC_CREATE_ORDER, request).decodeAs()

    suspend fun cancelOrder(orderId: String, reason: String?): Order =
        supabase.postgrest.rpc(Db.RPC_CANCEL_ORDER, CancelParams(orderId, reason)).decodeAs()

    /** 当前用户可见的订单（RLS 自动过滤：乘客看自己的，司机看分给自己的，管理员看全部）。 */
    suspend fun myOrders(limit: Long = 50): List<Order> =
        supabase.from(Db.ORDERS).select {
            order("created_at", SortOrder.DESCENDING)
            limit(limit)
        }.decodeList()

    /** 后台：按状态筛选全部订单（RLS 对管理员放开）。 */
    suspend fun listOrdersForAdmin(status: OrderStatus? = null, cityCode: String? = null, limit: Long = 200): List<Order> =
        supabase.from(Db.ORDERS).select {
            filter {
                if (status != null) eq("status", status.dbValue())
                if (cityCode != null) eq("city_code", cityCode)
            }
            order("created_at", SortOrder.DESCENDING)
            limit(limit)
        }.decodeList()

    suspend fun getOrder(orderId: String): Order? =
        supabase.from(Db.ORDERS).select { filter { eq("id", orderId) } }.decodeSingleOrNull()

    // ---------- 司机 ----------

    /** 司机：公司指派给我的任务（RLS 只返回 driver_id = 我的订单）。 */
    suspend fun myJobs(driverId: String, limit: Long = 100): List<Order> =
        supabase.from(Db.ORDERS).select {
            filter { eq("driver_id", driverId) }
            order("scheduled_at", SortOrder.ASCENDING, nullsFirst = false)
            limit(limit)
        }.decodeList()

    suspend fun advanceStatus(orderId: String, next: OrderStatus): Order =
        supabase.postgrest.rpc(Db.RPC_ADVANCE_ORDER, AdvanceParams(orderId, next)).decodeAs()

    /** 司机：乘客已上车（未上车的任何阶段一步变为任务中）。 */
    suspend fun startTrip(orderId: String): Order =
        supabase.postgrest.rpc("driver_start_trip", StartTripParams(orderId)).decodeAs()

    // ---------- 实时 ----------

    /** 订阅单个订单的变更（司机接单、状态推进等），三端都可用来刷新界面。 */
    fun observeOrder(orderId: String): Flow<Order> {
        val channel = supabase.channel("order-$orderId")
        return channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = Db.ORDERS
            filter("id", FilterOperator.EQ, orderId)
        }
            .map { it.decodeRecord<Order>() }
            .onStart { channel.subscribe() }
            .onCompletion { supabase.realtime.removeChannel(channel) }
    }

    @Serializable
    private data class CancelParams(
        @SerialName("p_order_id") val orderId: String,
        @SerialName("p_reason") val reason: String?,
    )

    @Serializable
    private data class StartTripParams(@SerialName("p_order_id") val orderId: String)

    @Serializable
    private data class AdvanceParams(
        @SerialName("p_order_id") val orderId: String,
        @SerialName("p_next_status") val next: OrderStatus,
    )
}
