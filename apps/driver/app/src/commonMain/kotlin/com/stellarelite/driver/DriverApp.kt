package com.stellarelite.driver

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.stellarelite.core.data.DriverRepository
import com.stellarelite.core.data.OrderRepository
import com.stellarelite.core.data.ReferenceRepository
import com.stellarelite.core.model.DriverOnlineStatus
import com.stellarelite.core.model.DriverVerificationStatus
import com.stellarelite.core.model.OrderStatus
import com.stellarelite.core.model.Profile
import com.stellarelite.core.model.UserRole
import com.stellarelite.core.model.VehicleClass
import com.stellarelite.core.presentation.SessionController
import com.stellarelite.core.update.AppBuildInfo
import com.stellarelite.designsystem.ErrorText
import com.stellarelite.designsystem.OrderCard
import com.stellarelite.designsystem.PrimaryButton
import com.stellarelite.designsystem.SettingsButton
import com.stellarelite.designsystem.strings
import com.stellarelite.designsystem.StatusChip
import com.stellarelite.designsystem.StellarAppShell
import com.stellarelite.designsystem.StellarColors
import org.koin.compose.koinInject

/** 司机端根界面，Android / iOS / 桌面预览共用。 */
@Composable
fun DriverApp(buildInfo: AppBuildInfo? = null) {
    StellarAppShell(buildInfo = buildInfo, role = UserRole.DRIVER, appTitle = { it.driverTitle }, appSubtitle = { it.driverTagline }) { profile, session ->
        DriverHome(profile, session)
    }
}

@Composable
private fun DriverHome(profile: Profile, session: SessionController) {
    val driversRepo: DriverRepository = koinInject()
    val ordersRepo: OrderRepository = koinInject()
    val reference: ReferenceRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val currentStrings by rememberUpdatedState(t)
    val model = remember { DriverHomeModel(driversRepo, ordersRepo, reference, scope) { currentStrings } }
    val state by model.state.collectAsState()
    LaunchedEffect(Unit) { model.refresh() }

    val driver = state.driver
    val approved = driver?.verificationStatus == DriverVerificationStatus.APPROVED

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(profile.fullName ?: t.driverDefaultName, style = MaterialTheme.typography.titleLarge)
                    driver?.let { VerificationChip(it.verificationStatus) }
                    driver?.let { d ->
                        val cityName = state.cities.firstOrNull { it.code == d.cityCode }?.name(t.language)
                        Text(t.operatingCity(cityName), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (approved) {
                    Text(if (state.isOnline) t.onDuty else t.offDuty, modifier = Modifier.padding(end = 8.dp))
                    Switch(
                        checked = state.isOnline,
                        enabled = !state.loading && driver?.onlineStatus != DriverOnlineStatus.BUSY,
                        onCheckedChange = model::setOnline,
                    )
                }
                SettingsButton(session)
                TextButton(onClick = session::signOut) { Text(t.signOut) }
            }
        }
        item { ErrorText(state.error) }

        if (driver != null && !approved) {
            item { Text(t.awaitingVerification, color = MaterialTheme.colorScheme.secondary) }
        }
        if (state.vehicles.isEmpty()) {
            item { AddVehicleForm(state.loading, model::addVehicle) }
        } else {
            item { Text(t.myVehicles(state.vehicles.joinToString { "${it.plateNumber} (${t.vehicleClass(it.vehicleClass)})" }), style = MaterialTheme.typography.bodySmall) }
        }

        val active = state.activeOrder
        if (active != null) {
            item {
                OrderCard(active) {
                    active.passengerNote?.let { Text(t.passengerNote(it), style = MaterialTheme.typography.bodySmall) }
                    val next = OrderStatus.driverNextStep(active.status)
                    if (next != null) {
                        PrimaryButton(text = t.driverNextStep(next), loading = state.loading, onClick = model::advance)
                    }
                }
            }
        } else if (state.isOnline) {
            item { Text(t.pendingOrders(state.pendingOrders.size), style = MaterialTheme.typography.titleMedium) }
            if (state.pendingOrders.isEmpty()) item { Text(t.noPendingOrders, style = MaterialTheme.typography.bodySmall) }
            items(state.pendingOrders, key = { it.id }) { order ->
                OrderCard(order) { PrimaryButton(text = t.acceptNow, loading = state.loading, onClick = { model.accept(order) }) }
            }
        }
    }
}

@Composable
private fun VerificationChip(status: DriverVerificationStatus) = StatusChip(
    strings.verification(status),
    when (status) {
        DriverVerificationStatus.PENDING -> StellarColors.Warning
        DriverVerificationStatus.APPROVED -> StellarColors.Success
        DriverVerificationStatus.REJECTED, DriverVerificationStatus.SUSPENDED -> StellarColors.Danger
    },
)

@Composable
private fun AddVehicleForm(loading: Boolean, onSubmit: (String, String, String, String?, VehicleClass) -> Unit) {
    var plate by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var modelName by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("") }
    var cls by remember { mutableStateOf(VehicleClass.PREMIUM) }
    val t = strings
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t.registerVehicle, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(plate, { plate = it }, label = { Text(t.plateNumber) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(brand, { brand = it }, label = { Text(t.brandHint) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(modelName, { modelName = it }, label = { Text(t.modelHint) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(color, { color = it }, label = { Text(t.colorOptional) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VehicleClass.entries.forEach { c -> FilterChip(selected = cls == c, onClick = { cls = c }, label = { Text(t.vehicleClass(c)) }) }
            }
            PrimaryButton(
                text = t.submit,
                loading = loading,
                enabled = plate.isNotBlank() && brand.isNotBlank() && modelName.isNotBlank(),
                onClick = { onSubmit(plate, brand, modelName, color.ifBlank { null }, cls) },
            )
        }
    }
}
