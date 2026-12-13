package com.transitpulse.driver

import com.transitpulse.designsystem.CapsuleTextField
import com.transitpulse.designsystem.ExpenseForm
import com.transitpulse.core.model.today
import com.transitpulse.core.model.ExpenseStatus
import com.transitpulse.core.model.ExpenseCategory
import com.transitpulse.core.data.OperationsRepository
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableIntStateOf
import com.transitpulse.core.data.LocationRepository
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.i18n.verification
import com.transitpulse.core.model.formatMoney
import com.transitpulse.designsystem.BottomTabScaffold
import com.transitpulse.designsystem.BottomBarSpacer
import com.transitpulse.designsystem.LegalCenterScreen
import com.transitpulse.designsystem.LocationUpdates
import com.transitpulse.designsystem.MenuGroup
import com.transitpulse.designsystem.MenuRow
import com.transitpulse.designsystem.chat.ChatHost
import com.transitpulse.designsystem.chat.MessagesScreen
import com.transitpulse.designsystem.SettingsDialog
import com.transitpulse.designsystem.StatTile
import com.transitpulse.designsystem.TabIcons
import com.transitpulse.designsystem.TabItem
import com.transitpulse.designsystem.VerificationEntry
import com.transitpulse.designsystem.VerificationEntryDialog
import com.transitpulse.designsystem.rememberUnreadCount
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import com.transitpulse.core.data.ComplianceRepository
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.model.CompanyContact
import com.transitpulse.core.model.ExternalLinks
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.documents
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.update.AppBuildInfo
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.BookingCard
import com.transitpulse.designsystem.ExpiryChips
import com.transitpulse.designsystem.TripRecordFields
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.SettingsButton
import com.transitpulse.designsystem.AccessGatePrompts
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.PlatformSwitch
import com.transitpulse.designsystem.LocalAccessGate
import com.transitpulse.designsystem.rememberAccessGate
import com.transitpulse.core.data.VerificationRepository
import com.transitpulse.core.model.MyVerificationStatus
import androidx.compose.runtime.CompositionLocalProvider
import com.transitpulse.designsystem.strings
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.shortText
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.transitpulse.designsystem.TransitPulseAppShell
import com.transitpulse.designsystem.BrandColors
import org.koin.compose.koinInject

/** 司机端根界面，Android / iOS / 桌面预览共用。 */
@Composable
fun DriverApp(buildInfo: AppBuildInfo? = null) {
    TransitPulseAppShell(buildInfo = buildInfo, role = UserRole.DRIVER) { profile, session ->
        DriverHome(profile, session)
    }
}

private enum class DriverTab { HOME, MESSAGES, ORDERS, FINANCE, ME }

@Composable
private fun DriverHome(profile: Profile, session: SessionController) {
    val driversRepo: DriverRepository = koinInject()
    val ordersRepo: OrderRepository = koinInject()
    val fleetRepo: FleetRepository = koinInject()
    val authRepo: AuthRepository = koinInject()
    val companyRepo: CompanyRepository = koinInject()
    val locationRepo: LocationRepository = koinInject()
    val operationsRepo: OperationsRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val w = t.workspace
    val currentStrings by rememberUpdatedState(t)
    val model = remember { DriverHomeModel(driversRepo, ordersRepo, fleetRepo, authRepo, companyRepo, locationRepo, operationsRepo, scope) { currentStrings } }
    val state by model.state.collectAsState()
    LaunchedEffect(Unit) { model.refresh() }
    // 首页数据加载完成后启动动画淡出
    LaunchedEffect(state.loaded) { if (state.loaded) com.transitpulse.designsystem.StartupGate.markReady() }

    // 认证状态：未完成时点功能会弹窗引导去认证（页面本身照常显示）
    val verificationRepo: VerificationRepository = koinInject()
    var myStatus by remember { mutableStateOf<MyVerificationStatus?>(null) }
    var statusKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(statusKey, state.driver?.verificationStatus) { runCatching { verificationRepo.myStatus() }.onSuccess { myStatus = it } }
    var verifyOpen by remember { mutableStateOf<VerificationEntry?>(null) }
    val gate = rememberAccessGate(
        verified = state.company != null && state.driver?.verificationStatus == DriverVerificationStatus.APPROVED &&
            myStatus?.frozen != true && myStatus?.kycValid != false,
        entitlements = null, canSubscribe = false, driver = true,
        onVerify = { verifyOpen = VerificationEntry.KYC },
    )

    // 首次登录：权限页（每台设备一次，之后从“我 → 设置与帮助 → 权限管理”进入）
    var onboardPermissions by remember { mutableStateOf(!com.transitpulse.designsystem.LocalFlags.get(com.transitpulse.designsystem.PERMISSIONS_ONBOARDED)) }
    if (onboardPermissions) {
        com.transitpulse.designsystem.PermissionsScreen(driver = true) {
            com.transitpulse.designsystem.LocalFlags.set(com.transitpulse.designsystem.PERMISSIONS_ONBOARDED, true)
            onboardPermissions = false
        }
        return
    }

    // 上班期间持续上报位置（App 在后台也继续：Android 前台服务、iOS 后台定位）；下班即停止
    var locationDenied by remember { mutableStateOf(false) }
    LocationUpdates(
        active = state.onDuty,
        onFix = { locationDenied = false; model.reportLocation(it.lat, it.lng, it.accuracy, it.speed, it.heading) },
        onDenied = { locationDenied = true },
    )

    var tab by remember { mutableStateOf(DriverTab.HOME) }
    var messagesKey by remember { mutableIntStateOf(0) }
    val unread = rememberUnreadCount(messagesKey)
    val tabs = listOf(
        TabItem(DriverTab.HOME.name, w.tabHome, TabIcons.Home, symbol = "house.fill"),
        TabItem(DriverTab.MESSAGES.name, w.tabMessages, TabIcons.Messages, unread, symbol = "message.fill"),
        TabItem(DriverTab.ORDERS.name, w.tabOrders, TabIcons.Orders, state.jobs.size, symbol = "doc.text.fill"),
        TabItem(DriverTab.FINANCE.name, w.tabFinance, TabIcons.Finance, symbol = "creditcard.fill"),
        TabItem(DriverTab.ME.name, w.tabMe, TabIcons.Me, symbol = "person.crop.circle.fill"),
    )
    CompositionLocalProvider(LocalAccessGate provides gate) {
        ChatHost {
            BottomTabScaffold(tabs, tab.name, { tab = DriverTab.valueOf(it); if (it == DriverTab.MESSAGES.name) messagesKey++ }) {
                when (tab) {
                    DriverTab.HOME -> DriverHomeTab(state, model, locationDenied) { tab = DriverTab.ORDERS }
                    DriverTab.MESSAGES -> MessagesScreen(onChanged = { messagesKey++ })
                    DriverTab.ORDERS -> DriverOrdersTab(state, model)
                    DriverTab.FINANCE -> DriverFinanceTab(state, model)
                    DriverTab.ME -> DriverMeTab(profile, session, state, model)
                }
            }
        }
    }
    AccessGatePrompts(gate)
    verifyOpen?.let { VerificationEntryDialog(it, profile) { verifyOpen = null; statusKey++; model.refresh() } }
}

// ---------------------------------------------------------------------
// 首页：上下班、认证提醒、SOS、今天的任务
// ---------------------------------------------------------------------

@Composable
private fun DriverHomeTab(state: DriverHomeState, model: DriverHomeModel, locationDenied: Boolean, openOrders: () -> Unit) {
    val t = strings
    val f = t.fleet
    val w = t.workspace
    val driver = state.driver
    val company = state.company
    val approved = company != null && driver?.verificationStatus == DriverVerificationStatus.APPROVED
    var showNotifications by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (showNotifications) { com.transitpulse.designsystem.NotificationsScreen(onBack = { showNotifications = false }); return }
    // 右上角铃铛：与讯息页相同的通知入口
    com.transitpulse.designsystem.GlassPage(w.tabHome, actions = {
        com.transitpulse.designsystem.NotificationBell(com.transitpulse.core.i18n.ChatStrings.of(t.language).notifications) { showNotifications = true }
    }) { top ->
    com.transitpulse.designsystem.RefreshableBox({ model.reload() }, Modifier.fillMaxSize(), indicatorTop = top) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ErrorText(state.error) }
        item { DutyCard(state, locationDenied, model) }
        if (company != null) item { EmergencyButton() }
        driver?.let { d -> item { ExpiryChips(d.documents().map { (doc, date) -> f.driverDoc(doc) to date }, onlyWarnings = true) } }

        if (state.loaded && company == null) {
            item { JoinCompanyCard(state.loading, changing = false, onJoin = model::joinCompany) }
        } else if (company != null) {
            if (!company.serviceActive) item { Text(t.companyPaused, color = MaterialTheme.colorScheme.error) }
        }
        // 当前任务：进行中的优先，否则最早一单未上车的
        val current = if (approved) state.jobs.firstOrNull { it.status == OrderStatus.IN_PROGRESS }
            ?: state.jobs.firstOrNull { it.status in setOf(OrderStatus.ASSIGNED, OrderStatus.DRIVER_ARRIVING, OrderStatus.DRIVER_ARRIVED) }
            else null
        if (current != null) {
            item { Text(f.currentTask, style = MaterialTheme.typography.titleMedium) }
            item(key = "current-" + current.id) { CurrentTaskCard(current, state.loading, model) }
        }
        if (company != null && state.shifts.isNotEmpty()) {
            item { Text(w.mySchedule, style = MaterialTheme.typography.titleMedium) }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.shifts.take(7).forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(w.weekday(s.date) + " " + s.date.toString().substring(5) + if (s.date == today()) " · " + w.today else "",
                                    fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Text(listOfNotNull(s.timeText(), state.plate(s.vehicleId)).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        if (approved) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.myJobs, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (state.jobs.size > 3) TextButton(onClick = openOrders) { Text(w.viewAll) }
                }
            }
            if (state.jobs.isEmpty()) item { Text(if (state.loading) t.loading else "${f.noJobs}\n${f.driverWaitHint}", style = MaterialTheme.typography.bodySmall) }
            items(state.jobs.take(3), key = { it.id }) { job -> JobCard(job, state.plate(job.vehicleId), state.loading, model) }
        }
        item { BottomBarSpacer() }
    }
    }
    }
}

@Composable
private fun DutyCard(state: DriverHomeState, locationDenied: Boolean, model: DriverHomeModel) {
    val w = strings.workspace
    val cardColor = if (state.onDuty) BrandColors.Success.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (state.onDuty) w.onDuty else w.offDuty, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (state.onDuty && state.sharingLocation) Text("● " + w.locationSharing, color = BrandColors.Success, style = MaterialTheme.typography.labelMedium)
                }
                val gate = LocalAccessGate.current
                // 下班随时可以；上班要先完成认证
                PlatformSwitch(checked = state.onDuty, enabled = !state.loading, onCheckedChange = { on ->
                    if (on) gate.run { model.setDuty(true) } else model.setDuty(false)
                }, onCard = true)
            }
            Text(w.dutyHint, style = MaterialTheme.typography.bodySmall)
            if (state.onDuty && locationDenied) Text(w.locationDenied, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------------------------------------------------------------
// 订单：进行中的任务 + 历史
// ---------------------------------------------------------------------

@Composable
private fun DriverOrdersTab(state: DriverHomeState, model: DriverHomeModel) {
    val t = strings
    val f = t.fleet
    val w = t.workspace
    var showHistory by remember { mutableStateOf(false) }
    com.transitpulse.designsystem.GlassPage(w.tabOrders) { top ->
        val list = if (showHistory) state.history else state.jobs
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showHistory, onClick = { showHistory = false }, label = { Text("${f.myJobs} ${state.jobs.size}") })
                    FilterChip(selected = showHistory, onClick = { showHistory = true }, label = { Text(w.historyOrders) })
                }
            }
            item { ErrorText(state.error) }
            if (list.isEmpty()) item { Text(if (state.loading) t.loading else if (showHistory) w.noTrips else f.noJobs, style = MaterialTheme.typography.bodySmall) }
            items(list, key = { it.id }) { job -> JobCard(job, state.plate(job.vehicleId), state.loading, model) }
            item { BottomBarSpacer() }
        }
    }
}

// ---------------------------------------------------------------------
// 财务：完成行程的金额与费用（仅供对账参考）
// ---------------------------------------------------------------------

private enum class FinancePeriod { TODAY, WEEK, MONTH }

private fun FinancePeriod.start(): Instant {
    val tz = TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(tz).date
    val from = when (this) {
        FinancePeriod.TODAY -> today
        FinancePeriod.WEEK -> today.minus(DatePeriod(days = today.dayOfWeek.isoDayNumber - 1))
        FinancePeriod.MONTH -> LocalDate(today.year, today.month, 1)
    }
    return from.atStartOfDayIn(tz)
}

@Composable
private fun DriverFinanceTab(state: DriverHomeState, model: DriverHomeModel) {
    val t = strings
    val w = t.workspace
    var period by remember { mutableStateOf(FinancePeriod.MONTH) }
    val from = period.start()
    val trips = state.history.filter { it.status == OrderStatus.COMPLETED && (it.actualEndAt ?: it.updatedAt ?: it.scheduledAt)?.let { d -> d >= from } == true }
    val byCurrency = trips.groupBy { it.currency }
    var claiming by remember { mutableStateOf(false) }
    if (claiming) ExpenseForm(
        categories = ExpenseCategory.claimable, vehicles = null, drivers = null, onDismiss = { claiming = false },
        title = w.newClaim, hint = w.claimHint,
    ) { e -> claiming = false; model.submitClaim(e) }
    com.transitpulse.designsystem.GlassPage(w.financeTitle) { top ->
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FinancePeriod.entries.forEach { p ->
                    FilterChip(selected = period == p, onClick = { period = p }, label = {
                        Text(when (p) { FinancePeriod.TODAY -> w.periodToday; FinancePeriod.WEEK -> w.periodWeek; FinancePeriod.MONTH -> w.periodMonth })
                    })
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(w.tripsDone, trips.size.toString(), Modifier.weight(1f))
                StatTile(w.tripAmount, byCurrency.entries.joinToString("\n") { (c, l) -> formatMoney(l.sumOf { it.amount ?: 0.0 }, c) }.ifBlank { "—" }, Modifier.weight(2f))
            }
        }
        item {
            StatTile(w.tripExpenses, byCurrency.entries.joinToString("　") { (c, l) -> formatMoney(l.sumOf { it.expenses }, c) }.ifBlank { "—" }, Modifier.fillMaxWidth())
        }
        item { Text(w.financeHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (state.company != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(w.myClaims, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { claiming = true }) { Text("+ " + w.newClaim) }
                }
            }
            item { ErrorText(state.error) }
            items(state.claims.take(20), key = { "c-" + it.id }) { c ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(w.categoryName(c.category) + " · " + formatMoney(c.amount, c.currency), fontWeight = FontWeight.SemiBold)
                            Text(listOfNotNull(c.date.toString(), w.expenseStatus(c.status), c.reviewNote).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            c.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
                        }
                        if (c.status == ExpenseStatus.PENDING && c.id != null) TextButton(onClick = { model.withdrawClaim(c.id!!) }) { Text(w.withdraw) }
                    }
                }
            }
        }
        item { Text(w.tripDetails, style = MaterialTheme.typography.titleMedium) }
        if (trips.isEmpty()) item { Text(w.noTrips, style = MaterialTheme.typography.bodySmall) }
        items(trips, key = { "f-" + it.id }) { o ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(o.orderNo, fontWeight = FontWeight.SemiBold)
                        Text((o.actualEndAt ?: o.scheduledAt)?.toLocalDateTime(TimeZone.currentSystemDefault())?.toString()?.replace('T', ' ')?.take(16).orEmpty(),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(listOf(o.pickupAddress, o.dropoffAddress).filter { it.isNotBlank() }.joinToString(" → "), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(o.amount?.let { formatMoney(it, o.currency) } ?: "—", fontWeight = FontWeight.SemiBold)
                        if (o.expenses > 0) Text("− " + formatMoney(o.expenses, o.currency), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item { BottomBarSpacer() }
    }
    }
}

// ---------------------------------------------------------------------
// 我
// ---------------------------------------------------------------------

@Composable
private fun DriverMeTab(profile: Profile, session: SessionController, state: DriverHomeState, model: DriverHomeModel) {
    val t = strings
    val w = t.workspace
    var settings by remember { mutableStateOf(false) }
    var legal by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    var permissions by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var licence by remember { mutableStateOf(false) }
    var verify by remember { mutableStateOf<VerificationEntry?>(null) }
    // 子页面（不显示底部栏）
    if (permissions) { com.transitpulse.designsystem.PermissionsScreen(driver = true) { permissions = false }; return }
    if (settings) { com.transitpulse.designsystem.SettingsScreen(session, showCurrency = false) { settings = false }; return }
    if (blocked) { com.transitpulse.designsystem.chat.BlockedUsersScreen { blocked = false }; return }
    if (details) { com.transitpulse.designsystem.chat.ProfileDetailScreen(profile, onBack = { details = false }, onChanged = session::refreshProfile); return }
    if (legal) { LegalCenterScreen(profile) { legal = false }; return }
    if (privacy) { com.transitpulse.designsystem.PrivacyCenterScreen(profile) { privacy = false }; return }
    if (licence) { MyDriverDetailsScreen(state, model) { licence = false }; return }
    verify?.let { VerificationEntryDialog(it, profile) { verify = null }; return }
    val company = state.company
    com.transitpulse.designsystem.GlassPage(w.tabMe) { top ->
    // 分组不用卡片：行铺满宽度、同组之间用分隔线；只有最上面的个人卡片保留卡片
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            com.transitpulse.designsystem.chat.MeProfileCard(profile, profile.fullName ?: t.driverDefaultName, company?.name(t.language)) { details = true }
            if (company != null) state.driver?.let { VerificationChip(it.verificationStatus) }
        }
        MenuGroup(t.verification.sectionTitle) {
            VerificationEntry.forProfile(profile).forEachIndexed { i, e -> if (i > 0) HorizontalDivider(); MenuRow(e.label(t.verification)) { verify = e } }
            if (state.driver != null) { HorizontalDivider(); MenuRow(t.fleet.myDriverDetails) { licence = true } }
        }
        MenuGroup(w.company) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                if (company == null) JoinCompanyCard(state.loading, changing = false, onJoin = model::joinCompany)
                else if (state.jobs.isEmpty()) ChangeCompany(state.loading, model::joinCompany)
                else Text(t.myCompany(company.name(t.language)), style = MaterialTheme.typography.bodyMedium)
            }
        }
        com.transitpulse.designsystem.chat.ChatPrivacyGroup { blocked = true }
        MenuGroup(w.settingsAndHelp) {
            MenuRow(t.settings) { settings = true }
            HorizontalDivider(); MenuRow(com.transitpulse.core.i18n.PermissionStrings.of(t.language).title) { permissions = true }
            HorizontalDivider(); MenuRow(t.compliance.legalCenter) { legal = true }
            HorizontalDivider(); MenuRow(com.transitpulse.core.i18n.PrivacyStrings.of(t.language).center) { privacy = true }
        }
        var confirmSignOut by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(t.signOut) }
        if (confirmSignOut) PlatformAlert(
            title = t.signOut, message = w.signOutConfirm,
            actions = listOf(
                AlertAction(t.fleet.cancel, AlertAction.Style.CANCEL),
                AlertAction(t.signOut, AlertAction.Style.DESTRUCTIVE) {
                    if (state.onDuty) model.setDuty(false)
                    session.signOut()
                },
            ),
            onDismiss = { confirmSignOut = false },
        )
        BottomBarSpacer()
    }
    }
}

/** 我的驾照与紧急联系人：司机本人填写，公司后台只能查看。 */
@Composable
private fun MyDriverDetailsScreen(state: DriverHomeState, model: DriverHomeModel, onBack: () -> Unit) {
    val t = strings
    val f = t.fleet
    val d = state.driver
    var licenseNo by remember { mutableStateOf(d?.licenseNumber.orEmpty()) }
    var licenseClass by remember { mutableStateOf(d?.licenseClass.orEmpty()) }
    var licenseExpiry by remember { mutableStateOf(d?.licenseExpiry) }
    var psvExpiry by remember { mutableStateOf(d?.psvExpiry) }
    var phone by remember { mutableStateOf(d?.emergencyPhone.orEmpty()) }
    var relation by remember { mutableStateOf(d?.emergencyRelation.orEmpty()) }
    val phoneOk = phone.isBlank() || Regex("^\\+[0-9]{8,15}$").matches(phone.replace(" ", "").replace("-", ""))
    com.transitpulse.designsystem.GlassPage(f.myDriverDetails, onBack) { top ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(f.myDriverDetailsHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            com.transitpulse.designsystem.ErrorText(state.error)
            com.transitpulse.designsystem.FormField(f.licenseNumber, licenseNo, { licenseNo = it.uppercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(30) })
            com.transitpulse.designsystem.FormField(f.licenseType, licenseClass, { licenseClass = it.uppercase().take(30) })
            com.transitpulse.designsystem.DateField(f.licenseExpiry, licenseExpiry, { licenseExpiry = it }, showExpiry = true)
            com.transitpulse.designsystem.DateField(f.psvExpiry, psvExpiry, { psvExpiry = it }, showExpiry = true)
            com.transitpulse.designsystem.FormField(f.emergencyPhone, phone, { phone = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(20) },
                keyboard = androidx.compose.ui.text.input.KeyboardType.Phone)
            Text(f.emergencyPhoneHint, style = MaterialTheme.typography.labelSmall,
                color = if (phoneOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            com.transitpulse.designsystem.FormField(f.emergencyRelation, relation, { relation = it.take(30) })
            com.transitpulse.designsystem.PrimaryButton(t.save, loading = state.loading, enabled = phoneOk, onClick = {
                model.saveMyDriverDetails(com.transitpulse.core.model.MyDriverDetails(
                    licenseNumber = licenseNo, licenseClass = licenseClass, licenseExpiry = licenseExpiry?.toString().orEmpty(),
                    psvExpiry = psvExpiry?.toString().orEmpty(), emergencyPhone = phone.replace(" ", ""), emergencyRelation = relation,
                ), onBack)
            })
            BottomBarSpacer()
        }
    }
}

/**
 * 当前任务卡片：客户、WhatsApp（跳转）、微信号（复制 + 打开微信）、上车 / 目的地（Google Maps / Apple Maps / Waze），
 * 底部横条滑块：未上车 → 任务中 → 已下车。
 */
@Composable
private fun CurrentTaskCard(job: Order, loading: Boolean, model: DriverHomeModel) {
    val t = strings
    val f = t.fleet
    val uri = LocalUriHandler.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var notice by remember(job.id) { mutableStateOf<String?>(null) }
    val onTrip = job.status == OrderStatus.IN_PROGRESS
    val stateColor = if (onTrip) BrandColors.Success else BrandColors.Warning
    fun open(link: String?) { if (link != null) runCatching { uri.openUri(link) } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(job.customerLabel ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(listOfNotNull(job.orderNo, job.scheduledAt?.shortText(), job.flightNo).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusChip(if (onTrip) f.onTrip else f.notBoarded, stateColor)
            }
            job.whatsappNumber?.let { wa ->
                ContactRow("WhatsApp", wa) {
                    ExternalLinks.whatsapp(wa)?.let { link -> TextButton(onClick = { open(link) }) { Text(f.openWhatsapp) } }
                }
            }
            job.customerWechat?.takeIf { it.isNotBlank() }?.let { wx ->
                ContactRow(f.customerWechat, wx) {
                    IconButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(wx)); notice = f.copied }) {
                        Icon(com.transitpulse.designsystem.AppIcons.Copy, contentDescription = f.copy, modifier = Modifier.size(20.dp))
                    }
                    TextButton(onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(wx))
                        notice = f.wechatCopiedHint
                        open(ExternalLinks.WECHAT_APP)
                    }) { Text(f.openWechat) }
                }
            }
            notice?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = BrandColors.Success) }
            HorizontalDivider()
            AddressBlock(f.pickupLabel, job.pickupAddress, job.pickupLat, job.pickupLng, ::open)
            if (job.dropoffAddress.isNotBlank() || job.dropoffLat != null)
                AddressBlock(f.dropoffLabel, job.dropoffAddress, job.dropoffLat, job.dropoffLng, ::open)
            com.transitpulse.designsystem.SlideToConfirm(
                label = if (onTrip) f.slideToFinish else f.slideToStart,
                color = if (onTrip) BrandColors.Danger else BrandColors.Success,
                loading = loading,
                resetKey = job.status,
                onConfirm = { if (onTrip) model.finishTrip(job) else model.startTrip(job) },
            )
        }
    }
}

@Composable
private fun ContactRow(label: String, value: String, actions: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        actions()
    }
}

/** 一个地址 + 三个导航按钮。 */
@Composable
private fun AddressBlock(label: String, address: String, lat: Double?, lng: Double?, open: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(address.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ExternalLinks.MapApp.GOOGLE to "Google Maps", ExternalLinks.MapApp.APPLE to "Apple Maps", ExternalLinks.MapApp.WAZE to "Waze")
                .forEach { (app, name) ->
                    val link = ExternalLinks.navigateWith(app, address, lat, lng)
                    OutlinedButton(onClick = { open(link) }, enabled = link != null,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                        Text(name, style = MaterialTheme.typography.labelMedium)
                    }
                }
        }
    }
}

/** 一条任务：客户、航班、地点、车辆；下一步按钮；行程记录（里程、费用）。 */
@Composable
private fun JobCard(job: Order, plate: String?, loading: Boolean, model: DriverHomeModel) {
    val t = strings
    val f = t.fleet
    var showTrip by remember(job.id) { mutableStateOf(false) }
    val c = t.compliance
    val uri = LocalUriHandler.current
    BookingCard(job, showMoney = false, showInternal = false, vehiclePlate = plate, driverName = null) {
        if (!job.status.isTerminal) {
            // 去上车点之前导航到上车点，乘客上车后导航到目的地
            val toPickup = job.status in setOf(OrderStatus.ASSIGNED, OrderStatus.DRIVER_ARRIVING, OrderStatus.DRIVER_ARRIVED)
            val navLink = if (toPickup) ExternalLinks.navigate(job.pickupAddress, job.pickupLat, job.pickupLng)
                          else ExternalLinks.navigate(job.dropoffAddress, job.dropoffLat, job.dropoffLng)
            val telLink = job.customerPhone?.let { ExternalLinks.tel(it) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (navLink != null) OutlinedButton(onClick = { runCatching { uri.openUri(navLink) } }) {
                    Text(if (toPickup) c.navigatePickup else c.navigateDropoff)
                }
                if (telLink != null) OutlinedButton(onClick = { runCatching { uri.openUri(telLink) } }) { Text(c.callCustomer) }
            }
        }
        val next = OrderStatus.driverNextStep(job.status)
        if (next != null) PrimaryButton(text = t.driverNextStep(next), loading = loading, onClick = { model.advance(job) })
        if (job.status != OrderStatus.ASSIGNED) {
            TextButton(onClick = { showTrip = !showTrip }) { Text(f.tripRecord) }
            if (showTrip) TripRecordFields(job, onSave = { model.saveTrip(job, it); showTrip = false }, saveLabel = t.save)
        }
    }
}

/** 输入运营公司给的邀请码加入公司。 */
@Composable
private fun JoinCompanyCard(loading: Boolean, changing: Boolean, onJoin: (String) -> Unit) {
    val t = strings
    var code by remember { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (changing) t.changeCompany else t.joinCompanyTitle, fontWeight = FontWeight.SemiBold)
            Text(if (changing) t.changeCompanyHint else t.joinCompanyHint, style = MaterialTheme.typography.bodySmall)
            CapsuleTextField(code, { code = it.uppercase() }, label = { Text(t.joinCode) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            PrimaryButton(text = t.join, loading = loading, enabled = code.isNotBlank(), onClick = { onJoin(code) })
        }
    }
}

@Composable
private fun ChangeCompany(loading: Boolean, onJoin: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (open) JoinCompanyCard(loading, changing = true, onJoin = { onJoin(it); open = false })
    else TextButton(onClick = { open = true }) { Text(strings.changeCompany) }
}

/** 紧急求助：一键拨打所属公司电话或 999（手册第 35 号第 6 条）。 */
@Composable
private fun EmergencyButton() {
    val repo: ComplianceRepository = koinInject()
    val uri = LocalUriHandler.current
    val t = strings
    val c = t.compliance
    var open by remember { mutableStateOf(false) }
    var contact by remember { mutableStateOf<CompanyContact?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open && !loaded) {
            contact = runCatching { repo.myCompanyContact() }.getOrNull()
            loaded = true
        }
    }
    Button(
        onClick = { open = true },
        colors = ButtonDefaults.buttonColors(containerColor = BrandColors.Danger, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("SOS · ${c.emergency}", fontWeight = FontWeight.SemiBold) }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(c.emergency) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(c.emergencyHint, style = MaterialTheme.typography.bodySmall)
                val phoneLink = contact?.contactPhone?.let { ExternalLinks.tel(it) }
                when {
                    !loaded -> Text(t.loading)
                    phoneLink != null -> PrimaryButton(
                        text = c.callCompany(contact?.name(t.language).orEmpty()) + "  " + contact?.contactPhone.orEmpty(),
                        onClick = { runCatching { uri.openUri(phoneLink) } },
                    )
                    else -> Text(c.noCompanyPhone, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { ExternalLinks.tel(ExternalLinks.EMERGENCY_MY)?.let { runCatching { uri.openUri(it) } } },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandColors.Danger, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(c.call999) }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(t.close) } },
    )
}

@Composable
private fun VerificationChip(status: DriverVerificationStatus) = StatusChip(
    strings.verification(status),
    when (status) {
        DriverVerificationStatus.PENDING -> BrandColors.Warning
        DriverVerificationStatus.APPROVED -> BrandColors.Success
        DriverVerificationStatus.REJECTED, DriverVerificationStatus.SUSPENDED -> BrandColors.Danger
    },
)
