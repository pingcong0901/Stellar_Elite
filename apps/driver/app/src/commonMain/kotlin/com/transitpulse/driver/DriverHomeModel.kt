package com.transitpulse.driver

import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.model.City
import com.transitpulse.core.model.Driver
import com.transitpulse.core.model.DriverOnlineStatus
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.PublicCompany
import com.transitpulse.core.model.Vehicle
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.presentation.toUserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class DriverHomeState(
    val loading: Boolean = false,
    val driver: Driver? = null,
    val vehicles: List<Vehicle> = emptyList(),
    val activeOrder: Order? = null,
    val pendingOrders: List<Order> = emptyList(),
    val cities: List<City> = emptyList(),
    /** 所属运营公司；为空表示还没加入任何公司。 */
    val company: PublicCompany? = null,
    /** 资料已加载（区分“未加入公司”和“还在加载”）。 */
    val loaded: Boolean = false,
    val error: String? = null,
) {
    val isOnline: Boolean get() = driver?.onlineStatus != null && driver.onlineStatus != DriverOnlineStatus.OFFLINE
}

/** 司机首页：上下线、抢单池、行程推进。 */
class DriverHomeModel(
    private val drivers: DriverRepository,
    private val orders: OrderRepository,
    private val reference: ReferenceRepository,
    private val auth: AuthRepository,
    private val companies: CompanyRepository,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _state = MutableStateFlow(DriverHomeState())
    val state: StateFlow<DriverHomeState> = _state.asStateFlow()
    private var pollJob: Job? = null
    private var watchJob: Job? = null

    fun refresh() = launchCatching {
        if (_state.value.cities.isEmpty()) {
            val cities = reference.activeCities()
            _state.update { it.copy(cities = cities) }
        }
        val companyId = auth.currentProfile()?.companyId
        val company = companyId?.let { id -> companies.publicCompanies().firstOrNull { it.id == id } }
        val driver = drivers.myDriverProfile()
        val vehicles = drivers.myVehicles()
        val active = orders.myOrders(limit = 20).firstOrNull { it.driverId == driver?.id && !it.status.isTerminal }
        _state.update { it.copy(driver = driver, vehicles = vehicles, activeOrder = active, company = company, loaded = true) }
        watch(active)
        syncPolling()
    }

    /** 用邀请码加入 / 更换运营公司；之后由该公司审核。 */
    fun joinCompany(code: String) = launchCatching {
        companies.joinCompany(code)
        refresh()
    }

    fun setOnline(online: Boolean) = launchCatching {
        drivers.setOnlineStatus(if (online) DriverOnlineStatus.ONLINE else DriverOnlineStatus.OFFLINE)
        refresh()
    }

    fun addVehicle(plate: String, brand: String, model: String, color: String?, cls: VehicleClass) = launchCatching {
        drivers.addVehicle(plate, brand, model, color, cls)
        refresh()
    }

    fun accept(order: Order) = launchCatching {
        val vehicle = _state.value.vehicles.firstOrNull { it.isActive && it.vehicleClass == order.vehicleClass }
            ?: error(strings().noMatchingVehicle)
        val accepted = orders.acceptOrder(order.id, vehicle.id)
        _state.update { it.copy(activeOrder = accepted, pendingOrders = emptyList()) }
        refresh()
    }

    fun advance() = launchCatching {
        val order = _state.value.activeOrder ?: return@launchCatching
        val next = OrderStatus.driverNextStep(order.status) ?: return@launchCatching
        val updated = orders.advanceStatus(order.id, next)
        if (updated.status.isTerminal) refresh() else _state.update { it.copy(activeOrder = updated) }
    }

    /** 在线且空闲时每 10 秒刷新一次抢单池。后续可改为订阅 Realtime 新订单。 */
    private fun syncPolling() {
        val s = _state.value
        val shouldPoll = s.driver?.onlineStatus == DriverOnlineStatus.ONLINE && s.activeOrder == null
        if (!shouldPoll) {
            pollJob?.cancel(); pollJob = null
            _state.update { it.copy(pendingOrders = emptyList()) }
            return
        }
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive) {
                runCatching { orders.pendingOrders() }.onSuccess { list -> _state.update { it.copy(pendingOrders = list) } }
                delay(10_000)
            }
        }
    }

    /** 乘客取消时，司机端通过实时订阅立即得知。 */
    private fun watch(order: Order?) {
        watchJob?.cancel()
        if (order == null) return
        watchJob = scope.launch {
            runCatching {
                orders.observeOrder(order.id).collect { updated ->
                    if (updated.status == OrderStatus.CANCELLED) {
                        _state.update { it.copy(error = strings().passengerCancelled(updated.orderNo)) }
                        refresh()
                    } else {
                        _state.update { it.copy(activeOrder = updated) }
                    }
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
