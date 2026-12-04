package com.transitpulse.passenger

import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.model.City
import com.transitpulse.core.model.CreateOrderRequest
import com.transitpulse.core.model.FareRule
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.PublicCompany
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.presentation.toUserMessage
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
    /** 全部运营公司（承运方）公开信息。 */
    val companies: List<PublicCompany> = emptyList(),
    /** 已加载的各公司价格，按公司 id。 */
    val fares: Map<String, List<FareRule>> = emptyMap(),
    val error: String? = null,
) {
    fun companyName(id: String, strings: Strings): String? = companies.firstOrNull { it.id == id }?.name(strings.language)

    /** 某城市可下单的公司：已开通该城市且在服务期内。 */
    fun operatorsIn(cityCode: String): List<PublicCompany> =
        companies.filter { it.serviceActive && cityCode in it.cityCodes }
}

/** 乘客首页的状态与操作。 */
class PassengerHomeModel(
    private val orders: OrderRepository,
    private val reference: ReferenceRepository,
    private val companyRepo: CompanyRepository,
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
        val companies = companyRepo.publicCompanies()
        _state.update { it.copy(companies = companies) }
        val list = orders.myOrders()
        val active = list.firstOrNull { !it.status.isTerminal }
        _state.update { it.copy(activeOrder = active, history = list.filter { o -> o.status.isTerminal }) }
        watch(active)
    }

    /** 选择承运公司后加载其价格，用于显示可选车型与预估价。 */
    fun loadFares(companyId: String) {
        if (companyId in _state.value.fares) return
        scope.launch {
            runCatching { companyRepo.fareRules(companyId) }
                .onSuccess { rules -> _state.update { it.copy(fares = it.fares + (companyId to rules)) } }
                .onFailure { e -> _state.update { it.copy(error = e.toUserMessage(strings())) } }
        }
    }

    fun callCar(companyId: String, from: Place, to: Place, vehicleClass: VehicleClass, note: String?) = launchCatching {
        val order = orders.createOrder(
            CreateOrderRequest(
                companyId = companyId,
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
