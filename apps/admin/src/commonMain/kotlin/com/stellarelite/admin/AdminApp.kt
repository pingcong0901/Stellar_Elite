package com.stellarelite.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stellarelite.core.data.AdminDriverRow
import com.stellarelite.core.data.DriverRepository
import com.stellarelite.core.data.OrderRepository
import com.stellarelite.core.model.DriverVerificationStatus
import com.stellarelite.core.model.OrderStatus
import com.stellarelite.core.model.Profile
import com.stellarelite.core.model.UserRole
import com.stellarelite.core.presentation.SessionController
import com.stellarelite.core.update.AppBuildInfo
import com.stellarelite.designsystem.ErrorText
import com.stellarelite.designsystem.OrderCard
import com.stellarelite.designsystem.StellarAppShell
import com.stellarelite.designsystem.color
import org.koin.compose.koinInject

/** 后台端根界面，Web 与桌面共用。 */
@Composable
fun AdminApp(buildInfo: AppBuildInfo? = null) {
    StellarAppShell(buildInfo = buildInfo, role = UserRole.ADMIN, appTitle = "星域臻旅 · 运营后台", appSubtitle = "仅限平台管理员登录") { profile, session ->
        AdminHome(profile, session)
    }
}

@Composable
private fun AdminHome(profile: Profile, session: SessionController) {
    val ordersRepo: OrderRepository = koinInject()
    val driversRepo: DriverRepository = koinInject()
    val scope = rememberCoroutineScope()
    val model = remember { AdminModel(ordersRepo, driversRepo, scope) }
    val state by model.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }

    LaunchedEffect(tab) { if (tab == 0) model.loadOrders() else model.loadDrivers() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("星域臻旅 · 运营后台", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Text(profile.fullName ?: "管理员", modifier = Modifier.padding(end = 8.dp))
            TextButton(onClick = session::signOut) { Text("退出") }
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("订单监控") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("司机审核") })
        }
        Column(Modifier.padding(16.dp).widthIn(max = 960.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ErrorText(state.error)
            if (tab == 0) OrdersPanel(state, model) else DriversPanel(state, model)
        }
    }
}

@Composable
private fun OrdersPanel(state: AdminState, model: AdminModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = state.orderFilter == null, onClick = { model.loadOrders(null) }, label = { Text("全部") })
        OrderStatus.entries.forEach { s ->
            FilterChip(selected = state.orderFilter == s, onClick = { model.loadOrders(s) }, label = { Text(s.displayName) })
        }
        OutlinedButton(onClick = { model.loadOrders() }, enabled = !state.loading) { Text("刷新") }
    }
    if (state.orderFilter == null && state.orders.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            state.orderCounts.forEach { (s, n) -> Text("${s.displayName} $n", color = s.color(), fontWeight = FontWeight.SemiBold) }
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.orders.isEmpty()) item { Text(if (state.loading) "加载中…" else "暂无订单") }
        items(state.orders, key = { it.id }) { order ->
            OrderCard(order) {
                if (order.status.isCancellable) {
                    OutlinedButton(onClick = { model.cancelOrder(order) }, enabled = !state.loading) { Text("客服取消") }
                }
            }
        }
    }
}

@Composable
private fun DriversPanel(state: AdminState, model: AdminModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DriverVerificationStatus.entries.forEach { s ->
            FilterChip(selected = state.driverFilter == s, onClick = { model.loadDrivers(s) }, label = { Text(s.label()) })
        }
        FilterChip(selected = state.driverFilter == null, onClick = { model.loadDrivers(null) }, label = { Text("全部") })
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.drivers.isEmpty()) item { Text(if (state.loading) "加载中…" else "暂无司机") }
        items(state.drivers, key = { it.id }) { DriverRow(it, state.loading, model) }
    }
}

@Composable
private fun DriverRow(driver: AdminDriverRow, loading: Boolean, model: AdminModel) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(driver.profile?.fullName ?: "未填写姓名", fontWeight = FontWeight.SemiBold)
                Text("电话：${driver.profile?.phone ?: "-"}　驾驶证：${driver.licenseNumber ?: "-"}", style = MaterialTheme.typography.bodySmall)
                Text("状态：${driver.verificationStatus.label()}　在线：${driver.onlineStatus.name.lowercase()}", style = MaterialTheme.typography.bodySmall)
            }
            when (driver.verificationStatus) {
                DriverVerificationStatus.PENDING, DriverVerificationStatus.REJECTED -> {
                    OutlinedButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.APPROVED) }, enabled = !loading) { Text("通过") }
                    if (driver.verificationStatus == DriverVerificationStatus.PENDING) {
                        TextButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.REJECTED) }, enabled = !loading) { Text("驳回") }
                    }
                }
                DriverVerificationStatus.APPROVED ->
                    TextButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.SUSPENDED) }, enabled = !loading) { Text("停用") }
                DriverVerificationStatus.SUSPENDED ->
                    OutlinedButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.APPROVED) }, enabled = !loading) { Text("恢复") }
            }
        }
    }
}

private fun DriverVerificationStatus.label() = when (this) {
    DriverVerificationStatus.PENDING -> "待审核"
    DriverVerificationStatus.APPROVED -> "已通过"
    DriverVerificationStatus.REJECTED -> "已驳回"
    DriverVerificationStatus.SUSPENDED -> "已停用"
}
