package com.transitpulse.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.AdminDriverRow
import com.transitpulse.core.data.AdvancedRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.i18n.advanced
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.model.DriverHrUpdate
import com.transitpulse.core.model.DriverIdentity
import com.transitpulse.core.model.DriverStats
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.EmploymentStatus
import com.transitpulse.core.model.Feature
import com.transitpulse.core.model.FleetStatus
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.OrgAssignment
import com.transitpulse.core.model.Vehicle
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.model.VehicleProfileUpdate
import com.transitpulse.core.model.today
import com.transitpulse.designsystem.BrandColors
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.core.i18n.workspace
import com.transitpulse.designsystem.ExpiryChips
import com.transitpulse.designsystem.FormField
import com.transitpulse.designsystem.LocalBottomBarInset
import com.transitpulse.designsystem.LocalEntitlements
import com.transitpulse.designsystem.PageHeader
import com.transitpulse.designsystem.PlatformSegmented
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.VehicleCertificationEditor
import com.transitpulse.designsystem.allows
import com.transitpulse.designsystem.strings
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.koin.compose.koinInject

// =====================================================================
// 司机卡片 / 司机档案
// =====================================================================

internal fun EmploymentStatus.chipColor() = when (this) {
    EmploymentStatus.ACTIVE -> BrandColors.Success
    EmploymentStatus.ON_LEAVE -> BrandColors.Warning
    EmploymentStatus.SUSPENDED -> BrandColors.Danger
    EmploymentStatus.RESIGNED -> androidx.compose.ui.graphics.Color.Gray
}

internal fun DriverVerificationStatus.chipColor() = when (this) {
    DriverVerificationStatus.PENDING -> BrandColors.Warning
    DriverVerificationStatus.APPROVED -> BrandColors.Success
    DriverVerificationStatus.REJECTED, DriverVerificationStatus.SUSPENDED -> BrandColors.Danger
}

/** 本月第一天与最后一天。 */
internal fun thisMonth(): Pair<LocalDate, LocalDate> {
    val d = today()
    val first = LocalDate(d.year, d.month, 1)
    return first to first.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
}

/** 本月的司机统计（出勤 / 排班、完成任务、履约失当）；[reloadKey] 变化时重新读取。 */
@Composable
internal fun rememberDriverStats(reloadKey: Any?): Map<String, DriverStats> {
    val fleet: FleetRepository = koinInject()
    var stats by remember { mutableStateOf<Map<String, DriverStats>>(emptyMap()) }
    LaunchedEffect(reloadKey) {
        val (from, to) = thisMonth()
        runCatching { fleet.driverStats(from, to) }.onSuccess { list -> stats = list.associateBy { it.driverId } }
    }
    return stats
}

/** 司机卡片：只显示姓名、工号、手机号、本月出勤、完成任务、履约失当、在职状态、审核状态；点击进入司机档案。 */
@Composable
internal fun DriverListCard(driver: AdminDriverRow, stats: DriverStats?, companyName: String?, onOpen: () -> Unit) {
    val t = strings
    val f = t.fleet
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(driver.name ?: t.unnamed, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                driver.employeeNo?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                    StatusChip(f.employment(driver.employmentStatus), driver.employmentStatus.chipColor())
                    StatusChip(t.adminVerification(driver.verificationStatus), driver.verificationStatus.chipColor())
                }
            }
            companyName?.let { Text(t.carrier(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary) }
            Text(driver.profile?.phone ?: f.notFilled, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val s = stats ?: DriverStats(driver.id)
                Text(f.attendance(s.attendanceDays, s.scheduledDays), style = MaterialTheme.typography.bodySmall)
                Text(f.completedJobs(s.completed), style = MaterialTheme.typography.bodySmall)
                Text(f.misconduct(s.misconduct), style = MaterialTheme.typography.bodySmall,
                    color = if (s.misconduct > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value?.takeIf { it.isNotBlank() } ?: strings.fleet.notFilled, style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { content() } }
}

/** 司机档案页：驾照、证件、入职、紧急联系人只读；后台只能改工号、部门、分行、人事备注、在职状态，另有停用与保存。 */
@Composable
internal fun DriverProfileScreen(driverId: String, state: AdminState, model: AdminModel, onBack: () -> Unit) {
    val t = strings
    val f = t.fleet
    val driver = state.drivers.firstOrNull { it.id == driverId }
    if (driver == null) { onBack(); return }
    val fleet: FleetRepository = koinInject()
    val advanced: AdvancedRepository = koinInject()
    var identity by remember(driverId) { mutableStateOf<DriverIdentity?>(null) }
    LaunchedEffect(driverId) { identity = runCatching { fleet.driverIdentity(driverId) }.getOrNull() }
    var employeeNo by remember(driverId) { mutableStateOf(driver.employeeNo.orEmpty()) }
    var note by remember(driverId) { mutableStateOf(driver.hrNote.orEmpty()) }
    var status by remember(driverId) { mutableStateOf(driver.employmentStatus) }
    val originalOrg = OrgAssignment(driver.departmentId, driver.branchId)
    var org by remember(driverId) { mutableStateOf(originalOrg) }
    val orgData = rememberOrg()
    val statuses = buildList {
        addAll(listOf(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE, EmploymentStatus.SUSPENDED))
        if (driver.employmentStatus == EmploymentStatus.RESIGNED) add(EmploymentStatus.RESIGNED)
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader(f.driverProfile, onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                .padding(bottom = LocalBottomBarInset.current + 16.dp).widthIn(max = 900.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ErrorText(state.error)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(driver.name ?: t.unnamed, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusChip(t.adminVerification(driver.verificationStatus), driver.verificationStatus.chipColor())
            }
            Text(driver.profile?.phone ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            // 后台可改
            SectionCard {
                FormField(f.employeeNo, employeeNo, { employeeNo = it.take(30) })
                Text(f.employmentState, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                PlatformSegmented(statuses.map { f.employment(it) }, statuses.indexOf(status).coerceAtLeast(0), { status = statuses[it] })
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrgAssignFields(orgData, org) { org = it }
                    FormField(f.hrNote, note, { note = it.take(500) }, singleLine = false)
                }
            }

            // 只读：来自司机本人 / KYC / 系统
            Text(f.readOnlyDriverHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionCard {
                val id = identity
                InfoRow(f.idCard, id?.takeIf { !it.isPassport }?.idNumber)
                HorizontalDivider()
                InfoRow(f.passportNo, id?.takeIf { it.isPassport }?.idNumber)
                HorizontalDivider()
                InfoRow(f.passportExpiry, id?.takeIf { it.isPassport }?.passportExpiry?.toString())
                HorizontalDivider()
                InfoRow(f.licenseNumber, driver.licenseNumber)
                HorizontalDivider()
                InfoRow(f.licenseType, driver.licenseClass)
                HorizontalDivider()
                InfoRow(f.licenseExpiry, driver.licenseExpiry?.toString())
                HorizontalDivider()
                InfoRow(f.joinedOn, driver.joinedOn?.toString())
                HorizontalDivider()
                InfoRow(f.emergencyPhone, driver.emergencyPhone)
                HorizontalDivider()
                InfoRow(f.emergencyRelation, driver.emergencyRelation)
            }
            ExpiryChips(listOf(f.licenseExpiry to driver.licenseExpiry,
                f.passportExpiry to identity?.takeIf { it.isPassport }?.passportExpiry), onlyWarnings = true)

            // 审核 / 停用
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                when (driver.verificationStatus) {
                    DriverVerificationStatus.PENDING, DriverVerificationStatus.REJECTED -> {
                        OutlinedButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.APPROVED) }, enabled = !state.loading) { Text(t.approve) }
                        if (driver.verificationStatus == DriverVerificationStatus.PENDING) {
                            TextButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.REJECTED) }, enabled = !state.loading) { Text(t.reject) }
                        }
                    }
                    DriverVerificationStatus.APPROVED ->
                        OutlinedButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.SUSPENDED) }, enabled = !state.loading) {
                            Text(f.deactivate, color = MaterialTheme.colorScheme.error)
                        }
                    DriverVerificationStatus.SUSPENDED ->
                        OutlinedButton(onClick = { model.setVerification(driver.id, DriverVerificationStatus.APPROVED) }, enabled = !state.loading) { Text(f.reactivate) }
                }
            }
            PrimaryButton(t.save, loading = state.loading, onClick = {
                model.saveDriverHr(driver.id, DriverHrUpdate(
                    employeeNo = employeeNo.trim().ifEmpty { null }, employmentStatus = status, hrNote = note.trim().ifEmpty { null },
                ), onBack) { if (org != originalOrg) advanced.assignDriver(driver.id, org) }
            })
        }
    }
}

// =====================================================================
// 车辆卡片 / 车辆档案
// =====================================================================

internal fun FleetStatus.chipColor() = when (this) {
    FleetStatus.ACTIVE -> BrandColors.Success
    FleetStatus.MAINTENANCE -> BrandColors.Warning
    FleetStatus.RETIRED -> androidx.compose.ui.graphics.Color.Gray
}

/** 车辆的当前司机：进行中订单的司机，否则常用司机。 */
internal fun AdminState.currentDriverOf(v: Vehicle): String? =
    upcoming.filter { it.vehicleId == v.id && it.status in setOf(OrderStatus.DRIVER_ARRIVING, OrderStatus.DRIVER_ARRIVED, OrderStatus.IN_PROGRESS) }
        .firstNotNullOfOrNull { driverName(it.driverId) } ?: driverName(v.driverId)

/** 车辆卡片：车牌、品牌、型号、颜色、车型、公里数、当前司机、状态、路税与保险到期、距下次保养。点击进入车辆档案。 */
@Composable
internal fun VehicleListCard(v: Vehicle, state: AdminState, onOpen: () -> Unit) {
    val t = strings
    val f = t.fleet
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(v.plateNumber, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(listOfNotNull(v.brand, v.model, v.color).filter { it.isNotBlank() && it != "-" }.joinToString(" · "),
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                StatusChip(f.fleetStatus(v.fleetStatus), v.fleetStatus.chipColor())
            }
            Text(listOfNotNull(t.vehicleClass(v.vehicleClass), v.odometerKm?.let { f.kmText(it) },
                "${f.currentDriver}：${state.currentDriverOf(v) ?: f.none}").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
            v.nextServiceKm?.let { next ->
                val left = next - (v.odometerKm ?: 0)
                Text("${f.nextServiceKm} ${f.kmText(next)} · ${f.kmLeft(left)}", style = MaterialTheme.typography.bodySmall,
                    color = if (left < 1000) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            ExpiryChips(listOf(
                f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.ROAD_TAX) to v.roadTaxExpiry,
                f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.INSURANCE) to v.insuranceExpiry,
            ))
        }
    }
}

/** 车辆档案页：认证字段只读（老板可重新认证），后台可改公里数、下次保养、状态、部门、分行、车型、座位、备注；含保养记录。 */
@Composable
internal fun VehicleProfileScreen(vehicleId: String, state: AdminState, model: AdminModel, isOwner: Boolean, onBack: () -> Unit) {
    val t = strings
    val f = t.fleet
    val v = state.vehicles.firstOrNull { it.id == vehicleId }
    if (v == null) { onBack(); return }
    val advanced: AdvancedRepository = koinInject()
    var odometer by remember(vehicleId) { mutableStateOf(v.odometerKm?.toString().orEmpty()) }
    var nextKm by remember(vehicleId) { mutableStateOf(v.nextServiceKm?.toString().orEmpty()) }
    var seats by remember(vehicleId) { mutableStateOf(v.seats?.toString().orEmpty()) }
    var cls by remember(vehicleId) { mutableStateOf(v.vehicleClass) }
    var status by remember(vehicleId) { mutableStateOf(v.fleetStatus) }
    var note by remember(vehicleId) { mutableStateOf(v.note.orEmpty()) }
    val originalOrg = OrgAssignment(v.departmentId, v.branchId)
    var org by remember(vehicleId) { mutableStateOf(originalOrg) }
    val orgData = rememberOrg()
    var reverify by remember { mutableStateOf(false) }
    var addMaintenance by remember { mutableStateOf(false) }
    val maintenanceOn = LocalEntitlements.current.allows(Feature.MAINTENANCE)
    LaunchedEffect(vehicleId, maintenanceOn) { if (maintenanceOn) model.loadMaintenance(vehicleId) }
    val classes = VehicleClass.entries
    val statuses = FleetStatus.entries
    Column(Modifier.fillMaxSize()) {
        PageHeader(f.vehicleProfile, onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                .padding(bottom = LocalBottomBarInset.current + 16.dp).widthIn(max = 900.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ErrorText(state.error)
            // 只读：跟随车辆认证
            SectionCard {
                InfoRow(f.plateNumber, v.plateNumber)
                HorizontalDivider()
                InfoRow(f.brand, v.brand.takeIf { it != "-" })
                HorizontalDivider()
                InfoRow(f.model, v.model.takeIf { it != "-" })
                HorizontalDivider()
                InfoRow(f.colorLabel, v.color)
                HorizontalDivider()
                InfoRow(f.expiryField(f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.ROAD_TAX)), v.roadTaxExpiry?.toString())
                HorizontalDivider()
                InfoRow(f.expiryField(f.vehicleDoc(com.transitpulse.core.model.VehicleDocument.INSURANCE)), v.insuranceExpiry?.toString())
            }
            Text(f.certifiedFieldsHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (isOwner) OutlinedButton(onClick = { reverify = true }) { Text(f.reverify) }

            // 后台可改
            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(f.vehicleClassLabel, style = MaterialTheme.typography.labelLarge)
                    PlatformSegmented(classes.map { t.vehicleClass(it) }, classes.indexOf(cls), { cls = classes[it] })
                    Text(f.statusLabel, style = MaterialTheme.typography.labelLarge)
                    PlatformSegmented(statuses.map { f.fleetStatus(it) }, statuses.indexOf(status), { status = statuses[it] })
                    FormField(f.seatsLabel, seats, { seats = it.filter(Char::isDigit).take(2) }, keyboard = KeyboardType.Number)
                    OrgAssignFields(orgData, org) { org = it }
                    FormField(f.currentKm, odometer, { odometer = it.filter(Char::isDigit).take(7) }, keyboard = KeyboardType.Number)
                    FormField(f.nextServiceKm, nextKm, { nextKm = it.filter(Char::isDigit).take(7) }, keyboard = KeyboardType.Number)
                    val left = nextKm.toIntOrNull()?.let { it - (odometer.toIntOrNull() ?: 0) }
                    left?.let { Text(f.kmLeft(it), style = MaterialTheme.typography.bodySmall,
                        color = if (it < 1000) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                    FormField(f.note, note, { note = it.take(500) }, singleLine = false)
                }
            }

            // 保养记录
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.maintenanceRecords, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (maintenanceOn) TextButton(onClick = { addMaintenance = true }) { Text("+ ${f.addMaintenance}") }
            }
            if (!maintenanceOn) {
                Text("🔒 " + t.workspace.lockedFeature(Feature.MAINTENANCE), style = MaterialTheme.typography.bodySmall)
            } else {
                val records = state.maintenance[v.id].orEmpty()
                if (records.isEmpty()) Text(f.noMaintenance, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (records.isNotEmpty()) SectionCard {
                    records.forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider()
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text("${r.serviceDate}　${r.kind}", fontWeight = FontWeight.SemiBold)
                            Text(listOfNotNull(r.odometerKm?.let { f.kmText(it) }, r.cost?.toString(), r.vendor,
                                r.nextDueDate?.let { "${f.nextDue} $it" }, r.note).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            PrimaryButton(t.save, loading = state.loading, onClick = {
                model.saveVehicleProfile(v.id, VehicleProfileUpdate(
                    odometerKm = odometer.toIntOrNull(), nextServiceKm = nextKm.toIntOrNull(), fleetStatus = status,
                    vehicleClass = cls, seats = seats.toIntOrNull(), note = note.trim().ifEmpty { null },
                ), onBack) { if (org != originalOrg) advanced.assignVehicle(v.id, org) }
            })
        }
    }
    if (reverify) {
        val companyId = v.companyId ?: state.companyId
        if (companyId != null) VehicleCertificationEditor(companyId, v.id) { reverify = false; model.loadFleet() }
    }
    if (addMaintenance) MaintenanceDialog(v, state, model) { addMaintenance = false }
}

/** 新增车辆：老板走车辆认证；管理者提示只有老板可以。 */
@Composable
internal fun AddVehicleFlow(state: AdminState, model: AdminModel, isOwner: Boolean, onDismiss: () -> Unit) {
    val t = strings
    val companyId = state.companyId
    if (isOwner && companyId != null) {
        VehicleCertificationEditor(companyId, null) { onDismiss(); model.loadFleet() }
    } else {
        AlertDialog(onDismissRequest = onDismiss, text = { Text(t.fleet.addVehicleOwnerOnly) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(t.close) } })
    }
}
