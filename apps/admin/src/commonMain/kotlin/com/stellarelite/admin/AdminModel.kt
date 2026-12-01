package com.stellarelite.admin

import com.stellarelite.core.data.AdminDriverRow
import com.stellarelite.core.data.DriverRepository
import com.stellarelite.core.data.OrderRepository
import com.stellarelite.core.model.DriverVerificationStatus
import com.stellarelite.core.model.Order
import com.stellarelite.core.model.OrderStatus
import com.stellarelite.core.presentation.toUserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminState(
    val loading: Boolean = false,
    val orders: List<Order> = emptyList(),
    val orderFilter: OrderStatus? = null,
    val drivers: List<AdminDriverRow> = emptyList(),
    val driverFilter: DriverVerificationStatus? = DriverVerificationStatus.PENDING,
    val error: String? = null,
) {
    /** 当前列表内各状态订单数，用于顶部概览。 */
    val orderCounts: Map<OrderStatus, Int> get() = orders.groupingBy { it.status }.eachCount()
}

class AdminModel(
    private val orders: OrderRepository,
    private val drivers: DriverRepository,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AdminState())
    val state: StateFlow<AdminState> = _state.asStateFlow()

    fun loadOrders(filter: OrderStatus? = _state.value.orderFilter) = launchCatching {
        _state.update { it.copy(orderFilter = filter) }
        val list = orders.listOrdersForAdmin(filter)
        _state.update { it.copy(orders = list) }
    }

    fun cancelOrder(order: Order) = launchCatching {
        orders.cancelOrder(order.id, "平台客服取消")
        loadOrders()
    }

    fun loadDrivers(filter: DriverVerificationStatus? = _state.value.driverFilter) = launchCatching {
        _state.update { it.copy(driverFilter = filter) }
        val list = drivers.listDriversForAdmin(filter)
        _state.update { it.copy(drivers = list) }
    }

    fun setVerification(driverId: String, status: DriverVerificationStatus) = launchCatching {
        drivers.setVerification(driverId, status)
        loadDrivers()
    }

    private fun launchCatching(block: suspend () -> Unit) {
        scope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { block() }.onFailure { e -> _state.update { it.copy(error = e.toUserMessage()) } }
            _state.update { it.copy(loading = false) }
        }
    }
}
