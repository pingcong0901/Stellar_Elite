package com.transitpulse.admin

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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.AdminDriverRow
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.model.City
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.update.AppBuildInfo
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.OrderCard
import com.transitpulse.designsystem.SettingsButton
import com.transitpulse.designsystem.TransitPulseAppShell
import com.transitpulse.designsystem.strings
import com.transitpulse.designsystem.color
import org.koin.compose.koinInject

/** 后台端根界面，Web 与桌面共用。 */
@Composable
fun AdminApp(buildInfo: AppBuildInfo? = null) {
    TransitPulseAppShell(buildInfo = buildInfo, role = UserRole.ADMIN, appTitle = { it.adminTitle }, appSubtitle = { it.adminTagline }) { profile, session ->
        AdminHome(profile, session)
    }
}

@Composable
private fun AdminHome(profile: Profile, session: SessionController) {
    val ordersRepo: OrderRepository = koinInject()
    val driversRepo: DriverRepository = koinInject()
    val reference: ReferenceRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val currentStrings by rememberUpdatedState(t)
    val model = remember { AdminModel(ordersRepo, driversRepo, reference, scope) { currentStrings } }
    val state by model.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { model.loadCities() }
    LaunchedEffect(tab) { if (tab == 0) model.loadOrders() else model.loadDrivers() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t.adminTitle, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Text(profile.fullName ?: t.adminDefaultName, modifier = Modifier.padding(end = 8.dp))
            SettingsButton(session)
            TextButton(onClick = session::signOut) { Text(t.signOut) }
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(t.tabOrders) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(t.tabDrivers) })
        }
        Column(Modifier.padding(16.dp).widthIn(max = 960.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ErrorText(state.error)
            if (tab == 0) OrdersPanel(state, model) else DriversPanel(state, model)
        }
    }
}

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
            OrderCard(order) {
                if (order.status.isCancellable) {
                    OutlinedButton(onClick = { model.cancelOrder(order) }, enabled = !state.loading) { Text(t.adminCancel) }
                }
            }
        }
    }
}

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
        items(state.drivers, key = { it.id }) { DriverRow(it, state.cities, state.loading, model) }
    }
}

@Composable
private fun DriverRow(driver: AdminDriverRow, cities: List<City>, loading: Boolean, model: AdminModel) {
    val t = strings
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(driver.profile?.fullName ?: t.unnamed, fontWeight = FontWeight.SemiBold)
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
