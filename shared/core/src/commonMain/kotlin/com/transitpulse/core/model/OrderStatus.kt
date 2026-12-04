package com.transitpulse.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 订单状态机，对应数据库枚举 public.order_status。
 *
 * 状态流转规则必须与 supabase/migrations 中的 `public.order_transition_allowed()` 保持一致；
 * 服务端是最终裁决者，客户端这里只用于提前判断按钮是否可点。
 *
 * ```
 * PENDING ◀─撤回指派─┐
 *    │                │
 * PENDING ──公司派车──▶ ASSIGNED ──出发──▶ DRIVER_ARRIVING ──到达──▶ DRIVER_ARRIVED ──上车──▶ IN_PROGRESS ──▶ COMPLETED
 *    │                      │                     │                        │
 *    └──────────────────────┴─────────────────────┴────────────────────────┴──▶ CANCELLED
 * ```
 */
@Serializable
enum class OrderStatus {
    @SerialName("pending") PENDING,
    @SerialName("assigned") ASSIGNED,
    @SerialName("driver_arriving") DRIVER_ARRIVING,
    @SerialName("driver_arrived") DRIVER_ARRIVED,
    @SerialName("in_progress") IN_PROGRESS,
    @SerialName("completed") COMPLETED,
    @SerialName("cancelled") CANCELLED;

    val isTerminal: Boolean get() = this == COMPLETED || this == CANCELLED

    /** 乘客上车前都可以取消。 */
    val isCancellable: Boolean get() = this in CANCELLABLE

    fun canTransitionTo(next: OrderStatus): Boolean = next in (TRANSITIONS[this] ?: emptySet())

    companion object {
        private val CANCELLABLE = setOf(PENDING, ASSIGNED, DRIVER_ARRIVING, DRIVER_ARRIVED)

        private val TRANSITIONS: Map<OrderStatus, Set<OrderStatus>> = mapOf(
            PENDING to setOf(ASSIGNED, CANCELLED),
            ASSIGNED to setOf(PENDING, DRIVER_ARRIVING, CANCELLED),
            DRIVER_ARRIVING to setOf(DRIVER_ARRIVED, CANCELLED),
            DRIVER_ARRIVED to setOf(IN_PROGRESS, CANCELLED),
            IN_PROGRESS to setOf(COMPLETED),
            COMPLETED to emptySet(),
            CANCELLED to emptySet(),
        )

        /** 司机端“下一步”按钮对应的目标状态。 */
        fun driverNextStep(current: OrderStatus): OrderStatus? = when (current) {
            ASSIGNED -> DRIVER_ARRIVING
            DRIVER_ARRIVING -> DRIVER_ARRIVED
            DRIVER_ARRIVED -> IN_PROGRESS
            IN_PROGRESS -> COMPLETED
            else -> null
        }
    }
}
