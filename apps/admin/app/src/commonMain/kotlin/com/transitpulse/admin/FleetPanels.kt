package com.transitpulse.admin

import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.i18n.chat
import com.transitpulse.designsystem.SearchField
import com.transitpulse.designsystem.PlatformSegmented
import com.transitpulse.designsystem.RefreshableBox
import androidx.compose.foundation.layout.fillMaxSize
import com.transitpulse.core.i18n.advanced
import com.transitpulse.designsystem.LocalAccessGate
import androidx.compose.runtime.mutableIntStateOf
import com.transitpulse.core.model.OrgAssignment
import com.transitpulse.core.data.AdvancedRepository
import org.koin.compose.koinInject
import com.transitpulse.core.model.Feature
import com.transitpulse.designsystem.LocalEntitlements
import com.transitpulse.designsystem.allows

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.AdminDriverRow
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.model.DriverDocument
import com.transitpulse.core.model.DriverHrUpdate
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.EmploymentStatus
import com.transitpulse.core.model.ExpiryLevel
import com.transitpulse.core.model.FleetStatus
import com.transitpulse.core.model.ReportRow
import com.transitpulse.core.model.ServiceType
import com.transitpulse.core.model.Vehicle
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.model.VehicleMaintenance
import com.transitpulse.core.model.expiryLevel
import com.transitpulse.core.model.formatMoney
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.parseDateOrNull
import com.transitpulse.core.model.today
import com.transitpulse.designsystem.BrandColors
import com.transitpulse.designsystem.ExpiryChips
import com.transitpulse.designsystem.FormField
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.dateInput
import com.transitpulse.designsystem.decimalInput
import com.transitpulse.designsystem.digitsInput
import com.transitpulse.designsystem.isValidDateOrBlank
import com.transitpulse.designsystem.shortText
import com.transitpulse.designsystem.strings

// =====================================================================
// 司机人事
// =====================================================================

private fun EmploymentStatus.color() = when (this) {
    EmploymentStatus.ACTIVE -> BrandColors.Success
    EmploymentStatus.ON_LEAVE -> BrandColors.Warning
    EmploymentStatus.RESIGNED -> androidx.compose.ui.graphics.Color.Gray
}

private fun DriverVerificationStatus.color() = when (this) {
    DriverVerificationStatus.PENDING -> BrandColors.Warning
    DriverVerificationStatus.APPROVED -> BrandColors.Success
    DriverVerificationStatus.REJECTED, DriverVerificationStatus.SUSPENDED -> BrandColors.Danger
}

private fun AdminDriverRow.docs(f: com.transitpulse.core.i18n.FleetStrings) = listOf(
    f.driverDoc(DriverDocument.LICENSE) to licenseExpiry,
    f.driverDoc(DriverDocument.PSV) to psvExpiry,
)

@Composable
internal fun DriversPanel(state: AdminState, model: AdminModel) {
    val t = strings
    val f = t.fleet
    var editing by remember { mutableStateOf<AdminDriverRow?>(null) }
    var query by remember { mutableStateOf("") }
    // 顶部搜索栏 → 筛选栏 → 司机列表
    SearchField(query, { query = it }, f.searchDrivers)
    val statuses = DriverVerificationStatus.entries
    PlatformSegmented(listOf(t.all) + statuses.map { t.adminVerification(it) },
        state.driverFilter?.let { statuses.indexOf(it) + 1 } ?: 0,
        { i -> model.setDriverFilter(if (i == 0) null else statuses[i - 1]) }, Modifier.fillMaxWidth())
    val q = query.trim()
    val list = state.drivers.filter { state.driverFilter == null || it.verificationStatus == state.driverFilter }
        .filter { d ->
            q.isEmpty() || listOfNotNull(d.name, d.employeeNo, d.profile?.phone, d.licenseNumber,
                state.vehicles.firstOrNull { it.driverId == d.id }?.plateNumber).any { it.contains(q, ignoreCase = true) }
        }
        .sortedWith(compareBy({ it.employmentStatus == EmploymentStatus.RESIGNED }, { it.name.orEmpty() }))
    RefreshableBox({ model.loadFleet() }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (list.isEmpty()) item { Text(if (state.loading) t.loading else if (q.isNotEmpty()) t.chat.noResults else t.noDrivers) }
            items(list, key = { it.id }) { driver ->
                DriverCard(driver, state, model, onEdit = { editing = driver })
            }
            state.myCompany?.let { item { Text(f.inviteDriversHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
    }
    editing?.let { d -> DriverHrDialog(d, model) { editing = null } }
}

@Composable
private fun DriverCard(driver: AdminDriverRow, state: AdminState, model: AdminModel, onEdit: () -> Unit) {
    val t = strings
    val f = t.fleet
    val loading = state.loading
    val jobs = state.upcoming.filter { it.driverId == driver.id }.sortedBy { it.scheduledAt }
    var showSchedule by remember(driver.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(driver.name ?: t.unnamed, fontWeight = FontWeight.SemiBold)
                driver.employeeNo?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    StatusChip(f.employment(driver.employmentStatus), driver.employmentStatus.color())
                    Text(" ")
                    StatusChip(t.adminVerification(driver.verificationStatus), driver.verificationStatus.color())
                }
            }
            if (state.isPlatform) state.companyName(driver.profile?.companyId, t)?.let {
                Text(t.carrier(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
            Text(t.driverContact(driver.profile?.phone, driver.licenseNumber), style = MaterialTheme.typography.bodySmall)
            ExpiryChips(driver.docs(f))
            if (!state.isPlatform) {
                TextButton(onClick = { showSchedule = !showSchedule }) { Text(f.upcomingJobs(jobs.size)) }
                if (showSchedule) jobs.forEach { o ->
                    Text("${o.scheduledAt?.shortText() ?: f.noTime}　${f.serviceType(o.serviceType)}　${o.customerName.orEmpty()}　${o.pickupAddress}",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                if (!state.isPlatform) OutlinedButton(onClick = onEdit, enabled = !loading) { Text(f.editHr) }
            }
        }
    }
}

@Composable
private fun DriverHrDialog(driver: AdminDriverRow, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    val f = t.fleet
    var employeeNo by remember { mutableStateOf(driver.employeeNo.orEmpty()) }
    var status by remember { mutableStateOf(driver.employmentStatus) }
    var idNo by remember { mutableStateOf(driver.idNumber.orEmpty()) }
    var licenseNo by remember { mutableStateOf(driver.licenseNumber.orEmpty()) }
    var licenseClass by remember { mutableStateOf(driver.licenseClass.orEmpty()) }
    var licenseExpiry by remember { mutableStateOf(driver.licenseExpiry?.toString().orEmpty()) }
    var psvExpiry by remember { mutableStateOf(driver.psvExpiry?.toString().orEmpty()) }
    var joined by remember { mutableStateOf(driver.joinedOn?.toString().orEmpty()) }
    var emergency by remember { mutableStateOf(driver.emergencyContact.orEmpty()) }
    var note by remember { mutableStateOf(driver.hrNote.orEmpty()) }
    val originalOrg = OrgAssignment(driver.departmentId, driver.branchId)
    var org by remember { mutableStateOf(originalOrg) }
    val orgData = rememberOrg()
    val advanced: AdvancedRepository = koinInject()
    val datesOk = listOf(licenseExpiry, psvExpiry, joined).all { it.isValidDateOrBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${f.editHr} · ${driver.name ?: t.unnamed}") },
        text = {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow(EmploymentStatus.entries, status, { f.employment(it) }) { status = it }
                FormField(f.employeeNo, employeeNo, { employeeNo = it })
                FormField(f.idNumber, idNo, { idNo = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormField(f.licenseNumber, licenseNo, { licenseNo = it }, Modifier.weight(1.4f))
                    FormField(f.licenseClass, licenseClass, { licenseClass = it }, Modifier.weight(1f))
                }
                DateField(f.licenseExpiry, licenseExpiry) { licenseExpiry = it }
                DateField(f.psvExpiry, psvExpiry) { psvExpiry = it }
                DateField(f.joinedOn, joined) { joined = it }
                OrgAssignFields(orgData, org) { org = it }
                FormField(f.emergencyContact, emergency, { emergency = it })
                FormField(f.hrNote, note, { note = it }, singleLine = false)
            }
        },
        confirmButton = {
            TextButton(enabled = datesOk, onClick = {
                model.saveDriverHr(driver.id, DriverHrUpdate(
                    employeeNo = employeeNo.trim().ifEmpty { null }, employmentStatus = status, idNumber = idNo.trim().ifEmpty { null },
                    licenseNumber = licenseNo.trim().ifEmpty { null }, licenseClass = licenseClass.trim().ifEmpty { null },
                    licenseExpiry = parseDateOrNull(licenseExpiry), psvExpiry = parseDateOrNull(psvExpiry), joinedOn = parseDateOrNull(joined),
                    emergencyContact = emergency.trim().ifEmpty { null }, hrNote = note.trim().ifEmpty { null },
                ), onDismiss) { if (org != originalOrg) advanced.assignDriver(driver.id, org) }
            }) { Text(t.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

@Composable
private fun DateField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    // 用系统日期选择（iOS 原生）；表单内部仍以 yyyy-MM-dd 文本保存
    val date = runCatching { kotlinx.datetime.LocalDate.parse(value.trim()) }.getOrNull()
    com.transitpulse.designsystem.DateField(label, date, { onChange(it?.toString().orEmpty()) }, modifier = modifier)
}

// =====================================================================
// 车辆车队
// =====================================================================

private fun FleetStatus.color() = when (this) {
    FleetStatus.ACTIVE -> BrandColors.Success
    FleetStatus.MAINTENANCE -> BrandColors.Warning
    FleetStatus.RETIRED -> androidx.compose.ui.graphics.Color.Gray
}

private fun Vehicle.docs(f: com.transitpulse.core.i18n.FleetStrings) = documents().map { (d, date) -> f.vehicleDoc(d) to date }

@Composable
internal fun VehiclesPanel(state: AdminState, model: AdminModel, creating: Boolean, onCreating: (Boolean) -> Unit) {
    val t = strings
    val f = t.fleet
    var editing by remember { mutableStateOf<Vehicle?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    var maintenanceOf by remember { mutableStateOf<Vehicle?>(null) }
    val warnings = state.vehicles.filter { it.fleetStatus != FleetStatus.RETIRED }.sumOf { v ->
        v.documents().count { (_, d) -> expiryLevel(d)?.let { it != ExpiryLevel.OK } == true }
    }
    // 顶部搜索栏 → 筛选栏 → 车辆列表（添加车辆在右上角圆形按钮）
    SearchField(query, { query = it }, f.searchVehicles)
    val statuses = FleetStatus.entries
    PlatformSegmented(listOf(t.all) + statuses.map { f.fleetStatus(it) }, filter, { filter = it }, Modifier.fillMaxWidth())
    if (warnings > 0) StatusChip(f.expiringSummary(warnings), BrandColors.Warning)
    val q = query.trim()
    val list = state.vehicles
        .filter { filter == 0 || it.fleetStatus == statuses[filter - 1] }
        .filter { v ->
            q.isEmpty() || listOfNotNull(v.plateNumber, v.brand, v.model, v.color, state.driverName(v.driverId))
                .any { it.contains(q, ignoreCase = true) }
        }
        .sortedWith(compareBy({ it.fleetStatus.ordinal }, { it.plateNumber }))
    RefreshableBox({ model.loadFleet() }, Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (list.isEmpty()) item { Text(if (state.loading) t.loading else if (q.isNotEmpty() || filter != 0) t.chat.noResults else f.noVehicles) }
        items(list, key = { it.id }) { v ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(v.plateNumber, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("${v.brand} ${v.model}${v.color?.let { " · $it" } ?: ""}", modifier = Modifier.weight(1f))
                        StatusChip(f.fleetStatus(v.fleetStatus), v.fleetStatus.color())
                    }
                    Text(listOf(t.vehicleClass(v.vehicleClass), f.vehicleSummary(v.seats, v.year, v.odometerKm)).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                    state.driverName(v.driverId)?.let { Text("${f.defaultDriver}：$it", style = MaterialTheme.typography.bodySmall) }
                    ExpiryChips(v.docs(f))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { editing = v }, enabled = !state.loading) { Text(t.edit) }
                        if (LocalEntitlements.current.allows(Feature.MAINTENANCE)) {
                            TextButton(onClick = { maintenanceOf = v; model.loadMaintenance(v.id) }) { Text(f.maintenance) }
                        } else {
                            Text("🔒 " + strings.workspace.lockedFeature(Feature.MAINTENANCE), style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.align(Alignment.CenterVertically))
                        }
                    }
                }
            }
        }
    }
    }
    if (creating || editing != null) {
        VehicleDialog(editing, state, model) { onCreating(false); editing = null }
    }
    maintenanceOf?.let { v -> MaintenanceDialog(v, state, model) { maintenanceOf = null } }
}

@Composable
private fun VehicleDialog(vehicle: Vehicle?, state: AdminState, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    val f = t.fleet
    val companyId = state.companyId ?: return
    var plate by remember { mutableStateOf(vehicle?.plateNumber.orEmpty()) }
    var brand by remember { mutableStateOf(vehicle?.brand.orEmpty()) }
    var modelName by remember { mutableStateOf(vehicle?.model.orEmpty()) }
    var color by remember { mutableStateOf(vehicle?.color.orEmpty()) }
    var cls by remember { mutableStateOf(vehicle?.vehicleClass ?: VehicleClass.BUSINESS_VAN) }
    var status by remember { mutableStateOf(vehicle?.fleetStatus ?: FleetStatus.ACTIVE) }
    var driverId by remember { mutableStateOf(vehicle?.driverId) }
    var seats by remember { mutableStateOf(vehicle?.seats?.toString().orEmpty()) }
    var year by remember { mutableStateOf(vehicle?.year?.toString().orEmpty()) }
    var roadTax by remember { mutableStateOf(vehicle?.roadTaxExpiry?.toString().orEmpty()) }
    var insurance by remember { mutableStateOf(vehicle?.insuranceExpiry?.toString().orEmpty()) }
    var permitNo by remember { mutableStateOf(vehicle?.permitNo.orEmpty()) }
    var permit by remember { mutableStateOf(vehicle?.permitExpiry?.toString().orEmpty()) }
    var inspection by remember { mutableStateOf(vehicle?.inspectionExpiry?.toString().orEmpty()) }
    var odometer by remember { mutableStateOf(vehicle?.odometerKm?.toString().orEmpty()) }
    var note by remember { mutableStateOf(vehicle?.note.orEmpty()) }
    val originalOrg = OrgAssignment(vehicle?.departmentId, vehicle?.branchId)
    var org by remember { mutableStateOf(originalOrg) }
    val orgData = rememberOrg()
    val advanced: AdvancedRepository = koinInject()
    val datesOk = listOf(roadTax, insurance, permit, inspection).all { it.isValidDateOrBlank() }
    val drivers = state.drivers.filter { it.employmentStatus != EmploymentStatus.RESIGNED }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (vehicle == null) f.newVehicle else "${f.editVehicle} ${vehicle.plateNumber}") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormField(f.plateNumber, plate, { plate = it.uppercase() })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormField(f.brand, brand, { brand = it }, Modifier.weight(1f))
                    FormField(f.model, modelName, { modelName = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormField(f.color, color, { color = it }, Modifier.weight(1f))
                    FormField(f.seats, seats, { seats = it.digitsInput().take(2) }, Modifier.weight(1f), KeyboardType.Number)
                    FormField(f.year, year, { year = it.digitsInput().take(4) }, Modifier.weight(1f), KeyboardType.Number)
                }
                ChipRow(VehicleClass.entries, cls, { t.vehicleClass(it) }) { cls = it }
                ChipRow(FleetStatus.entries, status, { f.fleetStatus(it) }) { status = it }
                OrgAssignFields(orgData, org) { org = it }
                Text(f.defaultDriver, style = MaterialTheme.typography.titleSmall)
                ChipRow(listOf<String?>(null) + drivers.map { it.id }, driverId, { id -> id?.let { state.driverName(it) ?: t.unnamed } ?: f.none }) { driverId = it }
                DateField(f.expiryField(f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.ROAD_TAX)), roadTax) { roadTax = it }
                DateField(f.expiryField(f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.INSURANCE)), insurance) { insurance = it }
                FormField(f.permitNo, permitNo, { permitNo = it })
                DateField(f.expiryField(f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.PERMIT)), permit) { permit = it }
                DateField(f.expiryField(f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.INSPECTION)), inspection) { inspection = it }
                FormField(f.odometer, odometer, { odometer = it.digitsInput() }, keyboard = KeyboardType.Number)
                FormField(f.note, note, { note = it }, singleLine = false)
            }
        },
        confirmButton = {
            TextButton(enabled = datesOk && plate.isNotBlank() && brand.isNotBlank() && modelName.isNotBlank(), onClick = {
                model.saveVehicle(FleetRepository.VehicleForm(
                    id = vehicle?.id, companyId = companyId, plateNumber = plate.trim(), brand = brand.trim(), model = modelName.trim(),
                    color = color.trim().ifEmpty { null }, vehicleClass = cls, fleetStatus = status, driverId = driverId,
                    seats = seats.toIntOrNull(), year = year.toIntOrNull(),
                    roadTaxExpiry = parseDateOrNull(roadTax), insuranceExpiry = parseDateOrNull(insurance),
                    permitNo = permitNo.trim().ifEmpty { null }, permitExpiry = parseDateOrNull(permit),
                    inspectionExpiry = parseDateOrNull(inspection), odometerKm = odometer.toIntOrNull(), note = note.trim().ifEmpty { null },
                ), onDismiss) { saved -> if (org != originalOrg) advanced.assignVehicle(saved.id, org) }
            }) { Text(t.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

@Composable
private fun MaintenanceDialog(vehicle: Vehicle, state: AdminState, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    val f = t.fleet
    val companyId = vehicle.companyId ?: state.companyId ?: return
    val records = state.maintenance[vehicle.id].orEmpty()
    var date by remember { mutableStateOf(today().toString()) }
    var kind by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var vendor by remember { mutableStateOf("") }
    var nextDue by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${f.maintenance} · ${vehicle.plateNumber}") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (records.isEmpty()) Text(f.noMaintenance, style = MaterialTheme.typography.bodySmall)
                records.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${r.serviceDate}　${r.kind}", fontWeight = FontWeight.SemiBold)
                            Text(listOfNotNull(
                                r.odometerKm?.let { "$it km" }, r.cost?.let { it.toString() }, r.vendor,
                                r.nextDueDate?.let { "${f.nextDue} $it" }, r.note,
                            ).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { model.deleteMaintenance(r) }, enabled = !state.loading) { Text(t.remove) }
                    }
                }
                HorizontalDivider()
                Text(f.addMaintenance, style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField(f.serviceDate, date, Modifier.weight(1f)) { date = it }
                    FormField(f.maintenanceKind, kind, { kind = it }, Modifier.weight(1.3f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormField("km", km, { km = it.digitsInput() }, Modifier.weight(1f), KeyboardType.Number)
                    FormField(f.cost, cost, { cost = it.decimalInput() }, Modifier.weight(1f), KeyboardType.Decimal)
                    FormField(f.vendor, vendor, { vendor = it }, Modifier.weight(1.3f))
                }
                DateField(f.nextDue, nextDue) { nextDue = it }
                FormField(f.note, note, { note = it })
                OutlinedButton(
                    enabled = !state.loading && kind.isNotBlank() && date.isNotBlank() && date.isValidDateOrBlank() && nextDue.isValidDateOrBlank(),
                    onClick = {
                        model.addMaintenance(VehicleMaintenance(
                            companyId = companyId, vehicleId = vehicle.id, serviceDate = parseDateOrNull(date)!!, kind = kind.trim(),
                            odometerKm = km.toIntOrNull(), cost = cost.toDoubleOrNull(), vendor = vendor.trim().ifEmpty { null },
                            note = note.trim().ifEmpty { null }, nextDueDate = parseDateOrNull(nextDue),
                        ))
                        kind = ""; km = ""; cost = ""; vendor = ""; nextDue = ""; note = ""
                    },
                ) { Text(f.addMaintenance) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

// =====================================================================
// 营运报表
// =====================================================================

@Composable
internal fun ReportsPanel(state: AdminState, model: AdminModel) {
    val t = strings
    val f = t.fleet
    val a = t.advanced
    val gate = LocalAccessGate.current
    // 0 = 概览（基础）、1 = 趋势（进阶报表）、2 = 多维分析（多维报表）
    var view by remember { mutableIntStateOf(0) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(view == 0, { view = 0 }, label = { Text(f.tabReports) })
        FilterChip(view == 1, { gate.run(Feature.ADVANCED_REPORTS) { view = 1 } }, label = { Text(a.trend) })
        FilterChip(view == 2, { gate.run(Feature.MULTI_REPORTS) { view = 2 } }, label = { Text(a.multiReport) })
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Period.TODAY, Period.PAST_7, Period.THIS_MONTH, Period.LAST_MONTH, Period.THIS_YEAR).forEach { p ->
            FilterChip(selected = state.reportPeriod == p, onClick = { model.loadReport(p) }, label = { Text(f.period(p)) })
        }
        if (view == 0) ExportButton({ exportName(state, "report", state.reportPeriod) }) { reportTable(state.report, t) }
    }
    if (view == 1) { Column(Modifier.verticalScroll(rememberScrollState())) { TrendSection(state) }; return }
    if (view == 2) { Column(Modifier.verticalScroll(rememberScrollState())) { PivotSection(state) }; return }
    Text(f.reportHint, style = MaterialTheme.typography.bodySmall)
    val rows = state.report
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (rows.isEmpty()) item { Text(if (state.loading) t.loading else f.noReport) }
        if (rows.isNotEmpty()) item(key = "compare") { PeriodComparison(state) }
        rows.filter { it.dimension == ReportRow.TOTAL }.forEach { total ->
            item(key = "total-${total.currency}") { TotalCard(total) }
        }
        listOf(
            ReportRow.DRIVER to f.byDriver,
            ReportRow.VEHICLE to f.byVehicle,
            ReportRow.SERVICE to f.byService,
        ).forEach { (dim, title) ->
            val part = rows.filter { it.dimension == dim }
            if (part.isNotEmpty()) {
                item(key = "h-$dim") { Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
                item(key = "table-$dim") { ReportTable(part, dim) }
            }
        }
    }
}

private fun money(amount: Double, currency: String): String =
    runCatching { formatMoney(amount, Currency.valueOf(currency)) }.getOrElse { "$currency $amount" }

@Composable
private fun TotalCard(row: ReportRow) {
    val f = strings.fleet
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(row.currency, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Stat(f.bookings, row.bookings.toString())
                Stat(f.completed, row.completed.toString())
                Stat(f.cancelled, row.cancelled.toString())
                Stat(f.revenue, money(row.revenue, row.currency))
                Stat(f.collected, money(row.collected, row.currency))
                Stat(f.outstanding, money(row.outstanding, row.currency))
                Stat(f.expenses, money(row.expenses, row.currency))
                Stat(f.distance, "${row.distanceKm} km")
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ReportTable(rows: List<ReportRow>, dimension: String) {
    val t = strings
    val f = t.fleet
    val headers = listOf("", f.bookings, f.completed, f.revenue, f.collected, f.expenses, f.distance)
    val widths = listOf(150.dp, 64.dp, 64.dp, 120.dp, 120.dp, 110.dp, 80.dp)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp).horizontalScroll(rememberScrollState())) {
            Row { headers.forEachIndexed { i, h -> Cell(h, widths[i], header = true, start = i == 0) } }
            HorizontalDivider()
            rows.forEach { r ->
                val label = when (dimension) {
                    ReportRow.SERVICE -> runCatching { f.serviceType(ServiceType.entries.first { it.name.lowercase() == r.key }) }.getOrDefault(r.label)
                    else -> r.label.ifBlank { t.unnamed }
                }
                Row {
                    Cell("$label · ${r.currency}", widths[0], start = true)
                    Cell(r.bookings.toString(), widths[1])
                    Cell(r.completed.toString(), widths[2])
                    Cell(money(r.revenue, r.currency), widths[3])
                    Cell(money(r.collected, r.currency), widths[4])
                    Cell(money(r.expenses, r.currency), widths[5])
                    Cell("${r.distanceKm}", widths[6])
                }
            }
        }
    }
}

@Composable
private fun Cell(text: String, width: androidx.compose.ui.unit.Dp, header: Boolean = false, start: Boolean = false) {
    Text(
        text, modifier = Modifier.width(width).padding(vertical = 4.dp, horizontal = 4.dp),
        style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = if (start) TextAlign.Start else TextAlign.End, maxLines = 1,
    )
}
