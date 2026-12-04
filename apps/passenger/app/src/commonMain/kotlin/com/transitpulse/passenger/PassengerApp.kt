package com.transitpulse.passenger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.model.City
import com.transitpulse.core.model.FareRule
import com.transitpulse.core.model.GeoPoint
import com.transitpulse.core.model.PublicCompany
import com.transitpulse.core.model.distanceKm
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.update.AppBuildInfo
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.fareText
import com.transitpulse.designsystem.OrderCard
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.SettingsButton
import com.transitpulse.designsystem.strings
import com.transitpulse.designsystem.TransitPulseAppShell
import org.koin.compose.koinInject

/** 客户端（乘客）根界面，Android / iOS / 桌面预览共用。 */
@Composable
fun PassengerApp(buildInfo: AppBuildInfo? = null) {
    TransitPulseAppShell(buildInfo = buildInfo, role = UserRole.PASSENGER, appTitle = { it.appName }, appSubtitle = { it.passengerTagline }) { profile, session ->
        PassengerHome(profile, session)
    }
}

@Composable
private fun PassengerHome(profile: Profile, session: SessionController) {
    val repo: OrderRepository = koinInject()
    val reference: ReferenceRepository = koinInject()
    val companyRepo: CompanyRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val currentStrings by rememberUpdatedState(t)
    val model = remember { PassengerHomeModel(repo, reference, companyRepo, scope) { currentStrings } }
    val state by model.state.collectAsState()
    LaunchedEffect(Unit) { model.refresh() }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t.greeting(profile.fullName), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                SettingsButton(session)
                TextButton(onClick = session::signOut) { Text(t.signOut) }
            }
        }
        item { ErrorText(state.error) }
        item {
            val active = state.activeOrder
            if (active != null) {
                ActiveOrderPanel(active, state.companies.firstOrNull { it.id == active.companyId }, state.loading,
                    onCancel = { model.cancel(t.passengerCancelReason) })
            } else {
                CallCarPanel(state, model::loadFares) { companyId, from, to, cls, note -> model.callCar(companyId, from, to, cls, note) }
            }
        }
        if (state.history.isNotEmpty()) {
            item { Text(t.history, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(state.history, key = { it.id }) { OrderCard(it, carrierName = state.companyName(it.companyId, t)) }
        }
    }
}

@Composable
private fun ActiveOrderPanel(order: Order, carrier: PublicCompany?, loading: Boolean, onCancel: () -> Unit) {
    val t = strings
    OrderCard(order, carrierName = carrier?.name(t.language)) {
        carrier?.let { Text(t.operatorInfo(it.licenseNo, it.contactPhone), style = MaterialTheme.typography.bodySmall) }
        Text(t.passengerHint(order.status), color = MaterialTheme.colorScheme.primary)
        if (order.status.isCancellable) {
            OutlinedButton(onClick = onCancel, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(t.cancelOrder) }
        }
    }
}

@Composable
private fun CallCarPanel(
    state: PassengerHomeState,
    loadFares: (String) -> Unit,
    onCall: (String, Place, Place, VehicleClass, String?) -> Unit,
) {
    val t = strings
    val cities = state.cities
    var cityCode by remember { mutableStateOf("KUL") }
    var companyId by remember { mutableStateOf<String?>(null) }
    var from by remember { mutableStateOf<Place?>(null) }
    var to by remember { mutableStateOf<Place?>(null) }
    var vehicleClass by remember { mutableStateOf<VehicleClass?>(null) }
    var note by remember { mutableStateOf("") }

    val operators = state.operatorsIn(cityCode)
    // 当前城市只有一家公司时自动选中；所选公司不在本城市时清空
    LaunchedEffect(cityCode, operators.map { it.id }) {
        if (companyId == null || operators.none { it.id == companyId }) companyId = operators.singleOrNull()?.id
    }
    LaunchedEffect(companyId) { companyId?.let(loadFares) }
    val company = operators.firstOrNull { it.id == companyId }
    val rules: List<FareRule> = company?.let { c -> state.fares[c.id].orEmpty().filter { it.cityCode == cityCode } }.orEmpty()
    LaunchedEffect(rules.map { it.vehicleClass }) {
        if (vehicleClass !in rules.map { it.vehicleClass }) vehicleClass = rules.firstOrNull()?.vehicleClass
    }
    val currency = cities.firstOrNull { it.code == cityCode }?.currency

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (cities.size > 1) {
            Text(t.city, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cities.forEach { c ->
                    FilterChip(
                        selected = cityCode == c.code,
                        onClick = { if (cityCode != c.code) { cityCode = c.code; from = null; to = null } },
                        label = { Text("${c.name(t.language)} · ${c.currency.name}") },
                    )
                }
            }
        }

        Text(t.operator, fontWeight = FontWeight.SemiBold)
        if (operators.isEmpty()) {
            Text(if (state.loading) t.loading else t.noOperatorInCity, style = MaterialTheme.typography.bodySmall)
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                operators.forEach { c ->
                    FilterChip(selected = companyId == c.id, onClick = { companyId = c.id }, label = { Text(c.name(t.language)) })
                }
            }
        }
        company?.let { CarrierNotice(it) }

        val places = PresetPlaces.filter { it.cityCode == cityCode }
        Text(t.pickup, fontWeight = FontWeight.SemiBold)
        PlacePicker(places, selected = from, onSelect = { from = it })
        Text(t.dropoff, fontWeight = FontWeight.SemiBold)
        PlacePicker(places, selected = to, onSelect = { to = it })

        val f = from
        val d = to
        val km = if (f != null && d != null && f != d) distanceKm(GeoPoint(f.lat, f.lng), GeoPoint(d.lat, d.lng)) else null
        if (company != null) {
            Text(t.vehicleType, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rules.forEach { rule ->
                    val price = if (km != null && currency != null) " · " + t.estimate(fareText(rule.estimate(km), currency)) else ""
                    FilterChip(
                        selected = vehicleClass == rule.vehicleClass,
                        onClick = { vehicleClass = rule.vehicleClass },
                        label = { Text(t.vehicleClass(rule.vehicleClass) + price) },
                    )
                }
            }
        }
        OutlinedTextField(note, { note = it }, label = { Text(t.noteHint) }, modifier = Modifier.fillMaxWidth())
        val cls = vehicleClass
        PrimaryButton(
            text = t.callNow,
            loading = state.loading,
            enabled = company != null && cls != null && km != null,
            onClick = { if (company != null && cls != null && f != null && d != null) onCall(company.id, f, d, cls, note) },
        )
    }
}

/** 承运方信息与平台声明：途脉只提供技术服务，运输服务由所选公司提供。 */
@Composable
private fun CarrierNotice(company: PublicCompany) {
    val t = strings
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t.carrier(company.name(t.language)), fontWeight = FontWeight.SemiBold)
            Text(t.operatorInfo(company.licenseNo, company.contactPhone), style = MaterialTheme.typography.bodySmall)
            Text(t.platformDisclaimer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlacePicker(places: List<Place>, selected: Place?, onSelect: (Place) -> Unit) {
    val lang = strings.language
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        places.forEach { place ->
            FilterChip(selected = selected == place, onClick = { onSelect(place) }, label = { Text(place.name(lang)) })
        }
    }
}
