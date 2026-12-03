package com.stellarelite.passenger

import com.stellarelite.core.data.OrderRepository
import com.stellarelite.core.data.ReferenceRepository
import com.stellarelite.core.i18n.Strings
import com.stellarelite.core.model.City
import com.stellarelite.core.model.CreateOrderRequest
import com.stellarelite.core.model.Order
import com.stellarelite.core.model.VehicleClass
import com.stellarelite.core.presentation.toUserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PassengerHomeState(
    val loading: Boolean = false,
    val activeOrder: Order? = null,
    val history: List<Order> = emptyList(),
    val cities: List<City> = emptyList(),
    val error: String? = null,
)

/** 乘客首页的状态与操作。 */
class PassengerHomeModel(
    private val orders: OrderRepository,
    private val reference: ReferenceRepository,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _state = MutableStateFlow(PassengerHomeState())
    val state: StateFlow<PassengerHomeState> = _state.asStateFlow()
    private var watchJob: Job? = null

    fun refresh() = launchCatching {
        if (_state.value.cities.isEmpty()) {
            val cities = reference.activeCities()
            _state.update { it.copy(cities = cities) }
        }
        val list = orders.myOrders()
        val active = list.firstOrNull { !it.status.isTerminal }
        _state.update { it.copy(activeOrder = active, history = list.filter { o -> o.status.isTerminal }) }
        watch(active)
    }

    fun callCar(from: Place, to: Place, vehicleClass: VehicleClass, note: String?) = launchCatching {
        val order = orders.createOrder(
            CreateOrderRequest(
                cityCode = from.cityCode,
                vehicleClass = vehicleClass,
                pickupAddress = from.name(strings().language), pickupLat = from.lat, pickupLng = from.lng,
                dropoffAddress = to.name(strings().language), dropoffLat = to.lat, dropoffLng = to.lng,
                passengerNote = note?.takeIf { it.isNotBlank() },
            ),
        )
        _state.update { it.copy(activeOrder = order) }
        watch(order)
    }

    fun cancel(reason: String?) = launchCatching {
        val id = _state.value.activeOrder?.id ?: return@launchCatching
        orders.cancelOrder(id, reason)
        refresh()
    }

    /** 实时订阅进行中订单：司机接单、到达、开始行程都会推送过来。 */
    private fun watch(order: Order?) {
        watchJob?.cancel()
        if (order == null || order.status.isTerminal) return
        watchJob = scope.launch {
            runCatching {
                orders.observeOrder(order.id).collect { updated ->
                    if (updated.status.isTerminal) refresh()
                    else _state.update { it.copy(activeOrder = updated) }
                }
            }
        }
    }

    private fun launchCatching(block: suspend () -> Unit) {
        scope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { block() }.onFailure { e -> _state.update { it.copy(error = e.toUserMessage(strings())) } }
            _state.update { it.copy(loading = false) }
        }
    }
}
