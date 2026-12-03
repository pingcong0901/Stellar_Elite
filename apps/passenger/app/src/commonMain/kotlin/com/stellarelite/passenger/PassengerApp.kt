package com.stellarelite.passenger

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stellarelite.core.data.OrderRepository
import com.stellarelite.core.model.Order
import com.stellarelite.core.model.Profile
import com.stellarelite.core.model.UserRole
import com.stellarelite.core.model.VehicleClass
import com.stellarelite.core.presentation.SessionController
import com.stellarelite.core.update.AppBuildInfo
import com.stellarelite.designsystem.ErrorText
import com.stellarelite.designsystem.OrderCard
import com.stellarelite.designsystem.PrimaryButton
import com.stellarelite.designsystem.StellarAppShell
import org.koin.compose.koinInject

/** 客户端（乘客）根界面，Android / iOS / 桌面预览共用。 */
@Composable
fun PassengerApp(buildInfo: AppBuildInfo? = null) {
    StellarAppShell(buildInfo = buildInfo, role = UserRole.PASSENGER, appTitle = "星域臻旅", appSubtitle = "臻享每一程") { profile, session ->
        PassengerHome(profile, session)
    }
}

@Composable
private fun PassengerHome(profile: Profile, session: SessionController) {
    val repo: OrderRepository = koinInject()
    val scope = rememberCoroutineScope()
    val model = remember { PassengerHomeModel(repo, scope) }
    val state by model.state.collectAsState()
    LaunchedEffect(Unit) { model.refresh() }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("您好，${profile.fullName ?: "尊贵的客人"}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = session::signOut) { Text("退出") }
            }
        }
        item { ErrorText(state.error) }
        item {
            val active = state.activeOrder
            if (active != null) ActiveOrderPanel(active, state.loading, onCancel = { model.cancel("乘客取消") })
            else CallCarPanel(state.loading) { from, to, cls, note -> model.callCar(from, to, cls, note) }
        }
        if (state.history.isNotEmpty()) {
            item { Text("历史行程", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(state.history, key = { it.id }) { OrderCard(it) }
        }
    }
}

@Composable
private fun ActiveOrderPanel(order: Order, loading: Boolean, onCancel: () -> Unit) {
    OrderCard(order) {
        val hint = when (order.status) {
            com.stellarelite.core.model.OrderStatus.PENDING -> "正在为您匹配专属司机…"
            com.stellarelite.core.model.OrderStatus.ASSIGNED -> "司机已接单，即将出发"
            com.stellarelite.core.model.OrderStatus.DRIVER_ARRIVING -> "司机正在赶来"
            com.stellarelite.core.model.OrderStatus.DRIVER_ARRIVED -> "司机已到达上车点，请尽快上车"
            com.stellarelite.core.model.OrderStatus.IN_PROGRESS -> "行程进行中，祝您旅途愉快"
            else -> ""
        }
        Text(hint, color = MaterialTheme.colorScheme.primary)
        if (order.status.isCancellable) {
            OutlinedButton(onClick = onCancel, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text("取消订单") }
        }
    }
}

@Composable
private fun CallCarPanel(loading: Boolean, onCall: (Place, Place, VehicleClass, String?) -> Unit) {
    var from by remember { mutableStateOf<Place?>(null) }
    var to by remember { mutableStateOf<Place?>(null) }
    var vehicleClass by remember { mutableStateOf(VehicleClass.PREMIUM) }
    var note by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("上车地点", fontWeight = FontWeight.SemiBold)
        PlacePicker(selected = from, onSelect = { from = it })
        Text("目的地", fontWeight = FontWeight.SemiBold)
        PlacePicker(selected = to, onSelect = { to = it })
        Text("车型", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VehicleClass.entries.forEach { cls ->
                FilterChip(selected = vehicleClass == cls, onClick = { vehicleClass = cls }, label = { Text(cls.displayName) })
            }
        }
        OutlinedTextField(note, { note = it }, label = { Text("备注（选填，如航班号、举牌接机）") }, modifier = Modifier.fillMaxWidth())
        val f = from
        val t = to
        PrimaryButton(
            text = "立即用车",
            loading = loading,
            enabled = f != null && t != null && f != t,
            onClick = { if (f != null && t != null) onCall(f, t, vehicleClass, note) },
        )
    }
}

@Composable
private fun PlacePicker(selected: Place?, onSelect: (Place) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PresetPlaces.forEach { place ->
            FilterChip(selected = selected == place, onClick = { onSelect(place) }, label = { Text(place.name) })
        }
    }
}
