package com.transitpulse.admin

import com.transitpulse.designsystem.CapsuleTextField
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.model.CompanyStatus
import com.transitpulse.core.model.SubscriptionPlan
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
import com.transitpulse.designsystem.FormField
import com.transitpulse.designsystem.LoadingScreen
import com.transitpulse.designsystem.MessageScreen
import com.transitpulse.designsystem.OrderCard
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.SettingsButton
import com.transitpulse.designsystem.ApplicationChecklist
import com.transitpulse.designsystem.PlatformVerificationDialog
import com.transitpulse.designsystem.VerificationNotice
import com.transitpulse.core.i18n.verification
import com.transitpulse.core.i18n.workspace
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.TransitPulseAppShell
import com.transitpulse.designsystem.color
import com.transitpulse.designsystem.strings
import org.koin.compose.koinInject

/** 后台端根界面，所有平台共用。平台管理员（途脉）与运输公司管理员看到的标签页不同。 */
@Composable
fun AdminApp(buildInfo: AppBuildInfo? = null) {
    TransitPulseAppShell(buildInfo = buildInfo, role = UserRole.ADMIN) { profile, session ->
        AdminHome(profile, session)
    }
}

internal enum class AdminTab { BOOKINGS, DRIVERS, VEHICLES, REPORTS, COMPANY, AUDIT, COMPANIES, FARES, SUPPORT, PRIVACY }

@Composable
private fun AdminHome(profile: Profile, session: SessionController) {
    val ordersRepo: OrderRepository = koinInject()
    val driversRepo: DriverRepository = koinInject()
    val reference: ReferenceRepository = koinInject()
    val companyRepo: CompanyRepository = koinInject()
    val fleetRepo: FleetRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val f = t.fleet
    val currentStrings by rememberUpdatedState(t)
    val model = remember { AdminModel(profile, ordersRepo, driversRepo, reference, companyRepo, fleetRepo, scope) { currentStrings } }
    val state by model.state.collectAsState()
    LaunchedEffect(Unit) { model.loadBasics() }

    val myCompany = state.myCompany
    // 运输公司（含审核中）：底部五页（首页 / 讯息 / 订单 / 定位 / 我）
    if (!state.isPlatform && myCompany != null) {
        CompanyWorkspace(profile, session, state, model)
        return
    }
    // 平台管理员在“客服”页回复用户，聊天窗全屏显示
    com.transitpulse.designsystem.chat.ChatHost {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.adminTitle, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        if (state.isPlatform) t.platformAdmin
                        else listOfNotNull(myCompany?.name(t.language), t.compliance.companyRole(profile.companyRole).ifBlank { null }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(profile.fullName ?: t.adminDefaultName, modifier = Modifier.padding(end = 8.dp))
                SettingsButton(session, showCurrency = state.isPlatform)
                TextButton(onClick = session::signOut) { Text(t.signOut) }
            }
            when {
                !state.companiesLoaded -> {
                    ErrorText(state.error)
                    LoadingScreen()
                }
                !state.isPlatform && myCompany == null -> MessageScreen(f.pendingTitle, state.error ?: t.genericError)
                !state.isPlatform && myCompany != null && myCompany.status != CompanyStatus.ACTIVE ->
                    ApplicationScreen(profile, myCompany, state, model)
                else -> AdminTabs(profile, state, model, profile.isCompanyOwner)
            }
        }
    }
}

@Composable
private fun AdminTabs(profile: Profile, state: AdminState, model: AdminModel, isOwner: Boolean) {
    val t = strings
    val f = t.fleet
    val tabs = if (state.isPlatform) {
        listOf(AdminTab.COMPANIES, AdminTab.SUPPORT, AdminTab.BOOKINGS, AdminTab.DRIVERS, AdminTab.FARES, AdminTab.PRIVACY)
    } else {
        listOf(AdminTab.BOOKINGS, AdminTab.DRIVERS, AdminTab.VEHICLES, AdminTab.REPORTS, AdminTab.FARES, AdminTab.COMPANY, AdminTab.AUDIT)
    }
    var tab by remember { mutableStateOf(tabs.first()) }
    LaunchedEffect(tab) {
        when (tab) {
            AdminTab.BOOKINGS -> model.loadBookings()
            AdminTab.DRIVERS, AdminTab.VEHICLES -> model.loadFleet()
            AdminTab.REPORTS -> model.loadReport()
            AdminTab.COMPANIES -> model.loadCompanies()
            AdminTab.FARES -> model.loadFares()
            AdminTab.COMPANY, AdminTab.AUDIT, AdminTab.SUPPORT, AdminTab.PRIVACY -> {}
        }
    }
    state.myCompany?.let { CompanyBanner(it) }
    if (!state.isPlatform) Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { VerificationNotice(profile, state.myCompany) }
    ScrollableTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0), edgePadding = 16.dp) {
        tabs.forEach { tb ->
            Tab(selected = tab == tb, onClick = { tab = tb }, text = {
                Text(
                    when (tb) {
                        AdminTab.BOOKINGS -> f.tabBookings
                        AdminTab.DRIVERS -> f.tabDrivers
                        AdminTab.VEHICLES -> f.tabVehicles
                        AdminTab.REPORTS -> f.tabReports
                        AdminTab.COMPANIES -> t.tabCompanies
                        AdminTab.FARES -> t.tabFares
                        AdminTab.COMPANY -> t.compliance.tabCompany
                        AdminTab.AUDIT -> t.compliance.tabAudit
                        AdminTab.SUPPORT -> com.transitpulse.core.i18n.ChatStrings.of(t.language).supportInbox
                        AdminTab.PRIVACY -> com.transitpulse.core.i18n.PrivacyStrings.of(t.language).tab
                    },
                )
            })
        }
    }
    if (tab == AdminTab.SUPPORT) {
        com.transitpulse.designsystem.chat.MessagesScreen(platform = true)
        return
    }
    if (tab == AdminTab.PRIVACY) {
        com.transitpulse.designsystem.PrivacyAdminScreen()
        return
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 1100.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ErrorText(state.error)
        when (tab) {
            AdminTab.BOOKINGS -> BookingsPanel(state, model)
            AdminTab.DRIVERS -> DriversPanel(state, model)
            AdminTab.VEHICLES -> {
                var adding by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { adding = true }) { Text("+ ${strings.fleet.newVehicle}") }
                VehiclesPanel(state, model, adding) { adding = it }
            }
            AdminTab.REPORTS -> ReportsPanel(state, model)
            AdminTab.COMPANIES -> CompaniesPanel(state, model)
            AdminTab.FARES -> FaresPanel(state, model)
            AdminTab.COMPANY -> state.myCompany?.let { CompanyPanel(it, model, isOwner) }
            AdminTab.AUDIT -> state.myCompany?.let { AuditList(it.id) }
            AdminTab.SUPPORT, AdminTab.PRIVACY -> {}
        }
    }
}

internal fun Company.endDate(): String = subscriptionEndsAt.toString().take(10)

internal fun SubscriptionState.chipColor() = when (this) {
    SubscriptionState.ACTIVE -> BrandColors.Success
    SubscriptionState.EXPIRING_SOON, SubscriptionState.GRACE, SubscriptionState.NOT_APPROVED -> BrandColors.Warning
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
                if (company.plan == SubscriptionPlan.TRIAL) StatusChip(t.fleet.trialPlan, BrandColors.Sky)
                if (company.cancelAtPeriodEnd) StatusChip(t.compliance.cancelledChip, BrandColors.Warning)
                Text(t.companyBanner(s, company.endDate()), style = MaterialTheme.typography.bodySmall)
            }
            Text(t.joinCodeLabel(company.joinCode), fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------------------------------------------------------------------
// 入驻申请：审核中 / 被退回
// ---------------------------------------------------------------------

@Composable
internal fun ApplicationScreen(profile: Profile, company: Company, state: AdminState, model: AdminModel) {
    val t = strings
    val f = t.fleet
    val rejected = company.status == CompanyStatus.REJECTED
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp).widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (rejected) f.rejectedTitle else f.pendingTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusChip(f.companyStatus(company.status), if (rejected) BrandColors.Danger else BrandColors.Warning)
                    }
                    if (rejected) company.rejectReason?.let { Text(f.rejectReason(it), color = MaterialTheme.colorScheme.error) }
                    else Text(f.pendingBody, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { ErrorText(state.error) }
        // 企业资料、K_BIS_INFO、老板 KYC 在认证对话框里填写；自动检测通过后公司回到“待审核”
        item { ApplicationChecklist(profile, company.id, refreshKey = company) }
        item { OutlinedButton(onClick = model::loadCompanies, enabled = !state.loading) { Text(t.refresh) } }
        item { Text(f.disclaimer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

// ---------------------------------------------------------------------
// 公司与订阅（仅平台管理员）
// ---------------------------------------------------------------------

@Composable
private fun CompaniesPanel(state: AdminState, model: AdminModel) {
    val t = strings
    val f = t.fleet
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PlanRequestsPanel(state, model) }
        item { Text(f.applications, style = MaterialTheme.typography.titleMedium) }
        if (state.pendingApplications.isEmpty()) item { Text(f.noApplications, style = MaterialTheme.typography.bodySmall) }
        items(state.pendingApplications, key = { "app-" + it.id }) { company -> ApplicationCard(company, state.loading, model) }
        item { NewCompanyForm(state.loading, model::createCompany) }
        val others = state.companies.filter { it.status != CompanyStatus.PENDING }
        if (others.isEmpty()) item { Text(if (state.loading) t.loading else t.noCompanies) }
        items(others, key = { it.id }) { company ->
            CompanyCard(company, state, model)
        }
    }
}

/** 平台审核入驻申请：通过即开始 14 天试用；退回需写原因。 */
@Composable
private fun ApplicationCard(company: Company, loading: Boolean, model: AdminModel) {
    val t = strings
    val f = t.fleet
    var reason by remember(company.id) { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${company.nameZh} / ${company.nameEn} (${company.code})", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusChip(f.companyStatus(company.status), BrandColors.Warning)
            }
            Text(f.applicantInfo(company.businessRegNo, company.licenseNo, company.address), style = MaterialTheme.typography.bodySmall)
            Text(listOfNotNull(company.contactPhone, company.contactEmail).joinToString("　"), style = MaterialTheme.typography.bodySmall)
            company.createdAt?.let { Text(f.appliedOn(it.toString().take(10)), style = MaterialTheme.typography.labelSmall) }
            var showVerify by remember(company.id) { mutableStateOf(false) }
            OutlinedButton(onClick = { showVerify = true }) { Text(t.verification.verificationReview) }
            if (showVerify) PlatformVerificationDialog(company.id, company.name(t.language)) { showVerify = false; model.loadCompanies() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { model.review(company.id, true, null) }, enabled = !loading) { Text(f.approveTrial(14)) }
                CapsuleTextField(reason, { reason = it }, label = { Text(f.returnReason) }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = { model.review(company.id, false, reason) }, enabled = !loading && reason.isNotBlank()) { Text(f.returnApplication) }
            }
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
            CapsuleTextField(code, { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(8) }, label = { Text(t.companyCode) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CapsuleTextField(nameZh, { nameZh = it }, label = { Text(t.nameZh) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CapsuleTextField(nameEn, { nameEn = it }, label = { Text(t.nameEn) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CapsuleTextField(license, { license = it }, label = { Text(t.licenseNo) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CapsuleTextField(phone, { phone = it }, label = { Text(t.contactPhone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CapsuleTextField(email, { email = it }, label = { Text(t.contactEmail) }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
    var showAudit by remember(company.id) { mutableStateOf(false) }
    var showDocs by remember(company.id) { mutableStateOf(false) }
    var showVerify by remember(company.id) { mutableStateOf(false) }
    var showPlan by remember(company.id) { mutableStateOf(false) }
    if (showPlan) PlatformPlanDialog(company, null, onDismiss = { showPlan = false }) { showPlan = false; model.loadCompanies() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${company.name(t.language)} (${company.code})", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusChip(t.subscriptionState(s), s.chipColor())
                if (company.cancelAtPeriodEnd) StatusChip(t.compliance.cancelledChip, BrandColors.Warning)
            }
            Text(t.subscriptionUntil(company.endDate()) + " · " + t.workspace.tierName(company.tier) +
                // 套餐含优先技术支持：平台处理该公司的问题时优先
                (if (com.transitpulse.core.model.Feature.PRIORITY_SUPPORT in company.tier.features)
                    " · ★ " + com.transitpulse.core.i18n.AdvancedStrings.of(t.language).priorityBadge else ""),
                style = MaterialTheme.typography.bodySmall)
            Text(t.compliance.customerChannelTitle + "：" + t.compliance.customerChannel(company.customerChannel), style = MaterialTheme.typography.bodySmall)
            Text(t.operatorInfo(company.licenseNo, company.contactPhone), style = MaterialTheme.typography.bodySmall)
            Text(t.joinCodeLabel(company.joinCode), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showPlan = true }, enabled = !loading) { Text(t.workspace.planSettings) }
                OutlinedButton(onClick = { model.extend(company.id, 1) }, enabled = !loading) { Text(t.extendMonth) }
                OutlinedButton(onClick = { model.extend(company.id, 12) }, enabled = !loading) { Text(t.extendYear) }
                if (company.suspended) {
                    OutlinedButton(onClick = { model.setSuspended(company.id, false) }, enabled = !loading) { Text(t.resumeCompany) }
                } else {
                    TextButton(onClick = { model.setSuspended(company.id, true) }, enabled = !loading) { Text(t.suspendCompany) }
                }
                TextButton(onClick = { showAudit = true }) { Text(t.compliance.viewAudit) }
                TextButton(onClick = { showDocs = true }) { Text(t.compliance.viewCompanyDocs) }
                TextButton(onClick = { showVerify = true }) { Text(t.verification.verificationReview) }
            }
            if (showVerify) PlatformVerificationDialog(company.id, company.name(t.language)) { showVerify = false }
            if (showAudit) AuditDialog(company) { showAudit = false }
            if (showDocs) CompanyDocsDialog(company) { showDocs = false }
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
                CapsuleTextField(email, { email = it.trim() }, label = { Text(t.adminEmailHint) }, singleLine = true,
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
internal fun FaresPanel(state: AdminState, model: AdminModel) {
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
    CapsuleTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == '.' }) },
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.width(130.dp),
    )
}
