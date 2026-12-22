package com.transitpulse.admin

import com.transitpulse.core.data.AdminDriverRow
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.model.BookingInput
import com.transitpulse.core.model.City
import com.transitpulse.core.model.Company
import com.transitpulse.core.model.CompanyAdmin
import com.transitpulse.core.model.CompanyStatus
import com.transitpulse.core.model.DriverHrUpdate
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.FareRule
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.PaymentStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.ReportRow
import com.transitpulse.core.model.TripRecordInput
import com.transitpulse.core.model.Vehicle
import com.transitpulse.core.model.VehicleMaintenance
import com.transitpulse.core.model.today
import com.transitpulse.core.presentation.toUserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.plus as plusDate

/** 订单台账与报表的时间范围（按设备时区的自然日）。 */
enum class Period {
    TODAY, TOMORROW, NEXT_7, PAST_7, THIS_MONTH, LAST_MONTH, THIS_YEAR;

    fun range(today: LocalDate = today()): Pair<Instant, Instant> {
        val tz = TimeZone.currentSystemDefault()
        val monthStart = LocalDate(today.year, today.month, 1)
        val (from, to) = when (this) {
            TODAY -> today to today.plusDate(DatePeriod(days = 1))
            TOMORROW -> today.plusDate(DatePeriod(days = 1)) to today.plusDate(DatePeriod(days = 2))
            NEXT_7 -> today to today.plusDate(DatePeriod(days = 7))
            PAST_7 -> today.minus(DatePeriod(days = 7)) to today.plusDate(DatePeriod(days = 1))
            THIS_MONTH -> monthStart to monthStart.plusDate(DatePeriod(months = 1))
            LAST_MONTH -> monthStart.minus(DatePeriod(months = 1)) to monthStart
            THIS_YEAR -> LocalDate(today.year, 1, 1) to LocalDate(today.year + 1, 1, 1)
        }
        return from.atStartOfDayIn(tz) to to.atStartOfDayIn(tz)
    }
}

data class AdminState(
    /** 平台管理员（途脉）：审核入驻、管理订阅。否则为某公司的管理员，只看本公司数据（由 RLS 保证）。 */
    val isPlatform: Boolean,
    val companyId: String?,
    val loading: Boolean = false,
    val cities: List<City> = emptyList(),
    // ---- 订单台账 ----
    val bookings: List<Order> = emptyList(),
    val bookingPeriod: Period = Period.NEXT_7,
    val bookingFilter: OrderStatus? = null,
    // ---- 司机 / 车辆 ----
    val drivers: List<AdminDriverRow> = emptyList(),
    val driverFilter: DriverVerificationStatus? = null,
    val vehicles: List<Vehicle> = emptyList(),
    val maintenance: Map<String, List<VehicleMaintenance>> = emptyMap(),
    /** 未来 7 天已指派的任务（排班与派车冲突提示用）。 */
    val upcoming: List<Order> = emptyList(),
    // ---- 报表 ----
    val reportPeriod: Period = Period.THIS_MONTH,
    val report: List<ReportRow> = emptyList(),
    // ---- 公司 ----
    /** 平台管理员：全部公司；公司管理员：只有自己公司一条。 */
    val companies: List<Company> = emptyList(),
    val companyAdmins: Map<String, List<CompanyAdmin>> = emptyMap(),
    val fareCompanyId: String? = null,
    val fares: List<FareRule> = emptyList(),
    val companiesLoaded: Boolean = false,
    // ---- 首页 ----
    val homeToday: List<Order> = emptyList(),
    val homeMonth: List<ReportRow> = emptyList(),
    val error: String? = null,
) {
    /** 公司管理员所属公司。 */
    val myCompany: Company? get() = if (isPlatform) null else companies.firstOrNull()

    val pendingApplications: List<Company> get() = companies.filter { it.status == CompanyStatus.PENDING }

    fun companyName(id: String?, strings: Strings): String? =
        id?.let { cid -> companies.firstOrNull { it.id == cid }?.name(strings.language) }

    fun driverName(id: String?): String? = id?.let { d -> drivers.firstOrNull { it.id == d }?.name }
    fun plate(id: String?): String? = id?.let { v -> vehicles.firstOrNull { it.id == v }?.plateNumber }

    val visibleBookings: List<Order>
        get() = bookingFilter?.let { f -> bookings.filter { it.status == f } } ?: bookings
}

class AdminModel(
    profile: Profile,
    private val orders: OrderRepository,
    private val driverRepo: DriverRepository,
    private val reference: ReferenceRepository,
    private val companyRepo: CompanyRepository,
    private val fleet: FleetRepository,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _state = MutableStateFlow(AdminState(isPlatform = profile.companyId == null, companyId = profile.companyId))
    val state: StateFlow<AdminState> = _state.asStateFlow()

    private val companyId get() = _state.value.companyId

    fun loadBasics() = launchCatching {
        val cities = reference.activeCities()
        val companies = companyRepo.visibleCompanies()
        _state.update {
            it.copy(cities = cities, companies = companies, companiesLoaded = true,
                fareCompanyId = it.fareCompanyId ?: companies.firstOrNull()?.id)
        }
        if (companies.firstOrNull()?.status == CompanyStatus.ACTIVE || _state.value.isPlatform) {
            loadFleetNow()
        }
    }

    /** 司机、车辆、未来 7 天任务：派车与排班都要用。 */
    fun loadFleet() = launchCatching { loadFleetNow() }

    private suspend fun loadFleetNow() {
        val drivers = driverRepo.listDriversForAdmin(null)
        val vehicles = fleet.vehicles(companyId)
        val (from, to) = Period.NEXT_7.range()
        val upcoming = fleet.bookings(companyId, from, to).filter { it.driverId != null && !it.status.isTerminal }
        _state.update { it.copy(drivers = drivers, vehicles = vehicles, upcoming = upcoming) }
    }

    // ---------- 订单台账 ----------

    fun loadBookings(period: Period = _state.value.bookingPeriod) = launchCatching {
        _state.update { it.copy(bookingPeriod = period) }
        val (from, to) = period.range()
        val list = fleet.bookings(companyId, from, to)
        _state.update { it.copy(bookings = list) }
    }

    fun setBookingFilter(filter: OrderStatus?) = _state.update { it.copy(bookingFilter = filter) }

    fun saveBooking(orderId: String?, input: BookingInput, onDone: () -> Unit, afterSave: suspend (Order) -> Unit = {}) = launchCatching {
        val saved = fleet.saveBooking(orderId, null, input)
        afterSave(saved)
        onDone()
        // 地址解析出坐标与城市（首页订单进度用），失败不影响录单
        runCatching { fleet.syncBookingGeo(saved, strings().language.code) }
        refreshBookings()
    }

    fun assign(order: Order, driverId: String, vehicleId: String) = launchCatching {
        fleet.assign(order.id, driverId, vehicleId)
        refreshBookings()
    }

    fun unassign(order: Order) = launchCatching {
        fleet.unassign(order.id)
        refreshBookings()
    }

    /** 代司机推进状态（补录）。 */
    fun advance(order: Order) = launchCatching {
        val next = OrderStatus.driverNextStep(order.status) ?: return@launchCatching
        orders.advanceStatus(order.id, next)
        refreshBookings()
    }

    fun cancel(order: Order, reason: String) = launchCatching {
        orders.cancelOrder(order.id, reason.ifBlank { strings().adminCancelReason })
        refreshBookings()
    }

    fun setPayment(order: Order, status: PaymentStatus, amount: Double?, method: String?, note: String?) = launchCatching {
        fleet.setPayment(order.id, status, amount, method, note)
        refreshBookings()
    }

    fun saveTrip(order: Order, record: TripRecordInput) = launchCatching {
        fleet.saveTripRecord(order.id, record)
        refreshBookings()
    }

    private suspend fun refreshBookings() {
        val (from, to) = _state.value.bookingPeriod.range()
        val list = fleet.bookings(companyId, from, to)
        _state.update { it.copy(bookings = list) }
        loadFleetNow()
    }

    // ---------- 司机人事 ----------

    fun setDriverFilter(filter: DriverVerificationStatus?) = _state.update { it.copy(driverFilter = filter) }

    fun setVerification(driverId: String, status: DriverVerificationStatus) = launchCatching {
        driverRepo.setVerification(driverId, status)
        loadFleetNow()
    }

    fun setDriverCity(driverId: String, cityCode: String?) = launchCatching {
        driverRepo.setDriverCity(driverId, cityCode)
        loadFleetNow()
    }

    fun saveDriverHr(driverId: String, hr: DriverHrUpdate, onDone: () -> Unit, afterSave: suspend () -> Unit = {}) = launchCatching {
        fleet.updateDriverHr(driverId, hr)
        afterSave()
        onDone()
        loadFleetNow()
    }

    // ---------- 车辆车队 ----------

    fun saveVehicle(form: FleetRepository.VehicleForm, onDone: () -> Unit, afterSave: suspend (Vehicle) -> Unit = {}) = launchCatching {
        afterSave(fleet.saveVehicle(form))
        onDone()
        loadFleetNow()
    }

    fun saveVehicleProfile(vehicleId: String, u: com.transitpulse.core.model.VehicleProfileUpdate, onDone: () -> Unit,
                           afterSave: suspend () -> Unit = {}) = launchCatching {
        fleet.updateVehicleProfile(vehicleId, u)
        afterSave()
        onDone()
        loadFleetNow()
    }

    fun loadMaintenance(vehicleId: String) = launchCatching {
        val list = fleet.maintenance(vehicleId)
        _state.update { it.copy(maintenance = it.maintenance + (vehicleId to list)) }
    }

    fun addMaintenance(record: VehicleMaintenance) = launchCatching {
        fleet.addMaintenance(record)
        val list = fleet.maintenance(record.vehicleId)
        _state.update { it.copy(maintenance = it.maintenance + (record.vehicleId to list)) }
    }

    fun deleteMaintenance(record: VehicleMaintenance) = launchCatching {
        record.id?.let { fleet.deleteMaintenance(it) }
        val list = fleet.maintenance(record.vehicleId)
        _state.update { it.copy(maintenance = it.maintenance + (record.vehicleId to list)) }
    }

    // ---------- 首页 ----------

    /** 首页概览：今日订单、本月营收（按币种合计）、司机在班情况。 */
    fun loadHome() = launchCatching {
        val id = companyId ?: return@launchCatching
        val (from, to) = Period.TODAY.range()
        val today = fleet.bookings(id, from, to)
        val (mFrom, mTo) = Period.THIS_MONTH.range()
        val month = fleet.report(id, mFrom, mTo).filter { it.dimension == "total" }
        _state.update { it.copy(homeToday = today, homeMonth = month) }
        loadFleetNow()
    }

    // ---------- 报表 ----------

    fun loadReport(period: Period = _state.value.reportPeriod) = launchCatching {
        val id = companyId ?: return@launchCatching
        _state.update { it.copy(reportPeriod = period) }
        val (from, to) = period.range()
        val rows = fleet.report(id, from, to)
        _state.update { it.copy(report = rows) }
    }

    // ---------- 入驻申请 ----------

    /** 申请人修改资料并重新提交。 */
    fun resubmit(info: CompanyRepository.ApplicationInfo) = launchCatching {
        companyRepo.resubmitApplication(info)
        loadCompaniesNow()
    }

    /** 平台审核入驻申请。 */
    fun review(companyId: String, approve: Boolean, reason: String?) = launchCatching {
        companyRepo.reviewApplication(companyId, approve, reason)
        loadCompaniesNow()
    }

    // ---------- 公司与订阅（平台管理员） ----------

    fun loadCompanies() = launchCatching { loadCompaniesNow() }

    fun createCompany(input: NewCompanyInput) = launchCatching {
        // 先以“今天到期”创建，再由服务端按月份续费，保证日期计算只有一处
        val created = companyRepo.createCompany(
            CompanyRepository.NewCompany(
                code = input.code.trim().uppercase(),
                nameZh = input.nameZh.trim(),
                nameEn = input.nameEn.trim(),
                licenseNo = input.licenseNo.trim().ifEmpty { null },
                contactPhone = input.contactPhone.trim().ifEmpty { null },
                contactEmail = input.contactEmail.trim().ifEmpty { null },
                subscriptionEndsAt = Clock.System.now(),
            ),
        )
        companyRepo.extendSubscription(created.id, input.months)
        loadCompaniesNow()
    }

    fun extend(companyId: String, months: Int) = launchCatching {
        companyRepo.extendSubscription(companyId, months)
        loadCompaniesNow()
    }

    fun setSuspended(companyId: String, suspended: Boolean) = launchCatching {
        companyRepo.setSuspended(companyId, suspended)
        loadCompaniesNow()
    }

    fun assignAdmin(companyId: String, email: String) = launchCatching {
        companyRepo.assignAdmin(email, companyId)
        loadCompaniesNow()
    }

    fun removeAdmin(userId: String) = launchCatching {
        companyRepo.removeAdmin(userId)
        loadCompaniesNow()
    }

    // ---------- 价格 ----------

    fun loadFares(companyId: String? = _state.value.fareCompanyId) = launchCatching {
        if (companyId == null) return@launchCatching
        _state.update { it.copy(fareCompanyId = companyId) }
        val rules = companyRepo.fareRules(companyId)
        _state.update { it.copy(fares = rules) }
    }

    fun saveFare(rule: FareRule) = launchCatching {
        companyRepo.saveFareRule(rule)
        _state.update { it.copy(fares = companyRepo.fareRules(rule.companyId)) }
    }

    fun deleteFare(rule: FareRule) = launchCatching {
        companyRepo.deleteFareRule(rule)
        _state.update { it.copy(fares = companyRepo.fareRules(rule.companyId)) }
    }

    private suspend fun loadCompaniesNow() {
        val companies = companyRepo.visibleCompanies()
        val admins = if (_state.value.isPlatform) {
            companies.filter { it.status == CompanyStatus.ACTIVE }.associate { it.id to companyRepo.companyAdmins(it.id) }
        } else emptyMap()
        _state.update { it.copy(companies = companies, companyAdmins = admins, companiesLoaded = true) }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun launchCatching(block: suspend () -> Unit) {
        scope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { block() }.onFailure { e -> _state.update { it.copy(error = e.toUserMessage(strings())) } }
            _state.update { it.copy(loading = false) }
        }
    }
}

data class NewCompanyInput(
    val code: String,
    val nameZh: String,
    val nameEn: String,
    val licenseNo: String,
    val contactPhone: String,
    val contactEmail: String,
    val months: Int,
)
