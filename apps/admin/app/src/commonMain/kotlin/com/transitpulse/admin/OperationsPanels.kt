package com.transitpulse.admin

import com.transitpulse.designsystem.CapsuleTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.data.OperationsRepository
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.model.CompanyExpense
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.DriverShift
import com.transitpulse.core.model.DriverOnlineStatus
import com.transitpulse.core.model.ExpenseCategory
import com.transitpulse.core.model.ExpenseKind
import com.transitpulse.core.model.ExpenseStatus
import com.transitpulse.core.model.ExpenseSummaryRow
import com.transitpulse.core.model.ExportTable
import com.transitpulse.core.model.Feature
import com.transitpulse.core.model.NewExpense
import com.transitpulse.core.model.ReportRow
import com.transitpulse.core.model.ShiftWeek
import com.transitpulse.core.model.formatMoney
import com.transitpulse.core.model.today
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.ChoiceField
import com.transitpulse.designsystem.DateField
import com.transitpulse.designsystem.TimeField
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.ExpenseForm
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.FeatureGate
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.koin.compose.koinInject

// =====================================================================
// 司机排班（Business 起）
// =====================================================================

@Composable
internal fun SchedulePanel(state: AdminState) = FeatureGate(Feature.DRIVER_SCHEDULE) { ScheduleContent(state) }

@Composable
private fun ScheduleContent(state: AdminState) {
    val repo: OperationsRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val w = t.workspace
    val companyId = state.myCompany?.id ?: return
    var monday by remember { mutableStateOf(ShiftWeek.monday(today())) }
    var shifts by remember { mutableStateOf<List<DriverShift>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<DriverShift?>(null) }
    val days = ShiftWeek.days(monday)
    LaunchedEffect(monday, reload) {
        runCatching { repo.shifts(days.first(), days.last()) }
            .onSuccess { shifts = it; error = null }.onFailure { error = it.toUserMessage(t) }
    }
    val activeDrivers = state.drivers.filter { it.employmentStatus.name != "RESIGNED" }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 当前上班状态
        if (state.drivers.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                state.drivers.forEach { d ->
                    val on = d.onlineStatus != DriverOnlineStatus.OFFLINE
                    FilterChip(selected = on, onClick = {}, label = { Text((d.name ?: "—") + " · " + if (on) w.onDutyNow else w.offDutyNow) })
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { monday = monday.minus(DatePeriod(days = 7)) }) { Text("‹ " + w.previousWeek) }
            TextButton(onClick = { monday = ShiftWeek.monday(today()) }) { Text(w.thisWeek) }
            TextButton(onClick = { monday = monday.plus(DatePeriod(days = 7)) }) { Text(w.nextWeek + " ›") }
            OutlinedButton(onClick = {
                scope.launch {
                    runCatching { repo.copyWeek(monday, monday.plus(DatePeriod(days = 7))) }
                        .onSuccess { info = w.copiedShifts(it); error = null }.onFailure { error = it.toUserMessage(t) }
                }
            }, enabled = shifts.isNotEmpty()) { Text(w.copyToNextWeek) }
            ExportButton({ "${state.myCompany?.code ?: "ALL"}-shifts-$monday" }) { scheduleTable(shifts, state, t) }
        }
        Text("${days.first()} – ${days.last()}", style = MaterialTheme.typography.titleSmall)
        ErrorText(error)
        info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        days.forEach { day ->
            val list = shifts.filter { it.date == day }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w.weekday(day) + "  " + day.toString().substring(5) + if (day == today()) " · " + w.today else "",
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            val first = activeDrivers.firstOrNull() ?: return@TextButton
                            editing = DriverShift(companyId = companyId, driverId = first.id, date = day,
                                start = kotlinx.datetime.LocalTime(8, 0), end = kotlinx.datetime.LocalTime(17, 0))
                        }, enabled = activeDrivers.isNotEmpty()) { Text("+ " + w.addShift) }
                    }
                    if (list.isEmpty()) Text(w.noShifts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    list.forEach { s ->
                        Row(Modifier.fillMaxWidth().clickable { editing = s }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.driverName(s.driverId) ?: "—", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Text(listOfNotNull(s.timeText(), state.plate(s.vehicleId)).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.padding(4.dp))
    }

    editing?.let { s ->
        ShiftDialog(s, state, others = shifts, onDismiss = { editing = null }, onDelete = s.id?.let { id ->
            {
                scope.launch {
                    runCatching { repo.deleteShift(id) }.onSuccess { editing = null; reload++ }.onFailure { error = it.toUserMessage(t) }
                }
            }
        }) { saved ->
            scope.launch {
                runCatching { repo.saveShift(saved) }.onSuccess { editing = null; info = null; reload++ }.onFailure { error = it.toUserMessage(t) }
            }
        }
    }
}

@Composable
private fun ShiftDialog(
    initial: DriverShift, state: AdminState, others: List<DriverShift>,
    onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (DriverShift) -> Unit,
) {
    val t = strings
    val w = t.workspace
    var driverId by remember { mutableStateOf(initial.driverId) }
    var date by remember { mutableStateOf<LocalDate?>(initial.date) }
    var start by remember { mutableStateOf(DriverShift.hm(initial.start)) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && onDelete != null) PlatformAlert(
        title = w.delete, message = null,
        actions = listOf(
            AlertAction(t.fleet.cancel, AlertAction.Style.CANCEL),
            AlertAction(w.delete, AlertAction.Style.DESTRUCTIVE) { onDelete() },
        ),
        onDismiss = { confirmDelete = false },
    )
    var end by remember { mutableStateOf(DriverShift.hm(initial.end)) }
    var vehicleId by remember { mutableStateOf(initial.vehicleId) }
    var note by remember { mutableStateOf(initial.note.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == null) w.addShift else w.editShift) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceField(w.pickDriver, state.drivers.map { it.id to (it.name ?: "—") }, driverId) { driverId = it ?: driverId }
                DateField(w.shiftDate, date, { date = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeField(w.shiftStart, ShiftWeek.parseTime(start), { start = it.toString().take(5) }, Modifier.weight(1f))
                    TimeField(w.shiftEnd, ShiftWeek.parseTime(end), { end = it.toString().take(5) }, Modifier.weight(1f))
                }
                ChoiceField(w.shiftVehicle, listOf<Pair<String?, String>>(null to w.noVehicle) + state.vehicles.map { it.id to it.plateNumber },
                    vehicleId) { vehicleId = it }
                CapsuleTextField(note, { note = it.take(300) }, label = { Text(w.shiftNote) }, modifier = Modifier.fillMaxWidth())
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val s = ShiftWeek.parseTime(start)
                val e = ShiftWeek.parseTime(end)
                val d = date
                if (s == null || e == null || d == null) { error = w.invalidTime; return@TextButton }
                val shift = initial.copy(driverId = driverId, date = d, start = s, end = e, vehicleId = vehicleId, note = note.trim().ifEmpty { null })
                // 先在本地提示重叠（数据库仍会最终校验）
                if (others.any { it.id != initial.id && ShiftWeek.overlaps(it, shift) }) { error = w.shiftOverlapLocal; return@TextButton }
                onSave(shift)
            }) { Text(t.save) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = { confirmDelete = true }) { Text(t.workspace.delete, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(t.fleet.cancel) }
            }
        },
    )
}

private fun scheduleTable(shifts: List<DriverShift>, state: AdminState, t: com.transitpulse.core.i18n.Strings): ExportTable? {
    if (shifts.isEmpty()) return null
    val w = t.workspace
    return ExportTable(w.sheetSchedule, w.scheduleHeader, shifts.map { s ->
        listOf(s.date.toString(), w.weekday(s.date), state.driverName(s.driverId), DriverShift.hm(s.start), DriverShift.hm(s.end),
            s.minutes / 60.0, state.plate(s.vehicleId), s.note)
    })
}

// =====================================================================
// 费用报销及成本（Business 起；入门版可加购）
// =====================================================================

@Composable
internal fun ExpensesPanel(state: AdminState) = FeatureGate(Feature.FINANCE_LEDGER) { ExpensesContent(state) }

@Composable
private fun ExpensesContent(state: AdminState) {
    val repo: OperationsRepository = koinInject()
    val fleet: FleetRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val w = t.workspace
    val company = state.myCompany ?: return
    var month by remember { mutableStateOf(today().let { LocalDate(it.year, it.month, 1) }) }
    val monthEnd = month.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
    var list by remember { mutableStateOf<List<CompanyExpense>>(emptyList()) }
    var pending by remember { mutableStateOf<List<CompanyExpense>>(emptyList()) }
    var summary by remember { mutableStateOf<List<ExpenseSummaryRow>>(emptyList()) }
    var revenue by remember { mutableStateOf<List<ReportRow>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var rejecting by remember { mutableStateOf<CompanyExpense?>(null) }
    var deleting by remember { mutableStateOf<CompanyExpense?>(null) }
    LaunchedEffect(month, reload) {
        runCatching {
            val tz = TimeZone.currentSystemDefault()
            list = repo.expenses(month, monthEnd)
            pending = repo.pendingClaims()
            summary = repo.summary(month, monthEnd)
            revenue = fleet.report(company.id, month.atStartOfDayIn(tz), monthEnd.plus(DatePeriod(days = 1)).atStartOfDayIn(tz))
                .filter { it.dimension == ReportRow.TOTAL }
        }.onSuccess { error = null }.onFailure { error = it.toUserMessage(t) }
    }
    fun act(block: suspend () -> Unit) = scope.launch {
        runCatching { block() }.onSuccess { reload++ }.onFailure { error = it.toUserMessage(t) }
    }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { month = month.minus(DatePeriod(months = 1)) }) { Text("‹") }
            Text("${month.year}-${month.month.ordinal.plus(1).toString().padStart(2, '0')}", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { month = month.plus(DatePeriod(months = 1)) }) { Text("›") }
            OutlinedButton(onClick = { adding = true }) { Text("+ " + w.addExpense) }
            ExportButton({ "${company.code}-expenses-$month" }) { expensesTable(list, state, t) }
        }
        ErrorText(error)

        // 待审核报销
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(w.pendingClaims + if (pending.isNotEmpty()) " (${pending.size})" else "", fontWeight = FontWeight.SemiBold)
                if (pending.isEmpty()) Text(w.noPendingClaims, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                pending.forEach { e ->
                    Text(listOfNotNull(state.driverName(e.driverId), w.categoryName(e.category), formatMoney(e.amount, e.currency), e.date.toString())
                        .joinToString(" · "), fontWeight = FontWeight.Medium)
                    e.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { act { repo.reviewExpense(e.id!!, ExpenseStatus.APPROVED) } }) { Text(w.approve) }
                        TextButton(onClick = { rejecting = e }) { Text(w.reject, color = MaterialTheme.colorScheme.error) }
                    }
                    HorizontalDivider()
                }
            }
        }

        // 成本汇总与毛利
        CostSummaryCard(summary, revenue)

        Text(w.expenseList, style = MaterialTheme.typography.titleSmall)
        if (list.isEmpty()) Text(w.noExpenses, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        list.forEach { e ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w.categoryName(e.category) + if (e.kind == ExpenseKind.CLAIM) " · " + w.claimTag else "",
                            fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text(formatMoney(e.amount, e.currency), fontWeight = FontWeight.SemiBold)
                    }
                    Text(listOfNotNull(e.date.toString(), w.expenseStatus(e.status), state.plate(e.vehicleId), state.driverName(e.driverId))
                        .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    listOfNotNull(e.description, e.reviewNote).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (e.kind == ExpenseKind.CLAIM && e.status == ExpenseStatus.APPROVED)
                            TextButton(onClick = { act { repo.reviewExpense(e.id!!, ExpenseStatus.PAID) } }) { Text(w.markPaid) }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { deleting = e }) { Text(t.workspace.delete, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
        Spacer(Modifier.padding(4.dp))
    }

    if (adding) ExpenseDialog(state, onDismiss = { adding = false }) { e -> adding = false; act { repo.addExpense(e.copy(companyId = company.id)) } }
    rejecting?.let { e ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejecting = null },
            title = { Text(w.reject) },
            text = { CapsuleTextField(reason, { reason = it.take(300) }, label = { Text(w.rejectReason) }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = reason.isNotBlank(), onClick = { rejecting = null; act { repo.reviewExpense(e.id!!, ExpenseStatus.REJECTED, reason.trim()) } }) { Text(w.reject) }
            },
            dismissButton = { TextButton(onClick = { rejecting = null }) { Text(t.fleet.cancel) } },
        )
    }
    deleting?.let { e ->
        PlatformAlert(
            title = t.workspace.delete,
            message = "${w.categoryName(e.category)} · ${formatMoney(e.amount, e.currency)} · ${e.date}",
            actions = listOf(
                AlertAction(t.fleet.cancel, AlertAction.Style.CANCEL),
                AlertAction(t.workspace.delete, AlertAction.Style.DESTRUCTIVE) { act { repo.deleteExpense(e.id!!) } },
            ),
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun CostSummaryCard(summary: List<ExpenseSummaryRow>, revenue: List<ReportRow>) {
    val w = strings.workspace
    val currencies = (summary.map { it.currency } + revenue.map { it.currency }).distinct()
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(w.costSummary, fontWeight = FontWeight.SemiBold)
            if (currencies.isEmpty()) Text(w.noExpenses, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            currencies.forEach { code ->
                val cur = Currency.entries.firstOrNull { it.name == code } ?: return@forEach
                val rows = summary.filter { it.currency == code }.sortedByDescending { it.total }
                rows.forEach { r ->
                    val name = if (r.category == "trip") w.tripCosts else ExpenseCategory.fromDb(r.category)?.let(w::categoryName) ?: r.category
                    SummaryLine(name, formatMoney(r.total, cur))
                }
                val cost = rows.sumOf { it.total }
                val rev = revenue.filter { it.currency == code }.sumOf { it.revenue }
                HorizontalDivider()
                SummaryLine(w.totalCost, formatMoney(cost, cur), bold = true)
                SummaryLine(w.revenue, formatMoney(rev, cur))
                SummaryLine(w.grossProfit, formatMoney(rev - cost, cur), bold = true)
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.SemiBold else null)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.SemiBold else null)
    }
}

@Composable
private fun ExpenseDialog(state: AdminState, onDismiss: () -> Unit, onSubmit: (NewExpense) -> Unit) {
    val w = strings.workspace
    ExpenseForm(
        categories = ExpenseCategory.entries,
        vehicles = state.vehicles.map { it.id to it.plateNumber },
        drivers = state.drivers.map { it.id to (it.name ?: "—") },
        onDismiss = onDismiss, title = w.addExpense, onSubmit = onSubmit,
    )
}

private fun expensesTable(list: List<CompanyExpense>, state: AdminState, t: com.transitpulse.core.i18n.Strings): ExportTable? {
    if (list.isEmpty()) return null
    val w = t.workspace
    return ExportTable(w.sheetExpenses, w.expenseHeader, list.map { e ->
        listOf(e.date.toString(), w.categoryName(e.category), if (e.kind == ExpenseKind.CLAIM) w.claimTag else "", e.amount, e.currency.name,
            w.expenseStatus(e.status), state.plate(e.vehicleId), state.driverName(e.driverId), e.description, e.reviewNote)
    })
}
