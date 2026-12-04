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
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.model.City
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.update.AppBuildInfo
import com.transitpulse.designsystem.ErrorText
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
    val scope = rememberCoroutineScope()
    val t = strings
    val currentStrings by rememberUpdatedState(t)
    val model = remember { PassengerHomeModel(repo, reference, scope) { currentStrings } }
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
            if (active != null) ActiveOrderPanel(active, state.loading, onCancel = { model.cancel(t.passengerCancelReason) })
            else CallCarPanel(state.cities, state.loading) { from, to, cls, note -> model.callCar(from, to, cls, note) }
        }
        if (state.history.isNotEmpty()) {
            item { Text(t.history, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(state.history, key = { it.id }) { OrderCard(it) }
        }
    }
}

@Composable
private fun ActiveOrderPanel(order: Order, loading: Boolean, onCancel: () -> Unit) {
    OrderCard(order) {
        Text(strings.passengerHint(order.status), color = MaterialTheme.colorScheme.primary)
        if (order.status.isCancellable) {
            OutlinedButton(onClick = onCancel, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(strings.cancelOrder) }
        }
    }
}

@Composable
private fun CallCarPanel(cities: List<City>, loading: Boolean, onCall: (Place, Place, VehicleClass, String?) -> Unit) {
    val t = strings
    var cityCode by remember { mutableStateOf("KUL") }
    var from by remember { mutableStateOf<Place?>(null) }
    var to by remember { mutableStateOf<Place?>(null) }
    var vehicleClass by remember { mutableStateOf(VehicleClass.PREMIUM) }
    var note by remember { mutableStateOf("") }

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
        val places = PresetPlaces.filter { it.cityCode == cityCode }
        Text(t.pickup, fontWeight = FontWeight.SemiBold)
        PlacePicker(places, selected = from, onSelect = { from = it })
        Text(t.dropoff, fontWeight = FontWeight.SemiBold)
        PlacePicker(places, selected = to, onSelect = { to = it })
        Text(t.vehicleType, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VehicleClass.entries.forEach { cls ->
                FilterChip(selected = vehicleClass == cls, onClick = { vehicleClass = cls }, label = { Text(t.vehicleClass(cls)) })
            }
        }
        OutlinedTextField(note, { note = it }, label = { Text(t.noteHint) }, modifier = Modifier.fillMaxWidth())
        val f = from
        val d = to
        PrimaryButton(
            text = t.callNow,
            loading = loading,
            enabled = f != null && d != null && f != d,
            onClick = { if (f != null && d != null) onCall(f, d, vehicleClass, note) },
        )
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
