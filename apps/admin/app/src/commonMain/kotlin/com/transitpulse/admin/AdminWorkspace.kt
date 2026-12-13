package com.transitpulse.admin

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.transitpulse.designsystem.CapsuleTextField
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material3.Surface
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.transitpulse.designsystem.AutoRefresh
import com.transitpulse.designsystem.GeoFix
import com.transitpulse.designsystem.RefreshableBox
import com.transitpulse.designsystem.LocationUpdates
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.AccessGatePrompts
import com.transitpulse.designsystem.rememberAccessGate
import com.transitpulse.designsystem.LocalAccessGate
import com.transitpulse.core.model.Feature
import com.transitpulse.core.i18n.advanced
import com.transitpulse.core.model.VerificationStatus
import com.transitpulse.core.model.MyVerificationStatus
import com.transitpulse.core.data.VerificationRepository
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.LocationRepository
import com.transitpulse.core.data.MessageRepository
import com.transitpulse.core.data.SubscriptionRepository
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.i18n.verification
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.model.Company
import com.transitpulse.core.model.CompanyStatus
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.DriverLocation
import com.transitpulse.core.model.DriverOnlineStatus
import com.transitpulse.core.model.Entitlements
import com.transitpulse.core.model.ExpiryAlert
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.RequestStatus
import com.transitpulse.core.model.SubscriptionRequest
import com.transitpulse.core.model.SubscriptionSelection
import com.transitpulse.core.model.Tier
import com.transitpulse.core.model.formatMoney
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.AlertRow
import com.transitpulse.designsystem.ApplicationChecklist
import com.transitpulse.designsystem.BottomTabScaffold
import com.transitpulse.designsystem.BottomBarSpacer
import com.transitpulse.designsystem.BrandColors
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.FormField
import com.transitpulse.designsystem.FullScreenDialog
import com.transitpulse.designsystem.LegalCenterScreen
import com.transitpulse.designsystem.LocalEntitlements
import com.transitpulse.designsystem.LocalBottomBarInset
import com.transitpulse.designsystem.MenuGroup
import com.transitpulse.designsystem.MenuRow
import com.transitpulse.designsystem.chat.ChatHost
import com.transitpulse.designsystem.chat.MessagesScreen
import com.transitpulse.designsystem.OrderCard
import com.transitpulse.designsystem.PlanPickerDialog
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.SectionTitle
import com.transitpulse.designsystem.SelectionSummary
import com.transitpulse.designsystem.SettingsDialog
import com.transitpulse.designsystem.TripProgressCard
import com.transitpulse.designsystem.NotificationsScreen
import com.transitpulse.designsystem.PlatformIconButton
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.core.i18n.chat
import com.transitpulse.designsystem.StatTile
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.SubscriptionScreen
import com.transitpulse.designsystem.TabIcons
import com.transitpulse.designsystem.TabItem
import com.transitpulse.designsystem.UsageRow
import com.transitpulse.designsystem.VerificationEntry
import com.transitpulse.designsystem.VerificationEntryDialog
import com.transitpulse.designsystem.VerificationNotice
import com.transitpulse.designsystem.rememberUnreadCount
import com.transitpulse.designsystem.rm
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.time.Clock

// =====================================================================
// 运输公司后台：底部五页（首页 / 讯息 / 订单 / 定位 / 我）
// =====================================================================

private enum class WsTab { HOME, MESSAGES, ORDERS, LOCATION, ME }

/** 首页或“我”打开的二级页面。 */
private enum class SubPage { DRIVERS, VEHICLES, REPORTS, FARES, AUDIT, COMPANY, SUBSCRIPTION, SCHEDULE, EXPENSES, DEPARTMENTS, BRANCHES, FINANCE, API }

@Composable
internal fun CompanyWorkspace(profile: Profile, session: SessionController, state: AdminState, model: AdminModel) {
    val subRepo: SubscriptionRepository = koinInject()
    val w = strings.workspace
    var entitlements by remember { mutableStateOf<Entitlements?>(null) }
    var entKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(entKey) { runCatching { subRepo.entitlements() }.onSuccess { entitlements = it } }
    var tab by remember { mutableStateOf(WsTab.HOME) }
    var sub by remember { mutableStateOf<SubPage?>(null) }
    var messagesKey by remember { mutableIntStateOf(0) }
    val unread = rememberUnreadCount(messagesKey)
    val tabs = listOf(
        TabItem(WsTab.HOME.name, w.tabHome, TabIcons.Home, symbol = "house.fill"),
        TabItem(WsTab.MESSAGES.name, w.tabMessages, TabIcons.Messages, unread, symbol = "message.fill"),
        TabItem(WsTab.ORDERS.name, w.tabOrders, TabIcons.Orders, state.homeToday.count { it.status == OrderStatus.PENDING }, symbol = "doc.text.fill"),
        TabItem(WsTab.LOCATION.name, w.tabLocation, TabIcons.Location, symbol = "location.fill"),
        TabItem(WsTab.ME.name, w.tabMe, TabIcons.Me, symbol = "person.crop.circle.fill"),
    )
    val company = state.myCompany ?: return
    // 首次登录：权限页（每台设备一次，之后从“我 → 设置与帮助 → 权限管理”进入）
    var onboardPermissions by remember { mutableStateOf(!com.transitpulse.designsystem.LocalFlags.get(com.transitpulse.designsystem.PERMISSIONS_ONBOARDED)) }
    if (onboardPermissions) {
        com.transitpulse.designsystem.PermissionsScreen(driver = false) {
            com.transitpulse.designsystem.LocalFlags.set(com.transitpulse.designsystem.PERMISSIONS_ONBOARDED, true)
            onboardPermissions = false
        }
        return
    }
    val active = company.status == CompanyStatus.ACTIVE
    // 认证状态：决定点功能时是否弹“尚未完成认证”
    val verificationRepo: VerificationRepository = koinInject()
    var myStatus by remember { mutableStateOf<MyVerificationStatus?>(null) }
    var statusKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(statusKey, company.status) { runCatching { verificationRepo.myStatus() }.onSuccess { myStatus = it } }
    val verified = active && myStatus?.frozen != true && myStatus?.companyVerificationOk != false
    val verifyEntry = when {
        !profile.isCompanyOwner -> VerificationEntry.KYC
        myStatus?.companyProfileStatus != VerificationStatus.VERIFIED -> VerificationEntry.COMPANY_PROFILE
        myStatus?.kycValid != true -> VerificationEntry.KYC
        else -> VerificationEntry.COMPANY_PROFILE
    }
    var verifyOpen by remember { mutableStateOf<VerificationEntry?>(null) }
    val gate = rememberAccessGate(
        verified = verified, entitlements = entitlements, canSubscribe = profile.isCompanyOwner,
        pendingReview = company.status == CompanyStatus.PENDING && myStatus?.companyProfileStatus == VerificationStatus.VERIFIED &&
            myStatus?.kycValid == true,
        onVerify = { verifyOpen = verifyEntry }, onSubscribe = { sub = SubPage.SUBSCRIPTION },
    )
    // 二级页面入口：资料、订阅、日志随时可看；其余功能要先完成认证，套餐模块还要看订阅
    val open: (SubPage) -> Unit = { p ->
        when (p) {
            SubPage.COMPANY, SubPage.SUBSCRIPTION, SubPage.AUDIT -> sub = p
            SubPage.SCHEDULE -> gate.run(Feature.DRIVER_SCHEDULE) { sub = p }
            SubPage.EXPENSES -> gate.run(Feature.FINANCE_LEDGER) { sub = p }
            SubPage.DEPARTMENTS -> gate.run(Feature.DEPARTMENTS) { sub = p }
            SubPage.BRANCHES -> gate.run(Feature.BRANCHES) { sub = p }
            SubPage.FINANCE -> gate.run(Feature.ADVANCED_FINANCE) { sub = p }
            SubPage.API -> gate.run(Feature.API) { sub = p }
            else -> gate.run { sub = p }
        }
    }
    CompositionLocalProvider(LocalEntitlements provides entitlements, LocalAccessGate provides gate) {
        ChatHost {
            BottomTabScaffold(tabs, tab.name, { tab = WsTab.valueOf(it); sub = null; if (it == WsTab.MESSAGES.name) messagesKey++ }) {
                val page = sub
                if (page != null) {
                    SubPageScreen(page, profile, company, state, model) { sub = null; entKey++ }
                } else when (tab) {
                    WsTab.HOME -> HomeTab(profile, state, model, open = open, openOrders = { tab = WsTab.ORDERS })
                    WsTab.MESSAGES -> MessagesScreen(onChanged = { messagesKey++ })
                    WsTab.ORDERS -> OrdersTab(state, model)
                    WsTab.LOCATION -> LocationTab()
                    WsTab.ME -> MeTab(profile, session, company, open = open)
                }
            }
        }
        AccessGatePrompts(gate)
        verifyOpen?.let { VerificationEntryDialog(it, profile) { verifyOpen = null; statusKey++; model.loadCompanies() } }
    }
}

@Composable
private fun SubPageScreen(page: SubPage, profile: Profile, company: Company, state: AdminState, model: AdminModel, onBack: () -> Unit) {
    val t = strings
    val f = t.fleet
    if (page == SubPage.SUBSCRIPTION) {
        SubscriptionScreen(profile.isCompanyOwner, onBack, company = company, onCompanyChanged = { model.loadCompanies() })
        return
    }
    LaunchedEffect(page) {
        when (page) {
            SubPage.DRIVERS, SubPage.VEHICLES, SubPage.SCHEDULE, SubPage.EXPENSES, SubPage.DEPARTMENTS, SubPage.BRANCHES -> model.loadFleet()
            SubPage.REPORTS -> model.loadReport()
            SubPage.FARES -> model.loadFares()
            else -> {}
        }
    }
    val title = when (page) {
        SubPage.DRIVERS -> f.tabDrivers
        SubPage.VEHICLES -> f.tabVehicles
        SubPage.REPORTS -> f.tabReports
        SubPage.FARES -> t.tabFares
        SubPage.AUDIT -> t.compliance.tabAudit
        SubPage.COMPANY -> t.workspace.companyCenter
        SubPage.SUBSCRIPTION -> t.workspace.subscription
        SubPage.SCHEDULE -> t.workspace.schedule
        SubPage.EXPENSES -> t.workspace.expenses
        SubPage.DEPARTMENTS -> t.advanced.departments
        SubPage.BRANCHES -> t.advanced.branches
        SubPage.FINANCE -> t.advanced.advancedFinance
        SubPage.API -> t.advanced.apiIntegration
    }
    var addingVehicle by remember { mutableStateOf(false) }
    var openDriver by remember(page) { mutableStateOf<String?>(null) }
    var openVehicle by remember(page) { mutableStateOf<String?>(null) }
    openDriver?.let { DriverProfileScreen(it, state, model) { openDriver = null }; return }
    openVehicle?.let { VehicleProfileScreen(it, state, model, profile.isCompanyOwner) { openVehicle = null }; return }
    if (addingVehicle) AddVehicleFlow(state, model, profile.isCompanyOwner) { addingVehicle = false }
    // 面板自己的右上角按钮（部门 / 分行新增、导出菜单）
    val headerSlot = remember(page) { mutableStateOf<(@Composable () -> Unit)?>(null) }
    CompositionLocalProvider(LocalHeaderActions provides headerSlot) {
    // 玻璃标题栏（与其他页面一致）；面板各自滚动，从标题栏下方开始
    com.transitpulse.designsystem.GlassPage(title, onBack, actions = {
            // 车辆车队：右上角圆形“+”添加车辆
            if (page == SubPage.VEHICLES) PlatformIconButton("plus", AppIcons.Add, f.newVehicle, { addingVehicle = true })
            headerSlot.value?.invoke()
        }) { top ->
        // 订单、司机、车辆等列表自带滚动：整体让出悬浮底部栏的高度
        Column(Modifier.padding(top = top).padding(horizontal = 16.dp).padding(bottom = LocalBottomBarInset.current).widthIn(max = 1100.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ErrorText(state.error)
            when (page) {
                SubPage.DRIVERS -> DriversPanel(state, model) { openDriver = it }
                SubPage.VEHICLES -> VehiclesPanel(state, model) { openVehicle = it }
                SubPage.REPORTS -> ReportsPanel(state, model)
                SubPage.FARES -> FaresPanel(state, model)
                SubPage.AUDIT -> AuditList(company.id)
                SubPage.COMPANY -> CompanyPanel(company, model, profile.isCompanyOwner)   // 自带 LazyColumn，外面不能再套滚动
                SubPage.SUBSCRIPTION -> {}
                SubPage.SCHEDULE -> SchedulePanel(state)
                SubPage.EXPENSES -> ExpensesPanel(state)
                SubPage.DEPARTMENTS -> OrgPanel(OrgKind.DEPARTMENT, state, profile.isCompanyOwner)
                SubPage.BRANCHES -> OrgPanel(OrgKind.BRANCH, state, profile.isCompanyOwner)
                SubPage.FINANCE -> AdvancedFinancePanel(state)
                SubPage.API -> ApiKeysPanel()
            }
        }
    }
    }
}

// ---------------------------------------------------------------------
// 首页
// ---------------------------------------------------------------------

private fun money(amount: Double, currency: String) =
    Currency.entries.firstOrNull { it.name == currency }?.let { formatMoney(amount, it) } ?: "$currency $amount"

@Composable
private fun HomeTab(
    profile: Profile, state: AdminState, model: AdminModel,
    open: (SubPage) -> Unit, openOrders: () -> Unit,
) {
    val messages: MessageRepository = koinInject()
    val t = strings
    val w = t.workspace
    val f = t.fleet
    val fleet: com.transitpulse.core.data.FleetRepository = koinInject()
    var alerts by remember { mutableStateOf<List<ExpiryAlert>>(emptyList()) }
    var progress by remember { mutableStateOf<List<com.transitpulse.core.model.TripProgress>>(emptyList()) }
    var gone by remember { mutableStateOf(setOf<String>()) }
    val geoTried = remember { mutableSetOf<String>() }
    var showNotifications by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    suspend fun refresh(full: Boolean) {
        if (full) {
            model.loadHome()
            runCatching { messages.alerts() }.onSuccess { alerts = it }
        }
        runCatching { fleet.tripProgress() }.onSuccess { list ->
            progress = list
            // 旧订单还没有坐标：补做一次地址解析（每张单只试一次）
            list.filter { it.needsGeo && geoTried.add(it.orderId) }.forEach { p ->
                runCatching {
                    fleet.syncBookingGeo(p.orderId, p.pickupAddress, p.dropoffAddress, needPickup = true, needDropoff = true,
                        country = p.country, language = t.language.code)
                }
            }
        }
    }
    // 自动刷新：每 15 秒更新订单进度，每 30 秒更新今日概况、提醒
    AutoRefresh(15_000) { refresh(full = tick++ % 2 == 0); com.transitpulse.designsystem.StartupGate.markReady() }
    if (showNotifications) { NotificationsScreen(onBack = { showNotifications = false }); return }
    val today = state.homeToday
    com.transitpulse.designsystem.GlassPage(w.tabHome, actions = {
        com.transitpulse.designsystem.NotificationBell(t.chat.notifications) { showNotifications = true }
    }) { top ->
    RefreshableBox({ refresh(full = true) }, Modifier.fillMaxSize(), indicatorTop = top) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ErrorText(state.error) }
        item { Text(w.todayOverview, style = MaterialTheme.typography.titleMedium) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(w.todayOrders, today.count { it.status != OrderStatus.CANCELLED }.toString(), Modifier.weight(1f), openOrders)
                StatTile(w.awaitingDispatch, today.count { it.status == OrderStatus.PENDING }.toString(), Modifier.weight(1f), openOrders)
                StatTile(w.ongoing, today.count { !it.status.isTerminal && it.status != OrderStatus.PENDING && it.driverId != null }.toString(),
                    Modifier.weight(1f), openOrders)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val revenue = state.homeMonth.joinToString("\n") { money(it.revenue, it.currency) }.ifBlank { "—" }
                StatTile(w.monthRevenue, revenue, Modifier.weight(2f)) { open(SubPage.REPORTS) }
                val onDuty = state.drivers.count { it.onlineStatus != DriverOnlineStatus.OFFLINE }
                StatTile(w.onDutyDrivers, "$onDuty / ${state.drivers.size}", Modifier.weight(1f)) { open(SubPage.DRIVERS) }
            }
        }
        // 订单进度：一个订单一张长条卡片，背景填充 = 完成比例；完成后提亮打勾并往左滑走
        val shownProgress = progress.filter { it.orderId !in gone }
        item {
            Text(t.chat.tripProgress, style = MaterialTheme.typography.titleMedium)
        }
        if (shownProgress.isEmpty()) item { Text(t.chat.noTripProgress, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(shownProgress, key = { "p-" + it.orderId }) { p ->
            TripProgressCard(p, onGone = { gone = gone + p.orderId }, modifier = Modifier.animateItem(), onClick = openOrders)
        }
        if (alerts.isNotEmpty()) {
            item { Text(w.alertsTitle, style = MaterialTheme.typography.titleMedium) }
            items(alerts.take(5), key = { "a-" + it.kind + it.refId + it.dueOn }) { AlertRow(it) }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.upcoming, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = openOrders) { Text(w.viewAll) }
            }
        }
        val next = (today + state.upcoming).distinctBy { it.id }.filter { !it.status.isTerminal }
            .sortedBy { it.scheduledAt ?: it.createdAt }.take(5)
        if (next.isEmpty()) item { Text(w.noUpcoming, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(next, key = { it.id }) { o ->
            OrderCard(o) {
                Text(listOfNotNull(state.driverName(o.driverId), state.plate(o.vehicleId)).joinToString(" · ").ifBlank { f.toDispatch },
                    style = MaterialTheme.typography.bodySmall, color = if (o.driverId == null) BrandColors.Orange else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { BottomBarSpacer() }
    }
    }
    }
}

// ---------------------------------------------------------------------
// 订单
// ---------------------------------------------------------------------

@Composable
private fun OrdersTab(state: AdminState, model: AdminModel) {
    LaunchedEffect(Unit) { model.loadFleet() }
    // 订单每 30 秒自动刷新
    AutoRefresh(30_000) { model.loadBookings() }
    OrdersScreen(state, model)
}

// ---------------------------------------------------------------------
// 定位：在班司机位置（只本公司；每 20 秒刷新）
// ---------------------------------------------------------------------

@Composable
private fun LocationTab() {
    val repo: LocationRepository = koinInject()
    val uri = LocalUriHandler.current
    val t = strings
    val w = t.workspace
    var rows by remember { mutableStateOf<List<DriverLocation>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    // 选中的司机（点地图箭头或下方卡片）：画出今天的行驶轨迹
    val fleetRepo: com.transitpulse.core.data.FleetRepository = koinInject()
    var selected by remember { mutableStateOf<String?>(null) }
    var track by remember { mutableStateOf<List<MapPoint>>(emptyList()) }
    var trackLoaded by remember { mutableStateOf(false) }
    // 每 20 秒刷新（位置与选中司机的轨迹）
    AutoRefresh(20_000, tick, selected) {
        runCatching { repo.companyDrivers() }
            .onSuccess { rows = it; error = null }
            .onFailure { error = it.toUserMessage(t) }
        loaded = true
        val sel = selected
        track = if (sel == null) emptyList()
                else runCatching { fleetRepo.driverTrack(sel).map { MapPoint(it.lat, it.lng) } }.getOrDefault(emptyList())
        trackLoaded = sel != null
    }
    val sorted = rows.sortedWith(compareBy<DriverLocation> { it.onlineStatus == DriverOnlineStatus.OFFLINE }.thenBy { it.fullName.orEmpty() })
    val pins = sorted.filter { it.hasLocation && it.onlineStatus != DriverOnlineStatus.OFFLINE }.map { d ->
        MapPin(d.driverId, d.lat!!, d.lng!!, d.fullName ?: t.unnamed,
            listOfNotNull(d.plateNumber, d.orderNo, d.orderStatus?.let { t.status(it) }).joinToString(" · "),
            busy = d.onlineStatus == DriverOnlineStatus.BUSY, heading = d.heading ?: -1.0, plate = d.plateNumber)
    }
    var labels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // 管理员自己的位置：只用来把地图默认移到当前位置（不上传、不保存）
    var me by remember { mutableStateOf<GeoFix?>(null) }
    LocationUpdates(active = true, onFix = { fix -> if (me == null) me = fix }, onDenied = {})
    val density = LocalDensity.current
    var overlayPx by remember { mutableIntStateOf(0) }
    val bottomInset = LocalBottomBarInset.current
    // 全屏地图（没有司机时也显示）；司机卡片浮在地图底部，位置每 20 秒自动刷新
    Box(Modifier.fillMaxSize()) {
        var mapAvailable by remember { mutableStateOf(true) }
        mapAvailable = DriverMap(pins, 0, dark, Modifier.fillMaxSize(), me = me,
            bottomPadding = overlayPx + with(density) { bottomInset.roundToPx() },
            selectedId = selected, track = track,
            onPinClick = { id -> if (selected != id) { selected = id; track = emptyList(); trackLoaded = false } }) { labels = it }
        if (!mapAvailable) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text(w.mapPending, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(24.dp))
        }
        // 顶部标题（毛玻璃胶囊，悬浮在地图上）
        Surface(
            shape = RoundedCornerShape(50), tonalElevation = 2.dp, shadowElevation = 4.dp,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 8.dp),
        ) {
            Text(w.locationTitle + if (pins.isNotEmpty()) " · ${pins.size}" else "", style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        // 底部：司机 / 车辆卡片（横向滑动），在底部栏上方
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bottomInset + 8.dp)
                .onSizeChanged { overlayPx = it.height },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            error?.let { ErrorText(it) }
            // 选中司机：今日路线提示 + 收起
            selected?.let { sel ->
                val name = rows.firstOrNull { it.driverId == sel }?.fullName ?: t.unnamed
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shadowElevation = 3.dp, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${t.fleet.todayRoute} · $name · " + when {
                            !trackLoaded -> t.loading
                            track.size < 2 -> t.fleet.noRoute
                            else -> t.fleet.routePoints(track.size)
                        }, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { selected = null; track = emptyList() }) { Text(t.fleet.hideRoute) }
                    }
                }
            }
            if (loaded && rows.isEmpty()) Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(w.noDrivers, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(14.dp))
            }
            if (sorted.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(sorted, key = { it.driverId }) { d ->
                    Box(Modifier.width(300.dp).clickable { if (selected != d.driverId) { selected = d.driverId; track = emptyList(); trackLoaded = false } }) {
                        DriverLocationCard(d, labels[d.driverId], selected = d.driverId == selected) { url -> uri.openUri(url) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DriverLocationCard(d: DriverLocation, mapLabel: String?, selected: Boolean = false, openUrl: (String) -> Unit) {
    val t = strings
    val w = t.workspace
    val (label, color) = when (d.onlineStatus) {
        DriverOnlineStatus.ONLINE -> w.onDuty to BrandColors.Success
        DriverOnlineStatus.BUSY -> w.onTrip to BrandColors.Royal
        DriverOnlineStatus.OFFLINE -> w.offDuty to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(Modifier.fillMaxWidth().then(if (selected) Modifier.border(2.dp, BrandColors.Royal, RoundedCornerShape(12.dp)) else Modifier),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text((mapLabel?.let { "[$it] " } ?: "") + (d.fullName ?: t.unnamed), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                d.plateNumber?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                StatusChip(label, color)
            }
            d.orderNo?.let { no ->
                Text(listOfNotNull(no, d.orderStatus?.let { t.status(it) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                listOfNotNull(d.pickupAddress, d.dropoffAddress?.takeIf { it.isNotBlank() }).joinToString(" → ").takeIf { it.isNotBlank() }
                    ?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (d.hasLocation) {
                val minutes = d.locatedAt?.let { (Clock.System.now().toEpochMilliseconds() - it.toEpochMilliseconds()) / 60_000 }
                Text(listOfNotNull(
                    minutes?.let { "${w.lastSeen} ${w.minutesAgo(it)}" },
                    d.speedKmh?.let { "${it.toInt()} km/h" },
                    d.accuracy?.let { "±${it.toInt()} m" },
                ).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.mapsUrl()?.let { url -> OutlinedButton(onClick = { openUrl(url) }) { Text(w.openInMaps) } }
                    d.phone?.let { p -> TextButton(onClick = { openUrl("tel:$p") }) { Text(p) } }
                }
            } else {
                Text(w.noLocation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                d.phone?.let { p -> TextButton(onClick = { openUrl("tel:$p") }) { Text(p) } }
            }
        }
    }
}

// ---------------------------------------------------------------------
// 我
// ---------------------------------------------------------------------

@Composable
private fun MeTab(profile: Profile, session: SessionController, company: Company, open: (SubPage) -> Unit) {
    val t = strings
    val w = t.workspace
    val f = t.fleet
    var settings by remember { mutableStateOf(false) }
    var legal by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    var permissions by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var verify by remember { mutableStateOf<VerificationEntry?>(null) }
    // 子页面（不显示底部栏）
    if (permissions) { com.transitpulse.designsystem.PermissionsScreen(driver = false) { permissions = false }; return }
    if (settings) { com.transitpulse.designsystem.SettingsScreen(session, showCurrency = false) { settings = false }; return }
    if (blocked) { com.transitpulse.designsystem.chat.BlockedUsersScreen { blocked = false }; return }
    if (details) { com.transitpulse.designsystem.chat.ProfileDetailScreen(profile, onBack = { details = false }, onChanged = session::refreshProfile); return }
    if (legal) { LegalCenterScreen(profile) { legal = false }; return }
    if (privacy) { com.transitpulse.designsystem.PrivacyCenterScreen(profile) { privacy = false }; return }
    verify?.let { VerificationEntryDialog(it, profile) { verify = null }; return }
    com.transitpulse.designsystem.GlassPage(w.tabMe) { top ->
    // 分组不用卡片：行铺满宽度、同组之间用分隔线；只有最上面的个人卡片保留卡片
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top, bottom = 16.dp).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.padding(horizontal = 16.dp)) {
            com.transitpulse.designsystem.chat.MeProfileCard(profile, profile.fullName ?: t.adminDefaultName, company.name(t.language)) { details = true }
        }
        MenuGroup(w.companyCenter) {
            MenuRow(t.compliance.tabCompany) { open(SubPage.COMPANY) }
            if (profile.isCompanyOwner) { HorizontalDivider(); MenuRow(w.subscription) { open(SubPage.SUBSCRIPTION) } }
            HorizontalDivider(); MenuRow(t.advanced.departments) { open(SubPage.DEPARTMENTS) }
            HorizontalDivider(); MenuRow(t.advanced.branches) { open(SubPage.BRANCHES) }
            if (profile.isCompanyOwner) { HorizontalDivider(); MenuRow(t.advanced.apiIntegration) { open(SubPage.API) } }
            HorizontalDivider(); MenuRow(t.compliance.tabAudit) { open(SubPage.AUDIT) }
        }
        MenuGroup(w.fleetCenter) {
            MenuRow(f.tabDrivers) { open(SubPage.DRIVERS) }
            HorizontalDivider(); MenuRow(f.tabVehicles) { open(SubPage.VEHICLES) }
            HorizontalDivider(); MenuRow(f.tabReports) { open(SubPage.REPORTS) }
            HorizontalDivider(); MenuRow(t.tabFares) { open(SubPage.FARES) }
            HorizontalDivider(); MenuRow(w.schedule) { open(SubPage.SCHEDULE) }
            HorizontalDivider(); MenuRow(w.expenses) { open(SubPage.EXPENSES) }
            HorizontalDivider(); MenuRow(t.advanced.advancedFinance) { open(SubPage.FINANCE) }
        }
        val entries = VerificationEntry.forProfile(profile)
        if (entries.isNotEmpty()) MenuGroup(t.verification.sectionTitle) {
            entries.forEachIndexed { i, e -> if (i > 0) HorizontalDivider(); MenuRow(e.label(t.verification)) { verify = e } }
        }
        com.transitpulse.designsystem.chat.ChatPrivacyGroup { blocked = true }
        MenuGroup(w.settingsAndHelp) {
            MenuRow(t.settings) { settings = true }
            HorizontalDivider(); MenuRow(com.transitpulse.core.i18n.PermissionStrings.of(t.language).title) { permissions = true }
            HorizontalDivider(); MenuRow(t.compliance.legalCenter) { legal = true }
            HorizontalDivider(); MenuRow(com.transitpulse.core.i18n.PrivacyStrings.of(t.language).center) { privacy = true }
        }
        if (LocalEntitlements.current?.has(Feature.PRIORITY_SUPPORT) == true) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = BrandColors.Success.copy(alpha = 0.12f))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("★ " + t.advanced.prioritySupport, fontWeight = FontWeight.SemiBold)
                    Text(t.advanced.prioritySupportHint, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        var confirmSignOut by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(t.signOut) }
        if (confirmSignOut) PlatformAlert(t.signOut, w.signOutConfirm,
            listOf(AlertAction(f.cancel, AlertAction.Style.CANCEL), AlertAction(t.signOut, AlertAction.Style.DESTRUCTIVE) { session.signOut() }),
        ) { confirmSignOut = false }
        BottomBarSpacer()
    }
    }
}

// =====================================================================
// 平台：套餐申请与每家公司的套餐设置
// =====================================================================

/** 平台：待处理的套餐申请列表。 */
@Composable
internal fun PlanRequestsPanel(state: AdminState, model: AdminModel) {
    val repo: SubscriptionRepository = koinInject()
    val t = strings
    val w = t.workspace
    var requests by remember { mutableStateOf<List<SubscriptionRequest>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Pair<Company, SubscriptionRequest?>?>(null) }
    LaunchedEffect(reload) { runCatching { repo.requests(pendingOnly = true) }.onSuccess { requests = it } }
    editing?.let { (c, r) ->
        PlatformPlanDialog(c, r, onDismiss = { editing = null }) { editing = null; reload++; model.loadCompanies() }
    }
    if (requests.isEmpty()) return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = BrandColors.SkyLight)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${w.pendingPlanRequests}（${requests.size}）", fontWeight = FontWeight.SemiBold, color = BrandColors.Ink)
            requests.forEach { r ->
                val c = state.companies.firstOrNull { it.id == r.companyId }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c?.name(t.language) ?: r.companyId.take(8), color = BrandColors.Ink, fontWeight = FontWeight.SemiBold)
                        Text("${w.tierName(r.tier)} · ${if (r.yearly) w.yearly else w.monthly} · ${rm(r.monthlyFee)}${w.perMonth}",
                            style = MaterialTheme.typography.bodySmall, color = BrandColors.Ink)
                    }
                    if (c != null) OutlinedButton(onClick = { editing = c to r }) { Text(w.planSettings) }
                }
            }
        }
    }
}

/** 平台：查看某公司用量，确认收款后开通 / 调整套餐，或退回申请。 */
@Composable
internal fun PlatformPlanDialog(company: Company, request: SubscriptionRequest?, onDismiss: () -> Unit, onDone: () -> Unit) {
    val repo: SubscriptionRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val w = t.workspace
    var ent by remember { mutableStateOf<Entitlements?>(null) }
    var pending by remember { mutableStateOf(request) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var months by remember { mutableStateOf("") }
    var customFee by remember { mutableStateOf("") }
    var rejectNote by remember { mutableStateOf("") }
    var initial by remember { mutableStateOf<SubscriptionSelection?>(null) }
    LaunchedEffect(company.id) {
        runCatching {
            ent = repo.entitlements(company.id)
            if (pending == null) pending = repo.requests(company.id, pendingOnly = true).firstOrNull()
        }.onFailure { error = it.toUserMessage(t) }
        initial = pending?.selection() ?: ent?.selection() ?: SubscriptionSelection()
    }
    fun act(block: suspend () -> Unit) = scope.launch {
        busy = true; error = null
        runCatching { block() }.onSuccess { onDone() }.onFailure { error = it.toUserMessage(t) }
        busy = false
    }
    val start = initial
    if (start == null) {
        FullScreenDialog(w.planSettings, onDismiss) { ErrorText(error); Text(t.loading) }
        return
    }
    PlanPickerDialog(
        initial = start,
        title = "${w.planSettings} · ${company.name(t.language)}",
        confirmLabel = if ((months.toIntOrNull() ?: 0) > 0) w.applyPlan else w.saveWithoutExtend,
        showNote = false,
        onDismiss = onDismiss,
        extraContent = {
            ErrorText(error)
            ent?.let { e ->
                SectionTitle(w.usage)
                Text("${w.currentPlan}：${w.tierName(e.tier)} · ${rm(e.monthlyFee)}${w.perMonth}", style = MaterialTheme.typography.bodySmall)
                UsageRow(w.vehicles, e.vehiclesUsed, e.vehicleLimit)
                UsageRow(w.managers, e.managersUsed, e.managerLimit)
                UsageRow(w.drivers, e.driversUsed, e.driverLimit)
            }
            pending?.takeIf { it.status == RequestStatus.PENDING }?.let { r ->
                SectionTitle(w.pendingRequest)
                SelectionSummary(r.selection())
                r.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CapsuleTextField(rejectNote, { rejectNote = it.take(300) }, label = { Text(w.rejectReason) }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(onClick = { act { repo.rejectRequest(r.id, rejectNote.trim()) } }, enabled = !busy && rejectNote.isNotBlank()) { Text(w.rejectRequest) }
                }
            }
            SectionTitle(w.planSettings)
            FormField(w.extendMonths, months, { v -> months = v.filter { it.isDigit() }.take(2) })
            FormField(w.customFee, customFee, { v -> customFee = v.filter { it.isDigit() || it == '.' }.take(9) })
        },
    ) { selection, _ ->
        if (busy) return@PlanPickerDialog
        val fee = customFee.toDoubleOrNull()?.takeIf { selection.tier == Tier.ENTERPRISE }
        act { repo.apply(company.id, selection, months.toIntOrNull() ?: 0, pending?.takeIf { it.status == RequestStatus.PENDING }?.id, fee) }
    }
}
