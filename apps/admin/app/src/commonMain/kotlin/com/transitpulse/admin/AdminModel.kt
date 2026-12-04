package com.transitpulse.admin

import com.transitpulse.core.data.AdminDriverRow
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.model.City
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.presentation.toUserMessage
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
    val cityFilter: String? = null,
    val cities: List<City> = emptyList(),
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
    private val reference: ReferenceRepository,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _state = MutableStateFlow(AdminState())
    val state: StateFlow<AdminState> = _state.asStateFlow()

    fun loadCities() = launchCatching {
        val cities = reference.activeCities()
        _state.update { it.copy(cities = cities) }
    }

    fun loadOrders(
        filter: OrderStatus? = _state.value.orderFilter,
        city: String? = _state.value.cityFilter,
    ) = launchCatching {
        _state.update { it.copy(orderFilter = filter, cityFilter = city) }
        val list = orders.listOrdersForAdmin(filter, city)
        _state.update { it.copy(orders = list) }
    }

    fun cancelOrder(order: Order) = launchCatching {
        orders.cancelOrder(order.id, strings().adminCancelReason)
        loadOrders()
    }

    fun loadDrivers(filter: DriverVerificationStatus? = _state.value.driverFilter) = launchCatching {
        _state.update { it.copy(driverFilter = filter) }
        val list = drivers.listDriversForAdmin(filter)
        _state.update { it.copy(drivers = list) }
    }

    fun setDriverCity(driverId: String, cityCode: String?) = launchCatching {
        drivers.setDriverCity(driverId, cityCode)
        loadDrivers()
    }

    fun setVerification(driverId: String, status: DriverVerificationStatus) = launchCatching {
        drivers.setVerification(driverId, status)
        loadDrivers()
    }

    private fun launchCatching(block: suspend () -> Unit) {
        scope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { block() }.onFailure { e -> _state.update { it.copy(error = e.toUserMessage(strings())) } }
            _state.update { it.copy(loading = false) }
        }
    }
}
