package com.transitpulse.driver

import kotlinx.datetime.plus
import kotlinx.datetime.DatePeriod
import com.transitpulse.core.model.today
import com.transitpulse.core.model.NewExpense
import com.transitpulse.core.model.DriverShift
import com.transitpulse.core.model.CompanyExpense
import com.transitpulse.core.data.OperationsRepository
import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.data.LocationRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.model.Driver
import com.transitpulse.core.model.DriverOnlineStatus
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
    /** 已结束的任务（完成 / 取消），订单页与财务页用。 */
    val history: List<Order> = emptyList(),
    /** 上班中（online / busy）。 */
    val onDuty: Boolean = false,
    /** 最近一次位置上报成功。 */
    val sharingLocation: Boolean = false,
    /** 所属运营公司；为空表示还没加入任何公司。 */
    val company: PublicCompany? = null,
    /** 资料已加载（区分“未加入公司”和“还在加载”）。 */
    val loaded: Boolean = false,
    /** 今天起两周内的班次（公司未开通排班时为空）。 */
    val shifts: List<DriverShift> = emptyList(),
    /** 我提交的报销。 */
    val claims: List<CompanyExpense> = emptyList(),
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
    private val location: LocationRepository,
    private val operations: OperationsRepository,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _state = MutableStateFlow(DriverHomeState())
    val state: StateFlow<DriverHomeState> = _state.asStateFlow()
    private var pollJob: Job? = null

    fun refresh() = launchCatching { refreshNow() }

    /** 下拉刷新。 */
    suspend fun reload() { runCatching { refreshNow() }.onFailure { e -> _state.update { it.copy(error = e.toUserMessage(strings())) } } }

    private suspend fun refreshNow() {
        val companyId = auth.currentProfile()?.companyId
        val company = companyId?.let { id -> companies.publicCompanies().firstOrNull { it.id == id } }
        val driver = drivers.myDriverProfile()
        val all = driver?.let { orders.myJobs(it.id, limit = 500) }.orEmpty()
        val weekAgo = Clock.System.now() - 7.days
        val jobs = all.filter { !it.status.isTerminal }
        val recent = all.filter { it.status == OrderStatus.COMPLETED && (it.actualEndAt ?: it.updatedAt ?: weekAgo) >= weekAgo }
            .sortedByDescending { it.actualEndAt ?: it.updatedAt }
        val vehicles = fleet.vehicles(null)
        val history = all.filter { it.status.isTerminal }.sortedByDescending { it.actualEndAt ?: it.updatedAt ?: it.scheduledAt }
        val onDuty = driver?.onlineStatus?.let { it != DriverOnlineStatus.OFFLINE } ?: false
        // 排班、报销属于套餐模块：读取失败（未开通 / 网络）不影响首页
        val day = today()
        val shifts = if (companyId != null) runCatching { operations.shifts(day, day.plus(DatePeriod(days = 14))) }.getOrDefault(emptyList()) else emptyList()
        val claims = if (companyId != null) runCatching { operations.myClaims() }.getOrDefault(emptyList()) else emptyList()
        _state.update {
            it.copy(driver = driver, vehicles = vehicles, jobs = jobs, recent = recent, history = history, company = company,
                onDuty = onDuty, sharingLocation = it.sharingLocation && onDuty, loaded = true, shifts = shifts, claims = claims)
        }
        startPolling()
    }

    /** 提交报销（公司、类型、状态由数据库决定）。 */
    fun submitClaim(expense: NewExpense) = launchCatching {
        operations.addExpense(expense)
        _state.update { it.copy(claims = operations.myClaims()) }
    }

    /** 撤回还在待审核的报销。 */
    fun withdrawClaim(id: String) = launchCatching {
        operations.deleteExpense(id)
        _state.update { it.copy(claims = operations.myClaims()) }
    }

    /** 用邀请码加入 / 更换运营公司；之后由该公司审核。 */
    /** 本人填写驾照与紧急联系人（公司后台只读）。 */
    fun saveMyDriverDetails(d: com.transitpulse.core.model.MyDriverDetails, onDone: () -> Unit) = launchCatching {
        fleet.updateMyDriverDetails(d)
        refreshNow()
        onDone()
    }

    fun joinCompany(code: String) = launchCatching {
        companies.joinCompany(code)
        refreshNow()
    }

    fun advance(order: Order) = launchCatching {
        val next = OrderStatus.driverNextStep(order.status) ?: return@launchCatching
        orders.advanceStatus(order.id, next)
        refreshNow()
    }

    /** 当前任务滑块：未上车 → 任务中（中间的“出发 / 到达”一起推进）。 */
    fun startTrip(order: Order) = launchCatching {
        orders.startTrip(order.id)
        refreshNow()
    }

    /** 当前任务滑块：任务中 → 已下车（完成）。 */
    fun finishTrip(order: Order) = launchCatching {
        orders.advanceStatus(order.id, OrderStatus.COMPLETED)
        refreshNow()
    }

    fun saveTrip(order: Order, record: TripRecordInput) = launchCatching {
        fleet.saveTripRecord(order.id, record)
        refreshNow()
    }

    /** 上班 / 下班：下班时数据库触发器会清除位置。 */
    fun setDuty(on: Boolean) = launchCatching {
        drivers.setOnlineStatus(if (on) DriverOnlineStatus.ONLINE else DriverOnlineStatus.OFFLINE)
        _state.update { it.copy(onDuty = on, sharingLocation = false) }
    }

    /** 上班时上报位置；未上班、被冻结时数据库返回 false。 */
    fun reportLocation(lat: Double, lng: Double, accuracy: Float?, speed: Float?, heading: Float?) {
        if (!_state.value.onDuty) return
        scope.launch {
            val ok = runCatching { location.report(lat, lng, accuracy, speed, heading) }.getOrDefault(false)
            _state.update { it.copy(sharingLocation = ok) }
        }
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
