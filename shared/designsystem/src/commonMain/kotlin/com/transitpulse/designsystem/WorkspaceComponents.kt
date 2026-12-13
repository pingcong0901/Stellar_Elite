package com.transitpulse.designsystem

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import com.transitpulse.designsystem.resources.Res
import com.transitpulse.designsystem.resources.brand_logo
import com.transitpulse.core.model.Company
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.MessageRepository
import com.transitpulse.core.data.SubscriptionRepository
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.model.AppNotification
import com.transitpulse.core.model.Entitlements
import com.transitpulse.core.model.ExpiryAlert
import com.transitpulse.core.model.ExtraPrice
import com.transitpulse.core.model.Feature
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.RequestStatus
import com.transitpulse.core.model.SubscriptionPlan
import com.transitpulse.core.model.SubscriptionRequest
import com.transitpulse.core.model.SubscriptionSelection
import com.transitpulse.core.model.Tier
import com.transitpulse.core.model.daysFrom
import com.transitpulse.core.presentation.toUserMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.koinInject

// =====================================================================
// 图标（Material 图标路径，Apache 2.0；不额外引入图标库）
// =====================================================================

object TabIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()

    val Home = icon("home", "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z")
    val Messages = icon("messages", "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2z")
    val Orders = icon("orders", "M19 3h-4.18C14.4 1.84 13.3 1 12 1c-1.3 0-2.4.84-2.82 2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-7 0c.55 0 1 .45 1 1s-.45 1-1 1-1-.45-1-1 .45-1 1-1zm2 14H7v-2h7v2zm3-4H7v-2h10v2zm0-4H7V7h10v2z")
    val Location = icon("location", "M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5c-1.38 0-2.5-1.12-2.5-2.5s1.12-2.5 2.5-2.5 2.5 1.12 2.5 2.5-1.12 2.5-2.5 2.5z")
    val Finance = icon("finance", "M21 18v1c0 1.1-.9 2-2 2H5c-1.11 0-2-.9-2-2V5c0-1.1.89-2 2-2h14c1.1 0 2 .9 2 2v1h-9c-1.11 0-2 .9-2 2v8c0 1.1.89 2 2 2h9zm-9-2h10V8H12v8zm4-2.5c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5z")
    val Me = icon("me", "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z")
}

// =====================================================================
// 底部五页框架
// =====================================================================

/** 底部栏的一项；[symbol] 是 iOS 原生底部栏用的 SF Symbols 名称。 */
data class TabItem(val key: String, val label: String, val icon: ImageVector, val badge: Int = 0, val symbol: String = "circle")

/** 底部五页框架在场时为 true：外壳不再给底部加安全区留白，由底部栏自己处理。 */
internal val LocalTabBarCount = staticCompositionLocalOf<MutableIntState?> { null }

/** 原生玻璃底部栏会盖在内容上，列表末尾需要留出的高度。 */
val LocalBottomBarInset = compositionLocalOf { 0.dp }

/** 列表末尾的留白（避开悬浮的底部栏）。 */
@Composable
fun BottomBarSpacer() = Spacer(Modifier.height(16.dp + LocalBottomBarInset.current))

/**
 * 全屏页面层：[FullScreenDialog] 不再用系统弹窗，而是登记到这里，盖在当前页面上方（底部栏随之隐藏）。
 * 下面的页面保持组合，返回后状态不丢。没有底部五页框架的地方（例如审核中页面）退回系统弹窗。
 */
internal class FullScreenHost {
    val pages = androidx.compose.runtime.mutableStateListOf<Pair<Any, @Composable () -> Unit>>()
    /** 这一页上面还盖着别的页面。 */
    fun covered(key: Any): Boolean = pages.lastOrNull()?.first !== key
}

internal val LocalFullScreenHost = staticCompositionLocalOf<FullScreenHost?> { null }

@Composable
internal fun FullScreenHostBox(content: @Composable () -> Unit) {
    val host = remember { FullScreenHost() }
    CompositionLocalProvider(LocalFullScreenHost provides host) {
        Box(Modifier.fillMaxSize()) {
            // 有全屏页面盖着时，下面页面的 iOS 原生标题栏要收起
            CompositionLocalProvider(LocalNavCovered provides host.pages.isNotEmpty()) { content() }
            host.pages.forEach { (key, page) ->
                androidx.compose.runtime.key(key) {
                    // 不透明背景并拦下点击，下面的页面不会被误触
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) { page() }
                }
            }
        }
    }
}

/** 子页面在场的数量（> 0 时底部五页框架隐藏底部栏）。 */
private val LocalSubPageCount = staticCompositionLocalOf<MutableIntState?> { null }

/**
 * 声明“当前是子页面”：在场期间隐藏底部栏（返回上一级后自动恢复）。
 * 带返回按钮的 [PageHeader] 会自动调用。
 */
@Composable
fun HideTabBar() {
    val counter = LocalSubPageCount.current ?: return
    DisposableEffect(counter) {
        counter.intValue++
        onDispose { counter.intValue-- }
    }
}

/**
 * 底部五页框架。iOS 用系统原生 UITabBar（iOS 26 起为液态玻璃，悬浮在内容上方）；
 * Android / 桌面用 Material 底部导航。打开子页面（[HideTabBar]）时底部栏隐藏。
 * 内容始终放在同一位置，显示 / 隐藏底部栏不会重建页面（不丢失页面状态）。
 */
@Composable
fun BottomTabScaffold(tabs: List<TabItem>, selected: String, onSelect: (String) -> Unit, content: @Composable () -> Unit) {
    val counter = LocalTabBarCount.current
    DisposableEffect(counter) {
        counter?.let { it.intValue++ }
        onDispose { counter?.let { it.intValue-- } }
    }
    val subPages = remember { mutableIntStateOf(0) }
    val hidden = subPages.intValue > 0
    // 底部栏隐藏时内容自己避开底部安全区（手势条）
    val safeBottom = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
    CompositionLocalProvider(LocalSubPageCount provides subPages) {
        if (hasNativeTabBar) {
            val bottom = WindowInsets.systemBars.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
            val inset = when {
                hidden -> 0.dp
                nativeTabBarExtendsToBottom -> nativeTabBarHeight.dp + bottom + 16.dp
                else -> nativeTabBarHeight.dp + bottom + 4.dp
            }
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalBottomBarInset provides inset) {
                    Box(Modifier.fillMaxSize().then(if (hidden) safeBottom else Modifier)) { FullScreenHostBox(content) }
                }
                if (!hidden) {
                    if (nativeTabBarExtendsToBottom) {
                        // iOS 26：系统液态玻璃胶囊（胶囊合并式），视图铺到屏幕底边，由系统决定胶囊位置
                        NativeTabBar(tabs, selected, onSelect,
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(nativeTabBarHeight.dp + bottom))
                    } else {
                        // iOS 15–25：毛玻璃圆角胶囊，左右留边、悬浮在底部手势条上方
                        NativeTabBar(tabs, selected, onSelect,
                            Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = bottom + 4.dp)
                                .widthIn(max = 520.dp).fillMaxWidth().height(nativeTabBarHeight.dp))
                    }
                }
            }
            return@CompositionLocalProvider
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().then(if (hidden) safeBottom else Modifier)) { FullScreenHostBox(content) }
            if (!hidden) NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = tab.key == selected,
                        onClick = { onSelect(tab.key) },
                        icon = {
                            if (tab.badge > 0) BadgedBox(badge = { Badge { Text(if (tab.badge > 99) "99+" else tab.badge.toString()) } }) {
                                Icon(tab.icon, contentDescription = tab.label)
                            } else Icon(tab.icon, contentDescription = tab.label)
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        }
    }
}

/** iOS 原生标题栏的高度（系统标准 44pt）。 */
internal val NAV_BAR_HEIGHT = 44.dp

/** 页面标题栏：标题 + 右侧操作；[onBack] 不为空时显示返回。 */
@Composable
fun PageHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    if (onBack != null) HideTabBar()
    if (hasNativeNavBar) {
        // iOS：系统原生 UINavigationBar（标题、返回键、右上角按钮都由系统绘制）。
        // actions 里的原生按钮（PlatformIconButton / PlatformMenuButton / HeaderTextButton）会登记成 UIBarButtonItem，
        // 本身不画；同时 actions 里的提示框等照常工作。
        val collector = remember { BarCollector() }
        Box(Modifier.fillMaxWidth().height(NAV_BAR_HEIGHT)) {
            Box(Modifier.size(0.dp)) { CompositionLocalProvider(LocalBarCollector provides collector) { actions() } }
            // 被别的全屏页面盖住时收起（原生标题栏浮在最上层）
            if (!LocalNavCovered.current) NativeNavBar(title, onBack, collector, Modifier.fillMaxSize())
        }
        return
    }
    // 标题始终居中（iOS 导航栏风格）；返回在左、操作在右
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 96.dp))
        // 返回固定在左上角（iOS = 原生按钮 chevron.backward，iOS 26 起为玻璃圆钮；Android / 桌面 = Material 图标按钮）
        if (onBack != null) PlatformIconButton("chevron.backward", AppIcons.Back, strings.workspace.back, onBack, Modifier.align(Alignment.CenterStart))
        // 右侧多个按钮之间留间距（iOS 26 玻璃圆钮带外发光，贴在一起会重叠）
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
    }
}

/** 未读数 = 未读通知 + 未读聊天（每 20 秒刷新；[refreshKey] 变化时立即刷新）。 */
@Composable
fun rememberUnreadCount(refreshKey: Any? = null): Int {
    val repo: MessageRepository = koinInject()
    val chat: com.transitpulse.core.data.ChatRepository = koinInject()
    var count by remember { mutableIntStateOf(0) }
    AutoRefresh(20_000, refreshKey) {
        runCatching { count = repo.unreadCount() + runCatching { chat.conversations().sumOf { it.unread }.toInt() }.getOrDefault(0) }
    }
    return count
}

// =====================================================================
// 讯息（后台端、司机端共用）
// =====================================================================

/** 右上角铃铛：角标为未读通知数（每 20 秒刷新；从通知页返回时重新计数）。 */
@Composable
fun NotificationBell(contentDescription: String, onClick: () -> Unit) {
    val repo: MessageRepository = koinInject()
    var unread by remember { mutableIntStateOf(0) }
    AutoRefresh(20_000) { runCatching { unread = repo.unreadCount() } }
    PlatformIconButton("bell", AppIcons.Bell, contentDescription, onClick, badge = unread)
}

/** 途脉官方头像（官方通知、官方客服）：圆形 Logo。 */
@Composable
fun BrandAvatar(size: androidx.compose.ui.unit.Dp = 40.dp) {
    androidx.compose.foundation.Image(
        org.jetbrains.compose.resources.painterResource(Res.drawable.brand_logo),
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape),
    )
}

/** 通知（讯息页右上角铃铛）：待办提醒 + 全部通知（含官方通知）。 */
@Composable
fun NotificationsScreen(onBack: () -> Unit, onChanged: () -> Unit = {}) {
    val repo: MessageRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val w = t.workspace
    var alerts by remember { mutableStateOf<List<ExpiryAlert>>(emptyList()) }
    var items by remember { mutableStateOf<List<AppNotification>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        runCatching { alerts = repo.alerts(); items = repo.notifications() }.onFailure { error = it.toUserMessage(t) }
        loaded = true
    }
    fun statusName(s: String) = OrderStatus.entries.firstOrNull { it.name.equals(s, ignoreCase = true) }?.let { t.status(it) } ?: s

    GlassPage(w.notificationsTitle, onBack = onBack, actions = {
            if (items.any { it.unread }) HeaderTextButton(w.markAllRead, {
                scope.launch { runCatching { repo.markRead() }; reload++; onChanged() }
            })
        }) { top ->
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(top = top), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ErrorText(error) }
            if (alerts.isNotEmpty()) {
                item { Text(w.alertsTitle, style = MaterialTheme.typography.titleSmall) }
                items(alerts, key = { "a-" + it.kind + it.refId + it.dueOn }) { AlertRow(it) }
                item { Spacer(Modifier.size(4.dp)) }
            }
            if (loaded && items.isEmpty()) item { Text(w.noMessages, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(items, key = { it.id }) { n ->
                val (title, body) = w.notification(n, ::statusName)
                Card(
                    Modifier.fillMaxWidth().clickable(enabled = n.unread) {
                        scope.launch { runCatching { repo.markRead(listOf(n.id)) }; reload++; onChanged() }
                    },
                    colors = CardDefaults.cardColors(
                        containerColor = if (n.unread) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                         else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    ),
                ) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // 官方通知：途脉 Logo 头像，未读时右上角小圆点
                        Box {
                            BrandAvatar(40.dp)
                            if (n.unread) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(MaterialTheme.colorScheme.error))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, fontWeight = if (n.unread) FontWeight.SemiBold else FontWeight.Normal)
                            if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodySmall)
                            Text(n.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).toString().replace('T', ' ').take(16),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { BottomBarSpacer() }
        }
    }
}

private fun Modifier.background(color: Color) = this.drawBehind { drawCircle(color) }

@Composable
fun AlertRow(a: ExpiryAlert) {
    val w = strings.workspace
    val days = a.dueOn.daysFrom()
    val color = if (days < 0) MaterialTheme.colorScheme.error else if (days <= 7) BrandColors.Warning else MaterialTheme.colorScheme.onSurface
    Surface(shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, color.copy(alpha = 0.4f)), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(w.alertTitle(a), modifier = Modifier.weight(1f))
            Text(w.dueText(days), color = color, style = MaterialTheme.typography.labelMedium)
        }
    }
}

// =====================================================================
// 套餐：功能开放与锁定
// =====================================================================

/** 当前公司的套餐与用量；平台管理员为 null（不限制，数据库仍会强制）。 */
val LocalEntitlements = compositionLocalOf<Entitlements?> { null }

fun Entitlements?.allows(feature: Feature) = this == null || has(feature)

/** 功能已开放则显示 [content]，否则显示“升级或加购”提示卡。 */
@Composable
fun FeatureGate(feature: Feature, content: @Composable () -> Unit) {
    if (LocalEntitlements.current.allows(feature)) content() else LockedFeatureCard(feature)
}

@Composable
fun LockedFeatureCard(feature: Feature) {
    val w = strings.workspace
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = BrandColors.OrangeLight.copy(alpha = 0.6f))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("🔒 " + w.featureName(feature), fontWeight = FontWeight.SemiBold, color = BrandColors.Ink)
            Text(w.lockedFeature(feature) + " · " + w.upgradeToUse, style = MaterialTheme.typography.bodySmall, color = BrandColors.Ink)
        }
    }
}

// =====================================================================
// 套餐：订阅页（老板）
// =====================================================================

@Composable
fun UsageRow(label: String, used: Int, limit: Int) {
    val ratio = if (limit <= 0) 1f else (used.toFloat() / limit).coerceIn(0f, 1f)
    val color = when {
        used >= limit -> MaterialTheme.colorScheme.error
        ratio >= 0.8f -> BrandColors.Warning
        else -> MaterialTheme.colorScheme.primary
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row { Text(label, modifier = Modifier.weight(1f)); Text("$used / $limit", color = color, fontWeight = FontWeight.SemiBold) }
        LinearProgressIndicator(progress = { ratio }, color = color, modifier = Modifier.fillMaxWidth())
    }
}

fun rm(amount: Double): String {
    val whole = amount.toLong()
    val cents = kotlin.math.round((amount - whole) * 100).toInt()
    val grouped = whole.toString().reversed().chunked(3).joinToString(",").reversed()
    return "RM$grouped" + if (cents != 0) "." + cents.toString().padStart(2, '0') else ""
}

/**
 * 订阅与套餐（老板专属）：顶部可按压的套餐卡片 + 已开通功能 + 订阅状态（取消 / 恢复）+ 变更申请。
 * [company] 用来显示与修改“到期不续费”状态；[onCompanyChanged] 在取消 / 恢复后刷新公司资料。
 */
@Composable
fun SubscriptionScreen(isOwner: Boolean, onBack: (() -> Unit)? = null, company: Company? = null, onCompanyChanged: () -> Unit = {}) {
    val repo: SubscriptionRepository = koinInject()
    val compliance: com.transitpulse.core.data.ComplianceRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val w = t.workspace
    val cs = t.compliance
    var ent by remember { mutableStateOf<Entitlements?>(null) }
    var requests by remember { mutableStateOf<List<SubscriptionRequest>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var cancelAtEnd by remember(company?.id, company?.cancelAtPeriodEnd) { mutableStateOf(company?.cancelAtPeriodEnd == true) }
    var confirmCancel by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        runCatching { ent = repo.entitlements(); if (isOwner) requests = repo.requests() }.onFailure { error = it.toUserMessage(t) }
    }
    val e = ent
    if (picking && e != null) {
        PlanPickerDialog(e.selection(), onDismiss = { picking = false }) { selection, note ->
            scope.launch {
                error = null
                runCatching { repo.requestChange(selection, note) }
                    .onSuccess { notice = w.requestSubmitted; picking = false; reload++ }
                    .onFailure { error = it.toUserMessage(t) }
            }
        }
        return
    }
    fun setCancel(cancel: Boolean) {
        busy = true; error = null
        scope.launch {
            runCatching { compliance.setSubscriptionCancellation(cancel) }
                .onSuccess { cancelAtEnd = it.cancelAtPeriodEnd; onCompanyChanged() }
                .onFailure { error = it.toUserMessage(t) }
            busy = false
        }
    }
    val endDate = (e?.subscriptionEndsAt ?: company?.subscriptionEndsAt)?.toString()?.take(10) ?: "—"
    if (confirmCancel) {
        PlatformAlert(cs.cancelSubscription, cs.cancelConfirm(endDate), listOf(
            AlertAction(cs.keepSubscription, AlertAction.Style.CANCEL),
            AlertAction(cs.confirmCancel, AlertAction.Style.DESTRUCTIVE) { setCancel(true) },
        )) { confirmCancel = false }
    }
    GlassPage(w.subscription, onBack) { top ->
        LazyColumn(Modifier.fillMaxSize().widthIn(max = 720.dp), contentPadding = PaddingValues(top = top), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!isOwner) { item { Text(w.ownerOnlySubscription, modifier = Modifier.padding(horizontal = 16.dp)) }; return@LazyColumn }
            item { Box(Modifier.padding(horizontal = 16.dp)) { ErrorText(error) } }
            notice?.let { item { Text(it, color = BrandColors.Success, modifier = Modifier.padding(horizontal = 16.dp)) } }
            if (e != null) {
                item {
                    // 可按压的套餐卡片：第一行套餐名；第二行每月费用 / 有效日期；第三行配额使用 / 变更套餐圆钮
                    PressTiltCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(w.tierName(e.tier), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                                    color = Color.White, modifier = Modifier.weight(1f))
                                Text(when { cancelAtEnd -> cs.cancelledChip; e.plan == SubscriptionPlan.TRIAL -> w.trial; e.plan == SubscriptionPlan.YEARLY -> w.yearly; else -> w.monthly },
                                    style = MaterialTheme.typography.labelMedium, color = Color.White,
                                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Column(Modifier.weight(1f)) {
                                    Text(w.monthlyTotal, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                                    Text(rm(e.monthlyFee) + " " + w.perMonth, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(w.validUntil, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                                    Text(endDate, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(w.usage, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                                    Text("${w.vehicles} ${e.vehiclesUsed}/${e.vehicleLimit} · ${w.drivers} ${e.driversUsed}/${e.driverLimit} · ${w.managers} ${e.managersUsed}/${e.managerLimit}",
                                        style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                }
                                PlatformCircleButton("arrow.triangle.2.circlepath", AppIcons.Renew, w.changePlan, { picking = true }, onDark = true)
                            }
                        }
                    }
                }
                // 已开通功能：卡片下方直接列出，同类之间用分隔线
                item {
                    MenuGroup(w.featuresTitle) {
                        Feature.entries.filter { e.has(it) }.forEachIndexed { i, f ->
                            if (i > 0) HorizontalDivider()
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("✓", color = BrandColors.Success, modifier = Modifier.width(26.dp))
                                Text(w.featureName(f), modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            // 订阅状态：到期不续费 / 恢复（原在企业管理）
            if (company != null) item {
                MenuGroup(cs.subscription) {
                    if (cancelAtEnd) {
                        Text(cs.cancelledLine(endDate), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        HorizontalDivider()
                        MenuRow(cs.resumeSubscription) { if (!busy) setCancel(false) }
                    } else {
                        Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { confirmCancel = true }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(cs.cancelSubscription, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    HorizontalDivider()
                    Text(cs.renewHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
            requests.firstOrNull { it.status == RequestStatus.PENDING }?.let { r ->
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = BrandColors.SkyLight)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(w.pendingRequest, fontWeight = FontWeight.SemiBold, color = BrandColors.Ink)
                            SelectionSummary(r.selection(), color = BrandColors.Ink)
                            r.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = BrandColors.Ink) }
                            TextButton(onClick = { scope.launch { runCatching { repo.cancelRequest(r.id) }; reload++ } }) { Text(w.cancelRequest) }
                        }
                    }
                }
            }
            val history = requests.filter { it.status != RequestStatus.PENDING }.take(5)
            if (history.isNotEmpty()) item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    history.forEach { r ->
                        Text("${r.createdAt?.toString()?.take(10).orEmpty()}  ${w.tierName(r.tier)}  ${rm(r.monthlyFee)}${w.perMonth}  · ${w.requestStatus(r.status)}" +
                            (r.platformNote?.let { "（$it）" } ?: ""), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item { BottomBarSpacer() }
        }
    }
}

/** 套餐、周期、增购、加购模块与费用摘要。 */
@Composable
fun SelectionSummary(s: SubscriptionSelection, color: Color = MaterialTheme.colorScheme.onSurface) {
    val w = strings.workspace
    Text(w.tierName(s.tier) + " · " + (if (s.yearly) w.yearly else w.monthly), color = color)
    val extras = listOfNotNull(
        s.extraVehicles.takeIf { it > 0 }?.let { "+$it ${w.vehicles}" },
        s.extraManagers.takeIf { it > 0 }?.let { "+$it ${w.managers}" },
        s.extraDrivers.takeIf { it > 0 }?.let { "+$it ${w.drivers}" },
    )
    if (extras.isNotEmpty()) Text(extras.joinToString("　"), style = MaterialTheme.typography.bodySmall, color = color)
    if (s.chargedAddons.isNotEmpty()) Text(s.chargedAddons.joinToString("、") { w.featureName(it) }, style = MaterialTheme.typography.bodySmall, color = color)
    Text("${w.monthlyTotal} ${rm(s.monthlyFee)}" + if (s.yearly) "　${w.periodTotal} ${rm(s.periodFee)}" else "",
        fontWeight = FontWeight.SemiBold, color = color)
}

@Composable
fun TierCard(tier: Tier, yearly: Boolean, selected: Boolean, onClick: () -> Unit) {
    val w = strings.workspace
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.tierName(tier), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusChip(w.tierAudience(tier), if (tier == Tier.BUSINESS) BrandColors.Success else BrandColors.Sky)
            }
            if (tier == Tier.ENTERPRISE) {
                Text(rm(tier.monthlyFee.toDouble()) + " " + w.enterpriseFrom, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(w.enterpriseQuote, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(rm(tier.monthlyFee.toDouble()) + " " + w.perMonth, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${w.yearly} ${rm(tier.monthlyFee * 10.0)} · ${w.yearlyHint}", color = BrandColors.Success,
                    style = MaterialTheme.typography.bodySmall, fontWeight = if (yearly) FontWeight.SemiBold else FontWeight.Normal)
            }
            val q = if (tier == Tier.ENTERPRISE) w.custom else null
            Text("${w.vehicles} ${if (tier == Tier.ENTERPRISE) "30+" else tier.vehicles}　${w.managers} ${q ?: tier.managers}　${w.drivers} ${q ?: tier.drivers}",
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            w.tierHighlights(tier).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            Text(w.tierDescription(tier), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Stepper(label: String, value: Int, unitPrice: Int, onChange: (Int) -> Unit) {
    val w = strings.workspace
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text("RM$unitPrice ${w.perMonth}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = { onChange((value - 1).coerceAtLeast(0)) }, shape = CircleShape) { Text("−") }
        Text(value.toString(), modifier = Modifier.padding(horizontal = 12.dp), fontWeight = FontWeight.SemiBold)
        OutlinedButton(onClick = { onChange((value + 1).coerceAtMost(999)) }, shape = CircleShape) { Text("+") }
    }
}

/** 选择套餐、周期、增购与加购模块，并显示费用。 */
@Composable
fun PlanPickerDialog(
    initial: SubscriptionSelection,
    title: String = strings.workspace.changePlan,
    confirmLabel: String = strings.workspace.submitRequest,
    showNote: Boolean = true,
    extraContent: @Composable () -> Unit = {},
    onDismiss: () -> Unit,
    onConfirm: (SubscriptionSelection, String) -> Unit,
) {
    val w = strings.workspace
    var s by remember { mutableStateOf(initial) }
    var note by remember { mutableStateOf("") }
    FullScreenDialog(title, onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !s.yearly, onClick = { s = s.copy(yearly = false) }, label = { Text(w.monthly) })
            FilterChip(selected = s.yearly, onClick = { s = s.copy(yearly = true) }, label = { Text("${w.yearly} · ${w.yearlyHint}") })
        }
        Tier.entries.forEach { tier -> TierCard(tier, s.yearly, s.tier == tier) { s = s.withTier(tier) } }
        SectionTitle(w.extras)
        Stepper(w.vehicles, s.extraVehicles, ExtraPrice.VEHICLE) { s = s.copy(extraVehicles = it) }
        Stepper(w.managers, s.extraManagers, ExtraPrice.MANAGER) { s = s.copy(extraManagers = it) }
        Stepper(w.drivers, s.extraDrivers, ExtraPrice.DRIVER) { s = s.copy(extraDrivers = it) }
        SectionTitle(w.addonsTitle)
        // 只列出本套餐可加购的模块；已含的显示“套餐已含”
        val included = Feature.addons.filter { it in s.tier.features }
        if (s.tier.addonOptions.isEmpty()) Text(w.noAddonsForTier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        s.tier.addonOptions.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(w.featureName(f))
                    Text("RM${f.addonPrice} ${w.perMonth}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilterChip(
                    selected = f in s.addons,
                    onClick = { s = s.copy(addons = if (f in s.addons) s.addons - f else s.addons + f) },
                    label = { Text(if (f in s.addons) "✓" else "+") },
                )
            }
        }
        if (included.isNotEmpty()) Text(w.includedInPlan + "：" + included.joinToString("、") { w.featureName(it) },
            style = MaterialTheme.typography.labelSmall, color = BrandColors.Success)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { SelectionSummary(s) }
        }
        extraContent()
        if (showNote) {
            Text(w.requestHint, style = MaterialTheme.typography.bodySmall)
            CapsuleTextField(note, { note = it.take(500) }, label = { Text(w.requestNote) }, modifier = Modifier.fillMaxWidth())
        }
        PrimaryButton(confirmLabel, onClick = { onConfirm(s, note) })
    }
}

/** 菜单行（“我”页）。 */
@Composable
fun MenuRow(label: String, value: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        value?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text("  ›", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun MenuGroup(title: String? = null, content: @Composable () -> Unit) {
    // 不用卡片：分组标题 + 直接排列的行，同组之间由调用方放分隔线
    Column(Modifier.fillMaxWidth()) {
        title?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, bottom = 2.dp)) }
        content()
    }
}

/** 数字卡片（首页概览）。 */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Card(modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** 横向滚动的快捷入口。 */
@Composable
fun ShortcutRow(items: List<Pair<String, () -> Unit>>) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (label, action) -> OutlinedButton(onClick = action, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) { Text(label) } }
    }
}
