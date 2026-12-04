package com.transitpulse.driver

import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.model.Driver
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.PublicCompany
import com.transitpulse.core.model.TripRecordInput
import com.transitpulse.core.model.Vehicle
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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

data class DriverHomeState(
    val loading: Boolean = false,
    val driver: Driver? = null,
    /** 能看到的公司车辆（常用车辆 + 任务里指派的车辆）。 */
    val vehicles: List<Vehicle> = emptyList(),
    /** 公司指派给我、尚未结束的任务（按用车时间排序）。 */
    val jobs: List<Order> = emptyList(),
    /** 最近 7 天完成的任务。 */
    val recent: List<Order> = emptyList(),
    /** 所属运营公司；为空表示还没加入任何公司。 */
    val company: PublicCompany? = null,
    /** 资料已加载（区分“未加入公司”和“还在加载”）。 */
    val loaded: Boolean = false,
    val error: String? = null,
) {
    fun plate(vehicleId: String?): String? = vehicleId?.let { id -> vehicles.firstOrNull { it.id == id }?.plateNumber }
}

/** 司机首页：只显示公司调度指派给自己的任务；推进行程状态、填写行程记录。 */
class DriverHomeModel(
    private val drivers: DriverRepository,
    private val orders: OrderRepository,
    private val fleet: FleetRepository,
    private val auth: AuthRepository,
    private val companies: CompanyRepository,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _state = MutableStateFlow(DriverHomeState())
    val state: StateFlow<DriverHomeState> = _state.asStateFlow()
    private var pollJob: Job? = null

    fun refresh() = launchCatching { refreshNow() }

    private suspend fun refreshNow() {
        val companyId = auth.currentProfile()?.companyId
        val company = companyId?.let { id -> companies.publicCompanies().firstOrNull { it.id == id } }
        val driver = drivers.myDriverProfile()
        val all = driver?.let { orders.myJobs(it.id) }.orEmpty()
        val weekAgo = Clock.System.now() - 7.days
        val jobs = all.filter { !it.status.isTerminal }
        val recent = all.filter { it.status == OrderStatus.COMPLETED && (it.actualEndAt ?: it.updatedAt ?: weekAgo) >= weekAgo }
            .sortedByDescending { it.actualEndAt ?: it.updatedAt }
        val vehicles = fleet.vehicles(null)
        _state.update { it.copy(driver = driver, vehicles = vehicles, jobs = jobs, recent = recent, company = company, loaded = true) }
        startPolling()
    }

    /** 用邀请码加入 / 更换运营公司；之后由该公司审核。 */
    fun joinCompany(code: String) = launchCatching {
        companies.joinCompany(code)
        refreshNow()
    }

    fun advance(order: Order) = launchCatching {
        val next = OrderStatus.driverNextStep(order.status) ?: return@launchCatching
        orders.advanceStatus(order.id, next)
        refreshNow()
    }

    fun saveTrip(order: Order, record: TripRecordInput) = launchCatching {
        fleet.saveTripRecord(order.id, record)
        refreshNow()
    }

    /** 每 30 秒刷新一次任务列表（调度新派、改派、取消都会反映出来）。 */
    private fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive) {
                delay(30_000)
                runCatching {
                    val driver = _state.value.driver ?: return@runCatching
                    val all = orders.myJobs(driver.id)
                    _state.update { s -> s.copy(jobs = all.filter { !it.status.isTerminal }) }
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
