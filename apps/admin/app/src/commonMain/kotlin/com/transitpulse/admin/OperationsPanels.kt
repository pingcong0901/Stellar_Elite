package com.transitpulse.admin

import com.transitpulse.designsystem.CapsuleTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.designsystem.BrandColors
import com.transitpulse.designsystem.timeText
import com.transitpulse.designsystem.localDateTime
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

/** 排班表每小时一格的宽度、第一列宽度。 */
private val HourWidth = 150.dp
private val NameColumnWidth = 132.dp

/**
 * 司机排班：像“日历 + Excel”——
 * 第一列每行是司机姓名 + 车牌（点一下新增 / 修改当天班次）；右边按小时一格（00–23，可左右滑动），
 * 班次时间段整格浅色底，订单放在出发时间所在的小时格里（时间、订单号、起点 → 目的地）。
 */
@Composable
private fun ScheduleContent(state: AdminState) {
    val repo: OperationsRepository = koinInject()
    val fleet: FleetRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val w = t.workspace
    val companyId = state.myCompany?.id ?: return
    var day by remember { mutableStateOf(today()) }
    val monday = ShiftWeek.monday(day)
    var shifts by remember { mutableStateOf<List<DriverShift>>(emptyList()) }
    var orders by remember { mutableStateOf<List<Order>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<DriverShift?>(null) }
    val days = ShiftWeek.days(monday)
    val tz = TimeZone.currentSystemDefault()
    LaunchedEffect(monday, reload) {
        runCatching { repo.shifts(days.first(), days.last()) }
            .onSuccess { shifts = it; error = null }.onFailure { error = it.toUserMessage(t) }
    }
    LaunchedEffect(day, reload) {
        val from = day.atStartOfDayIn(tz)
        val to = day.plus(DatePeriod(days = 1)).atStartOfDayIn(tz)
        runCatching { fleet.bookings(companyId, from, to) }
            .onSuccess { list -> orders = list.filter { it.driverId != null && it.status != OrderStatus.CANCELLED && it.scheduledAt != null } }
            .onFailure { error = it.toUserMessage(t) }
    }
    val activeDrivers = state.drivers.filter { it.employmentStatus.name != "RESIGNED" }.sortedBy { it.name.orEmpty() }
    val dayShifts = shifts.filter { it.date == day }
    val hScroll = rememberScrollState()
    // 打开时先滑到早上 6 点
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(hScroll.maxValue > 0) { if (hScroll.maxValue > 0) hScroll.scrollTo(with(density) { (HourWidth * 6).roundToPx() }) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 日期切换 + 本周操作
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { day = day.minus(DatePeriod(days = 1)) }) { Text("‹") }
            Text(day.toString() + "  " + w.weekday(day) + if (day == today()) " · " + w.today else "", fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { day = day.plus(DatePeriod(days = 1)) }) { Text("›") }
            if (day != today()) TextButton(onClick = { day = today() }) { Text(w.today) }
            OutlinedButton(onClick = {
                scope.launch {
                    runCatching { repo.copyWeek(monday, monday.plus(DatePeriod(days = 7))) }
                        .onSuccess { info = w.copiedShifts(it); error = null }.onFailure { error = it.toUserMessage(t) }
                }
            }, enabled = shifts.isNotEmpty()) { Text(w.copyToNextWeek) }
            ExportButton({ "${state.myCompany?.code ?: "ALL"}-shifts-$monday" }) { scheduleTable(shifts, state, t) }
        }
        ErrorText(error)
        info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }

        val line = MaterialTheme.colorScheme.outlineVariant
        Column(Modifier.fillMaxWidth().border(0.5.dp, line)) {
            // 表头：司机 / 车牌 | 00:00 01:00 …
            Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
                Box(Modifier.width(NameColumnWidth).height(36.dp).border(0.5.dp, line).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                    Text(w.scheduleDriverColumn, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.horizontalScroll(hScroll)) {
                    (0..23).forEach { h ->
                        Box(Modifier.width(HourWidth).height(36.dp).border(0.5.dp, line).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                            Text(h.toString().padStart(2, '0') + ":00", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (activeDrivers.isEmpty()) Text(t.noDrivers, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.verticalScroll(rememberScrollState())) {
                activeDrivers.forEach { d ->
                    val shift = dayShifts.firstOrNull { it.driverId == d.id }
                    val plate = state.plate(shift?.vehicleId) ?: state.vehicles.firstOrNull { it.driverId == d.id }?.plateNumber
                    val mine = orders.filter { it.driverId == d.id }
                    val byHour = mine.groupBy { it.scheduledAt!!.localDateTime().hour }
                    val rows = maxOf(1, byHour.values.maxOfOrNull { it.size } ?: 0)
                    val rowHeight = (56 * rows + 8).dp
                    val onDuty = d.onlineStatus != DriverOnlineStatus.OFFLINE
                    Row(Modifier.height(rowHeight)) {
                        // 第一列：司机 + 车牌（点一下新增 / 修改当天班次）
                        Column(
                            Modifier.width(NameColumnWidth).fillMaxHeight().border(0.5.dp, line)
                                .background(MaterialTheme.colorScheme.surface)
                                .clickable {
                                    editing = shift ?: DriverShift(companyId = companyId, driverId = d.id, date = day,
                                        start = kotlinx.datetime.LocalTime(8, 0), end = kotlinx.datetime.LocalTime(17, 0),
                                        vehicleId = state.vehicles.firstOrNull { it.driverId == d.id }?.id)
                                }
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(7.dp).background(if (onDuty) BrandColors.Success else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                                Text(d.name ?: "—", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(plate ?: w.noVehicle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                            Text(shift?.timeText() ?: "+ " + w.addShift, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        // 小时格
                        Row(Modifier.horizontalScroll(hScroll)) {
                            (0..23).forEach { h ->
                                val inShift = shift != null && shift.covers(h)
                                Column(
                                    Modifier.width(HourWidth).fillMaxHeight().border(0.5.dp, line)
                                        .background(if (inShift) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                                        .padding(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    byHour[h].orEmpty().sortedBy { it.scheduledAt }.forEach { o -> ScheduleOrderCell(o) }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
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

/** 班次是否覆盖这个小时（跨夜班次：开始之后与结束之前都算）。 */
private fun DriverShift.covers(hour: Int): Boolean {
    val s = start.hour; val e = if (end.minute > 0) end.hour + 1 else end.hour
    return if (!overnight) hour in s until e else hour >= s || hour < e
}

/** 排班表里的订单格：时间 · 订单号，起点 → 目的地。 */
@Composable
private fun ScheduleOrderCell(o: Order) {
    Column(
        Modifier.fillMaxWidth().height(48.dp)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        Text((o.scheduledAt?.timeText() ?: "") + " · " + o.orderNo, style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(o.pickupAddress + " → " + o.dropoffAddress.ifBlank { "—" }, style = MaterialTheme.typography.labelSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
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
            HeaderActions { ExportMenuButton({ "${company.code}-expenses-$month" }) { expensesTable(list, state, t) } }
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
