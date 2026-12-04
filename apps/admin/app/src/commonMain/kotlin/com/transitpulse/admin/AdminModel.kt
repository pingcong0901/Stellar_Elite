package com.transitpulse.admin

import com.transitpulse.core.data.AdminDriverRow
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.model.City
import com.transitpulse.core.model.Company
import com.transitpulse.core.model.CompanyAdmin
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.FareRule
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.presentation.toUserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

data class AdminState(
    /** 平台管理员（途脉）：管理所有公司与订阅。否则为某公司的管理员，只看本公司数据（由 RLS 保证）。 */
    val isPlatform: Boolean,
    val loading: Boolean = false,
    val orders: List<Order> = emptyList(),
    val orderFilter: OrderStatus? = null,
    val cityFilter: String? = null,
    val cities: List<City> = emptyList(),
    val drivers: List<AdminDriverRow> = emptyList(),
    val driverFilter: DriverVerificationStatus? = DriverVerificationStatus.PENDING,
    /** 平台管理员：全部公司；公司管理员：只有自己公司一条。 */
    val companies: List<Company> = emptyList(),
    val companyAdmins: Map<String, List<CompanyAdmin>> = emptyMap(),
    val fareCompanyId: String? = null,
    val fares: List<FareRule> = emptyList(),
    val error: String? = null,
) {
    /** 当前列表内各状态订单数，用于顶部概览。 */
    val orderCounts: Map<OrderStatus, Int> get() = orders.groupingBy { it.status }.eachCount()

    /** 公司管理员所属公司。 */
    val myCompany: Company? get() = if (isPlatform) null else companies.firstOrNull()

    fun companyName(id: String?, strings: Strings): String? =
        id?.let { cid -> companies.firstOrNull { it.id == cid }?.name(strings.language) }
}

class AdminModel(
    profile: Profile,
    private val orders: OrderRepository,
    private val drivers: DriverRepository,
    private val reference: ReferenceRepository,
    private val companyRepo: CompanyRepository,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _state = MutableStateFlow(AdminState(isPlatform = profile.companyId == null))
    val state: StateFlow<AdminState> = _state.asStateFlow()

    fun loadBasics() = launchCatching {
        val cities = reference.activeCities()
        val companies = companyRepo.visibleCompanies()
        _state.update {
            it.copy(cities = cities, companies = companies, fareCompanyId = it.fareCompanyId ?: companies.firstOrNull()?.id)
        }
    }

    // ---------- 订单 ----------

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

    // ---------- 司机 ----------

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
        val admins = if (_state.value.isPlatform) companies.associate { it.id to companyRepo.companyAdmins(it.id) } else emptyMap()
        _state.update { it.copy(companies = companies, companyAdmins = admins) }
    }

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
