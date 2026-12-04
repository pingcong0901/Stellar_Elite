package com.transitpulse.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.AdminDriverRow
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.model.City
import com.transitpulse.core.model.Company
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.FareRule
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.SubscriptionState
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.update.AppBuildInfo
import com.transitpulse.designsystem.BrandColors
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.OrderCard
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.SettingsButton
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.TransitPulseAppShell
import com.transitpulse.designsystem.color
import com.transitpulse.designsystem.strings
import org.koin.compose.koinInject

/** 后台端根界面，所有平台共用。平台管理员（途脉）与公司管理员看到的标签页不同。 */
@Composable
fun AdminApp(buildInfo: AppBuildInfo? = null) {
    TransitPulseAppShell(buildInfo = buildInfo, role = UserRole.ADMIN, appTitle = { it.adminTitle }, appSubtitle = { it.adminTagline }) { profile, session ->
        AdminHome(profile, session)
    }
}

private enum class AdminTab { ORDERS, DRIVERS, COMPANIES, FARES }

@Composable
private fun AdminHome(profile: Profile, session: SessionController) {
    val ordersRepo: OrderRepository = koinInject()
    val driversRepo: DriverRepository = koinInject()
    val reference: ReferenceRepository = koinInject()
    val companyRepo: CompanyRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val currentStrings by rememberUpdatedState(t)
    val model = remember { AdminModel(profile, ordersRepo, driversRepo, reference, companyRepo, scope) { currentStrings } }
    val state by model.state.collectAsState()
    val tabs = if (state.isPlatform) AdminTab.entries else listOf(AdminTab.ORDERS, AdminTab.DRIVERS, AdminTab.FARES)
    var tab by remember { mutableStateOf(AdminTab.ORDERS) }

    LaunchedEffect(Unit) { model.loadBasics() }
    LaunchedEffect(tab) {
        when (tab) {
            AdminTab.ORDERS -> model.loadOrders()
            AdminTab.DRIVERS -> model.loadDrivers()
            AdminTab.COMPANIES -> model.loadCompanies()
            AdminTab.FARES -> model.loadFares()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.adminTitle, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Text(
                    if (state.isPlatform) t.platformAdmin else state.myCompany?.name(t.language).orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(profile.fullName ?: t.adminDefaultName, modifier = Modifier.padding(end = 8.dp))
            SettingsButton(session)
            TextButton(onClick = session::signOut) { Text(t.signOut) }
        }
        state.myCompany?.let { CompanyBanner(it) }
        ScrollableTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0), edgePadding = 16.dp) {
            tabs.forEach { tb ->
                Tab(selected = tab == tb, onClick = { tab = tb }, text = {
                    Text(
                        when (tb) {
                            AdminTab.ORDERS -> t.tabOrders
                            AdminTab.DRIVERS -> t.tabDrivers
                            AdminTab.COMPANIES -> t.tabCompanies
                            AdminTab.FARES -> t.tabFares
                        },
                    )
                })
            }
        }
        Column(Modifier.padding(16.dp).widthIn(max = 960.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ErrorText(state.error)
            when (tab) {
                AdminTab.ORDERS -> OrdersPanel(state, model)
                AdminTab.DRIVERS -> DriversPanel(state, model)
                AdminTab.COMPANIES -> CompaniesPanel(state, model)
                AdminTab.FARES -> FaresPanel(state, model)
            }
        }
    }
}

private fun Company.endDate(): String = subscriptionEndsAt.toString().take(10)

@Composable
private fun SubscriptionState.chipColor() = when (this) {
    SubscriptionState.ACTIVE -> BrandColors.Success
    SubscriptionState.EXPIRING_SOON, SubscriptionState.GRACE -> BrandColors.Warning
    SubscriptionState.EXPIRED, SubscriptionState.SUSPENDED -> BrandColors.Danger
}

/** 公司管理员顶部：服务期状态与司机邀请码。 */
@Composable
private fun CompanyBanner(company: Company) {
    val t = strings
    val s = company.subscriptionState()
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(t.subscriptionState(s), s.chipColor())
                Text(t.companyBanner(s, company.endDate()), style = MaterialTheme.typography.bodySmall)
            }
            Text(t.joinCodeLabel(company.joinCode), fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------------------------------------------------------------------
// 订单
// ---------------------------------------------------------------------

@Composable
private fun OrdersPanel(state: AdminState, model: AdminModel) {
    val t = strings
    if (state.cities.size > 1) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = state.cityFilter == null, onClick = { model.loadOrders(city = null) }, label = { Text(t.all) })
            state.cities.forEach { c ->
                FilterChip(selected = state.cityFilter == c.code, onClick = { model.loadOrders(city = c.code) }, label = { Text("${c.name(t.language)} · ${c.currency.name}") })
            }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = state.orderFilter == null, onClick = { model.loadOrders(filter = null) }, label = { Text(t.all) })
        OrderStatus.entries.forEach { s ->
            FilterChip(selected = state.orderFilter == s, onClick = { model.loadOrders(filter = s) }, label = { Text(t.status(s)) })
        }
        OutlinedButton(onClick = { model.loadOrders() }, enabled = !state.loading) { Text(t.refresh) }
    }
    if (state.orderFilter == null && state.orders.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            state.orderCounts.forEach { (s, n) -> Text("${t.status(s)} $n", color = s.color(), fontWeight = FontWeight.SemiBold) }
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.orders.isEmpty()) item { Text(if (state.loading) t.loading else t.noOrders) }
        items(state.orders, key = { it.id }) { order ->
            OrderCard(order, carrierName = if (state.isPlatform) state.companyName(order.companyId, t) else null) {
                if (order.status.isCancellable) {
                    OutlinedButton(onClick = { model.cancelOrder(order) }, enabled = !state.loading) { Text(t.adminCancel) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------
// 司机
// ---------------------------------------------------------------------

@Composable
private fun DriversPanel(state: AdminState, model: AdminModel) {
    val t = strings
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DriverVerificationStatus.entries.forEach { s ->
            FilterChip(selected = state.driverFilter == s, onClick = { model.loadDrivers(s) }, label = { Text(t.adminVerification(s)) })
        }
        FilterChip(selected = state.driverFilter == null, onClick = { model.loadDrivers(null) }, label = { Text(t.all) })
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.drivers.isEmpty()) item { Text(if (state.loading) t.loading else t.noDrivers) }
        items(state.drivers, key = { it.id }) { driver ->
            DriverRow(driver, if (state.isPlatform) state.companyName(driver.profile?.companyId, t) else null, state.cities, state.loading, model)
        }
    }
}

@Composable
private fun DriverRow(driver: AdminDriverRow, companyName: String?, cities: List<City>, loading: Boolean, model: AdminModel) {
    val t = strings
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(driver.profile?.fullName ?: t.unnamed, fontWeight = FontWeight.SemiBold)
                companyName?.let { Text(t.carrier(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary) }
                Text(t.driverContact(driver.profile?.phone, driver.licenseNumber), style = MaterialTheme.typography.bodySmall)
                Text(t.driverState(driver.verificationStatus, driver.onlineStatus), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = driver.cityCode == null, enabled = !loading, onClick = { model.setDriverCity(driver.id, null) }, label = { Text(t.unassignedCity) })
                    cities.forEach { c ->
                        FilterChip(selected = driver.cityCode == c.code, enabled = !loading, onClick = { model.setDriverCity(driver.id, c.code) }, label = { Text(c.name(t.language)) })
                    }
                }
            }
            when (driver.verificationStatus) {
                DriverVerificationStatus.PENDING, DriverVerificationStatus.REJECTED -> {
                    OutlinedButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.APPROVED) }, enabled = !loading) { Text(t.approve) }
                    if (driver.verificationStatus == DriverVerificationStatus.PENDING) {
                        TextButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.REJECTED) }, enabled = !loading) { Text(t.reject) }
                    }
                }
                DriverVerificationStatus.APPROVED ->
                    TextButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.SUSPENDED) }, enabled = !loading) { Text(t.suspend) }
                DriverVerificationStatus.SUSPENDED ->
                    OutlinedButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.APPROVED) }, enabled = !loading) { Text(t.restore) }
            }
        }
    }
}

// ---------------------------------------------------------------------
// 公司与订阅（仅平台管理员）
// ---------------------------------------------------------------------

@Composable
private fun CompaniesPanel(state: AdminState, model: AdminModel) {
    val t = strings
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { NewCompanyForm(state.loading, model::createCompany) }
        if (state.companies.isEmpty()) item { Text(if (state.loading) t.loading else t.noCompanies) }
        items(state.companies, key = { it.id }) { company ->
            CompanyCard(company, state, model)
        }
    }
}

@Composable
private fun NewCompanyForm(loading: Boolean, onCreate: (NewCompanyInput) -> Unit) {
    val t = strings
    var open by remember { mutableStateOf(false) }
    if (!open) {
        OutlinedButton(onClick = { open = true }) { Text(t.newCompany) }
        return
    }
    var code by remember { mutableStateOf("") }
    var nameZh by remember { mutableStateOf("") }
    var nameEn by remember { mutableStateOf("") }
    var license by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var months by remember { mutableStateOf(1) }
    val codeOk = Regex("^[A-Z0-9]{2,8}$").matches(code)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t.newCompany, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(code, { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(8) }, label = { Text(t.companyCode) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(nameZh, { nameZh = it }, label = { Text(t.nameZh) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(nameEn, { nameEn = it }, label = { Text(t.nameEn) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(license, { license = it }, label = { Text(t.licenseNo) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it }, label = { Text(t.contactPhone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(email, { email = it }, label = { Text(t.contactEmail) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.initialTerm)
                FilterChip(selected = months == 1, onClick = { months = 1 }, label = { Text(t.oneMonth) })
                FilterChip(selected = months == 12, onClick = { months = 12 }, label = { Text(t.oneYear) })
            }
            PrimaryButton(
                text = t.create,
                loading = loading,
                enabled = codeOk && nameZh.isNotBlank() && nameEn.isNotBlank(),
                onClick = {
                    onCreate(NewCompanyInput(code, nameZh, nameEn, license, phone, email, months))
                    open = false
                },
            )
        }
    }
}

@Composable
private fun CompanyCard(company: Company, state: AdminState, model: AdminModel) {
    val t = strings
    val s = company.subscriptionState()
    val loading = state.loading
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${company.name(t.language)} (${company.code})", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusChip(t.subscriptionState(s), s.chipColor())
            }
            Text(t.subscriptionUntil(company.endDate()), style = MaterialTheme.typography.bodySmall)
            Text(t.operatorInfo(company.licenseNo, company.contactPhone), style = MaterialTheme.typography.bodySmall)
            Text(t.joinCodeLabel(company.joinCode), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { model.extend(company.id, 1) }, enabled = !loading) { Text(t.extendMonth) }
                OutlinedButton(onClick = { model.extend(company.id, 12) }, enabled = !loading) { Text(t.extendYear) }
                if (company.suspended) {
                    OutlinedButton(onClick = { model.setSuspended(company.id, false) }, enabled = !loading) { Text(t.resumeCompany) }
                } else {
                    TextButton(onClick = { model.setSuspended(company.id, true) }, enabled = !loading) { Text(t.suspendCompany) }
                }
            }
            Text(t.companyAdmins, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            val admins = state.companyAdmins[company.id].orEmpty()
            if (admins.isEmpty()) Text(t.noAdmins, style = MaterialTheme.typography.bodySmall)
            admins.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(listOfNotNull(a.fullName, a.phone).joinToString("　").ifEmpty { t.unnamed }, modifier = Modifier.weight(1f))
                    TextButton(onClick = { model.removeAdmin(a.id) }, enabled = !loading) { Text(t.remove) }
                }
            }
            var email by remember(company.id) { mutableStateOf("") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(email, { email = it.trim() }, label = { Text(t.adminEmailHint) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { model.assignAdmin(company.id, email); email = "" }, enabled = !loading && "@" in email) { Text(t.makeAdmin) }
            }
        }
    }
}

// ---------------------------------------------------------------------
// 价格（平台管理员可选公司；公司管理员只改本公司）
// ---------------------------------------------------------------------

@Composable
private fun FaresPanel(state: AdminState, model: AdminModel) {
    val t = strings
    val companyId = state.fareCompanyId
    if (state.isPlatform && state.companies.size > 1) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.companies.forEach { c ->
                FilterChip(selected = companyId == c.id, onClick = { model.loadFares(c.id) }, label = { Text(c.name(t.language)) })
            }
        }
    }
    if (companyId == null) {
        Text(if (state.loading) t.loading else t.noCompanies)
        return
    }
    Text(t.faresHint, style = MaterialTheme.typography.bodySmall)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.cities.forEach { city ->
            item(key = "h-${city.code}") {
                Text("${city.name(t.language)} · ${city.currency.name}", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            }
            VehicleClass.entries.forEach { cls ->
                val rule = state.fares.firstOrNull { it.cityCode == city.code && it.vehicleClass == cls }
                item(key = "$companyId-${city.code}-${cls.name}") {
                    FareRow(companyId, city, cls, rule, state.loading, model::saveFare, model::deleteFare)
                }
            }
        }
    }
}

@Composable
private fun FareRow(
    companyId: String,
    city: City,
    cls: VehicleClass,
    rule: FareRule?,
    loading: Boolean,
    onSave: (FareRule) -> Unit,
    onDelete: (FareRule) -> Unit,
) {
    val t = strings
    var editing by remember(rule) { mutableStateOf(false) }
    var base by remember(rule) { mutableStateOf(rule?.baseFare?.toString() ?: "") }
    var perKm by remember(rule) { mutableStateOf(rule?.perKm?.toString() ?: "") }
    var perMin by remember(rule) { mutableStateOf(rule?.perMinute?.toString() ?: "0") }
    var minimum by remember(rule) { mutableStateOf(rule?.minimumFare?.toString() ?: "0") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.vehicleClass(cls), fontWeight = FontWeight.SemiBold, modifier = Modifier.width(120.dp))
                Text(
                    rule?.let { "${t.baseFare} ${it.baseFare} · ${t.perKm} ${it.perKm} · ${t.perMinute} ${it.perMinute} · ${t.minimumFare} ${it.minimumFare}" }
                        ?: t.notOffered,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                if (!editing) TextButton(onClick = { editing = true }, enabled = !loading) { Text(if (rule == null) t.enable else t.edit) }
                if (rule != null && !editing) TextButton(onClick = { onDelete(rule) }, enabled = !loading) { Text(t.disable) }
            }
            if (editing) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyField(t.baseFare, base) { base = it }
                    MoneyField(t.perKm, perKm) { perKm = it }
                    MoneyField(t.perMinute, perMin) { perMin = it }
                    MoneyField(t.minimumFare, minimum) { minimum = it }
                }
                val parsed = listOf(base, perKm, perMin, minimum).map { it.toDoubleOrNull() }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !loading && parsed.all { it != null && it >= 0 },
                        onClick = {
                            onSave(FareRule(companyId, city.code, cls, parsed[0]!!, parsed[1]!!, parsed[2]!!, parsed[3]!!))
                            editing = false
                        },
                    ) { Text(t.save) }
                    TextButton(onClick = { editing = false }) { Text(t.close) }
                }
            }
        }
    }
}

@Composable
private fun MoneyField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == '.' }) },
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.width(130.dp),
    )
}
