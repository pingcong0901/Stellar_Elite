package com.transitpulse.admin

import com.transitpulse.designsystem.CapsuleTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.AdvancedRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.i18n.advanced
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.model.AgingRow
import com.transitpulse.core.model.Analytics
import com.transitpulse.core.model.ApiKey
import com.transitpulse.core.model.Branch
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.Department
import com.transitpulse.core.model.ExportTable
import com.transitpulse.core.model.Feature
import com.transitpulse.core.model.ManagerAccess
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.OrgAssignment
import com.transitpulse.core.model.PaymentStatus
import com.transitpulse.core.model.Permission
import com.transitpulse.core.model.PivotDimension
import com.transitpulse.core.model.PivotRow
import com.transitpulse.core.model.ReportRow
import com.transitpulse.core.model.ServiceType
import com.transitpulse.core.model.StaffMember
import com.transitpulse.core.model.TrendBucket
import com.transitpulse.core.model.TrendRow
import com.transitpulse.core.model.VehicleProfitRow
import com.transitpulse.core.model.formatMoney
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.BrandColors
import com.transitpulse.designsystem.ChoiceField
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.FeatureGate
import com.transitpulse.designsystem.LocalAccessGate
import com.transitpulse.designsystem.LocalEntitlements
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.PlatformSwitch
import com.transitpulse.designsystem.allows
import com.transitpulse.designsystem.dateText
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.koinInject

// =====================================================================
// 第三、四阶段：部门、分行、管理者权限、进阶 / 多维报表、进阶财务、API
// 套餐、权限与分行范围都由数据库强制；界面只负责展示与引导。
// =====================================================================

private fun money(amount: Double, currency: String): String =
    runCatching { formatMoney(amount, Currency.valueOf(currency)) }.getOrElse { "$currency $amount" }

/** 本公司的部门与分行（没开通对应模块时为空列表）。 */
class OrgData(val departments: List<Department>, val branches: List<Branch>) {
    fun departmentName(id: String?) = departments.firstOrNull { it.id == id }?.name
    fun branchName(id: String?) = branches.firstOrNull { it.id == id }?.name
}

@Composable
internal fun rememberOrg(reloadKey: Any? = Unit): OrgData {
    val repo: AdvancedRepository = koinInject()
    val ent = LocalEntitlements.current
    var org by remember { mutableStateOf(OrgData(emptyList(), emptyList())) }
    LaunchedEffect(reloadKey, ent) {
        val deps = if (ent.allows(Feature.DEPARTMENTS)) runCatching { repo.departments() }.getOrDefault(emptyList()) else emptyList()
        val brs = if (ent.allows(Feature.BRANCHES)) runCatching { repo.branches() }.getOrDefault(emptyList()) else emptyList()
        org = OrgData(deps, brs)
    }
    return org
}

/** 司机 / 车辆表单里的部门、分行选择（模块未开通或还没建时不显示）。 */
@Composable
internal fun OrgAssignFields(org: OrgData, value: OrgAssignment, onChange: (OrgAssignment) -> Unit) {
    val a = strings.advanced
    if (org.departments.isNotEmpty()) {
        ChoiceField(a.department, listOf<Pair<String?, String>>(null to a.unassigned) + org.departments.map { it.id to it.name },
            value.departmentId) { onChange(value.copy(departmentId = it)) }
    }
    if (org.branches.isNotEmpty()) {
        ChoiceField(a.branch, listOf<Pair<String?, String>>(null to a.unassigned) + org.branches.map { it.id to it.name },
            value.branchId) { onChange(value.copy(branchId = it)) }
    }
}

// ---------------------------------------------------------------------
// 部门 / 分行
// ---------------------------------------------------------------------

internal enum class OrgKind { DEPARTMENT, BRANCH }

@Composable
internal fun OrgPanel(kind: OrgKind, state: AdminState, isOwner: Boolean) =
    FeatureGate(if (kind == OrgKind.DEPARTMENT) Feature.DEPARTMENTS else Feature.BRANCHES) { OrgContent(kind, state, isOwner) }

@Composable
private fun OrgContent(kind: OrgKind, state: AdminState, isOwner: Boolean) {
    val repo: AdvancedRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val a = t.advanced
    val companyId = state.myCompany?.id ?: return
    var reload by remember { mutableIntStateOf(0) }
    val org = rememberOrg(reload)
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Pair<String?, Map<String, String>>?>(null) }
    var deleting by remember { mutableStateOf<Pair<String, String>?>(null) }
    fun act(block: suspend () -> Unit) = scope.launch {
        runCatching { block() }.onSuccess { error = null; reload++ }.onFailure { error = it.toUserMessage(t) }
    }
    val items: List<Triple<String, String, String>> = if (kind == OrgKind.DEPARTMENT) org.departments.map { d ->
        Triple(d.id!!, d.name, a.membersCount(state.drivers.count { it.departmentId == d.id }, state.vehicles.count { it.departmentId == d.id }) +
            (d.note?.let { " · $it" } ?: ""))
    } else org.branches.map { b ->
        Triple(b.id!!, b.name, listOfNotNull(
            a.membersCount(state.drivers.count { it.branchId == b.id }, state.vehicles.count { it.branchId == b.id }),
            b.cityCode, b.address, b.phone,
        ).joinToString(" · "))
    }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (isOwner) "" else a.ownerOnlyOrg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (isOwner) OutlinedButton(onClick = { editing = null to emptyMap() }) {
                Text(if (kind == OrgKind.DEPARTMENT) a.addDepartment else a.addBranch)
            }
        }
        ErrorText(error)
        if (items.isEmpty()) Text(if (kind == OrgKind.DEPARTMENT) a.noDepartments else a.noBranches,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        items.forEach { (id, name, detail) ->
            Card(Modifier.fillMaxWidth().clickable(enabled = isOwner) {
                editing = id to (if (kind == OrgKind.DEPARTMENT) org.departments.first { it.id == id }.let { mapOf("name" to it.name, "note" to it.note.orEmpty()) }
                    else org.branches.first { it.id == id }.let {
                        mapOf("name" to it.name, "city" to it.cityCode.orEmpty(), "address" to it.address.orEmpty(), "phone" to it.phone.orEmpty())
                    })
            }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, fontWeight = FontWeight.SemiBold)
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (isOwner) TextButton(onClick = { deleting = id to name }) { Text(t.workspace.delete, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    editing?.let { (id, values) ->
        var name by remember(id) { mutableStateOf(values["name"].orEmpty()) }
        var note by remember(id) { mutableStateOf(values["note"].orEmpty()) }
        var city by remember(id) { mutableStateOf(values["city"]?.ifBlank { null }) }
        var address by remember(id) { mutableStateOf(values["address"].orEmpty()) }
        var phone by remember(id) { mutableStateOf(values["phone"].orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = {
                Text(when {
                    kind == OrgKind.DEPARTMENT && id == null -> a.addDepartment
                    kind == OrgKind.DEPARTMENT -> a.editDepartment
                    id == null -> a.addBranch
                    else -> a.editBranch
                })
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CapsuleTextField(name, { name = it.take(60) }, label = { Text(a.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (kind == OrgKind.DEPARTMENT) {
                        CapsuleTextField(note, { note = it.take(300) }, label = { Text(a.note) }, modifier = Modifier.fillMaxWidth())
                    } else {
                        ChoiceField(a.city, listOf<Pair<String?, String>>(null to a.unassigned) + state.cities.map { it.code to it.name(t.language) }, city) { city = it }
                        CapsuleTextField(address, { address = it.take(300) }, label = { Text(a.address) }, modifier = Modifier.fillMaxWidth())
                        CapsuleTextField(phone, { phone = it.take(30) }, label = { Text(a.phone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    editing = null
                    act {
                        if (kind == OrgKind.DEPARTMENT) repo.saveDepartment(Department(id, companyId, name.trim(), note.trim().ifEmpty { null }))
                        else repo.saveBranch(Branch(id, companyId, name.trim(), city, address.trim().ifEmpty { null }, phone.trim().ifEmpty { null }))
                    }
                }) { Text(t.save) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(t.fleet.cancel) } },
        )
    }
    deleting?.let { (id, name) ->
        PlatformAlert(
            title = "${t.workspace.delete} · $name",
            message = if (kind == OrgKind.DEPARTMENT) a.deleteDepartmentHint else a.deleteBranchHint,
            actions = listOf(
                AlertAction(t.fleet.cancel, AlertAction.Style.CANCEL),
                AlertAction(t.workspace.delete, AlertAction.Style.DESTRUCTIVE) {
                    act { if (kind == OrgKind.DEPARTMENT) repo.deleteDepartment(id) else repo.deleteBranch(id) }
                },
            ),
            onDismiss = { deleting = null },
        )
    }
}

// ---------------------------------------------------------------------
// 管理者权限（老板在员工卡片里设置）
// ---------------------------------------------------------------------

@Composable
internal fun ManagerAccessDialog(member: StaffMember, current: ManagerAccess?, branches: List<Branch>, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val repo: AdvancedRepository = koinInject()
    val scope = rememberCoroutineScope()
    val gate = LocalAccessGate.current
    val t = strings
    val a = t.advanced
    val ent = LocalEntitlements.current
    var custom by remember { mutableStateOf(current?.permissionKeys != null) }
    var perms by remember { mutableStateOf(current?.permissions ?: Permission.entries.toSet()) }
    var branchId by remember { mutableStateOf(current?.branchId) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${a.managerPermissions} · ${member.fullName ?: t.unnamed}") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(a.permissionsHint, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.customPermissions, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    PlatformSwitch(custom, { on -> if (on) gate.run(Feature.ADVANCED_PERMISSIONS) { custom = true } else custom = false })
                }
                if (custom) Permission.entries.forEach { p ->
                    Row(Modifier.fillMaxWidth().clickable { perms = if (p in perms) perms - p else perms + p }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(p in perms, { perms = if (p in perms) perms - p else perms + p })
                        Text(a.permission(p), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (ent.allows(Feature.BRANCHES) && branches.isNotEmpty()) {
                    HorizontalDivider()
                    ChoiceField(a.branchScope, listOf<Pair<String?, String>>(null to a.allBranches) + branches.map { it.id to it.name }, branchId) { branchId = it }
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    runCatching { repo.setManagerAccess(member.id, if (custom) perms else null, branchId) }
                        .onSuccess { onSaved(); onDismiss() }.onFailure { error = it.toUserMessage(t) }
                }
            }) { Text(t.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.fleet.cancel) } },
    )
}

// ---------------------------------------------------------------------
// 报表：概览 / 趋势 / 多维分析
// ---------------------------------------------------------------------

private fun Period.localDates(): Pair<LocalDate, LocalDate> {
    val tz = TimeZone.currentSystemDefault()
    val (from, to) = range()
    return from.toLocalDateTime(tz).date to to.toLocalDateTime(tz).date.minus(DatePeriod(days = 1))
}

/** 与上一期比较（进阶报表）：总营收与订单数的变化。 */
@Composable
internal fun PeriodComparison(state: AdminState) {
    val fleet: FleetRepository = koinInject()
    val a = strings.advanced
    val companyId = state.myCompany?.id ?: return
    if (!LocalEntitlements.current.allows(Feature.ADVANCED_REPORTS)) return
    var previous by remember { mutableStateOf<List<ReportRow>>(emptyList()) }
    LaunchedEffect(state.reportPeriod, companyId) {
        val (from, to) = state.reportPeriod.range()
        runCatching { fleet.report(companyId, from - (to - from), from) }.onSuccess { previous = it }
    }
    val totals = state.report.filter { it.dimension == ReportRow.TOTAL }
    if (totals.isEmpty()) return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(a.comparePrevious, fontWeight = FontWeight.SemiBold)
            totals.forEach { cur ->
                val prev = previous.firstOrNull { it.dimension == ReportRow.TOTAL && it.currency == cur.currency }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(cur.currency, style = MaterialTheme.typography.bodySmall)
                    Text("${a.revenue} " + a.changeText(Analytics.change(cur.revenue, prev?.revenue ?: 0.0)), style = MaterialTheme.typography.bodySmall)
                    Text("${a.bookings} " + a.changeText(Analytics.change(cur.bookings.toDouble(), prev?.bookings?.toDouble() ?: 0.0)),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun TrendSection(state: AdminState) {
    val repo: AdvancedRepository = koinInject()
    val t = strings
    val a = t.advanced
    var bucket by remember { mutableStateOf(TrendBucket.DAY) }
    var rows by remember { mutableStateOf<List<TrendRow>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val (from, to) = state.reportPeriod.localDates()
    LaunchedEffect(from, to, bucket) {
        runCatching { repo.trend(from, to, bucket) }.onSuccess { rows = it; error = null }.onFailure { error = it.toUserMessage(t) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TrendBucket.entries.forEach { b -> FilterChip(bucket == b, { bucket = b }, label = { Text(a.bucket(b)) }) }
            ExportButton({ "trend-$from-$to" }) {
                ExportTable(a.trend, listOf("", "", a.bookings, a.completed, a.revenue, a.collected, a.tripCost, a.expenses, a.profit),
                    rows.map { r -> listOf(r.period.toString(), r.currency, r.bookings.toString(), r.completed.toString(), r.revenue.toString(),
                        r.collected.toString(), r.tripCost.toString(), r.expenses.toString(), r.profit.toString()) })
            }
        }
        ErrorText(error)
        if (rows.isEmpty()) Text(a.noData, style = MaterialTheme.typography.bodySmall)
        rows.groupBy { it.currency }.forEach { (cur, list) ->
            val max = list.maxOf { maxOf(it.revenue, it.tripCost + it.expenses) }.coerceAtLeast(1.0)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text(cur, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        Text("${a.revenue} ${money(list.sumOf { it.revenue }, cur)} · ${a.profit} ${money(list.sumOf { it.profit }, cur)}",
                            style = MaterialTheme.typography.labelMedium)
                    }
                    list.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(r.period.toString().substring(if (bucket == TrendBucket.MONTH) 0 else 5).let { if (bucket == TrendBucket.MONTH) it.take(7) else it },
                                style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(52.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Bar((r.revenue / max).toFloat(), MaterialTheme.colorScheme.primary)
                                Bar(((r.tripCost + r.expenses) / max).toFloat(), BrandColors.Orange)
                            }
                            Text(money(r.revenue, cur), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Legend(MaterialTheme.colorScheme.primary, a.revenue)
                        Legend(BrandColors.Orange, a.tripCost + " + " + a.expenses)
                    }
                }
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: androidx.compose.ui.graphics.Color) {
    Box(Modifier.fillMaxWidth(fraction.coerceIn(0.01f, 1f)).height(7.dp).background(color, RoundedCornerShape(4.dp)))
}

@Composable
private fun Legend(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.width(10.dp).height(10.dp).background(color, RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

private enum class PivotMetric { REVENUE, BOOKINGS, COLLECTED, TRIP_COST, DISTANCE }

@Composable
internal fun PivotSection(state: AdminState) {
    val repo: AdvancedRepository = koinInject()
    val t = strings
    val a = t.advanced
    val f = t.fleet
    var rowDim by remember { mutableStateOf(PivotDimension.DRIVER) }
    var colDim by remember { mutableStateOf<PivotDimension?>(PivotDimension.MONTH) }
    var metric by remember { mutableStateOf(PivotMetric.REVENUE) }
    var rows by remember { mutableStateOf<List<PivotRow>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val (from, to) = state.reportPeriod.localDates()
    LaunchedEffect(from, to, rowDim, colDim) {
        runCatching { repo.pivot(from, to, rowDim, colDim) }.onSuccess { rows = it; error = null }.onFailure { error = it.toUserMessage(t) }
    }
    fun label(dim: PivotDimension?, key: String, raw: String) = when {
        key.isBlank() && dim != null -> a.unassigned
        dim == PivotDimension.SERVICE -> runCatching { f.serviceType(ServiceType.entries.first { it.name.lowercase() == key }) }.getOrDefault(raw)
        else -> raw.ifBlank { key }
    }
    val metricName = mapOf(PivotMetric.REVENUE to a.revenue, PivotMetric.BOOKINGS to a.bookings, PivotMetric.COLLECTED to a.collected,
        PivotMetric.TRIP_COST to a.tripCost, PivotMetric.DISTANCE to a.distance)
    val pick: (PivotRow) -> Double = { r ->
        when (metric) {
            PivotMetric.REVENUE -> r.revenue
            PivotMetric.BOOKINGS -> r.bookings.toDouble()
            PivotMetric.COLLECTED -> r.collected
            PivotMetric.TRIP_COST -> r.tripCost
            PivotMetric.DISTANCE -> r.distanceKm.toDouble()
        }
    }
    val countLike = metric == PivotMetric.BOOKINGS || metric == PivotMetric.DISTANCE
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { ChoiceField(a.rowDimension, PivotDimension.entries.map { it to a.dimension(it) }, rowDim) { rowDim = it } }
            Box(Modifier.weight(1f)) {
                ChoiceField(a.colDimension, listOf<Pair<PivotDimension?, String>>(null to a.none) + PivotDimension.entries.filter { it != rowDim }.map { it to a.dimension(it) },
                    colDim) { colDim = it }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PivotMetric.entries.forEach { m -> FilterChip(metric == m, { metric = m }, label = { Text(metricName.getValue(m)) }) }
        }
        ErrorText(error)
        if (rows.isEmpty()) { Text(a.noData, style = MaterialTheme.typography.bodySmall); return@Column }
        rows.groupBy { it.currency }.forEach { (cur, list) ->
            val table = Analytics.pivot(list, pick)
            fun fmt(v: Double) = if (countLike) v.toLong().toString() else money(v, cur)
            val header = listOf("${a.dimension(rowDim)} · $cur") + table.cols.map { (k, l) -> if (colDim == null) metricName.getValue(metric) else label(colDim, k, l) } +
                (if (colDim != null) listOf(a.total) else emptyList())
            val body = table.rows.map { (rk, rl) ->
                listOf(label(rowDim, rk, rl)) + table.cols.map { fmt(table.cell(rk, it.first)) } +
                    (if (colDim != null) listOf(fmt(table.rowTotal(rk))) else emptyList())
            } + listOf(listOf(a.total) + table.cols.map { fmt(table.colTotal(it.first)) } + (if (colDim != null) listOf(fmt(table.total)) else emptyList()))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(cur, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                ExportButton({ "pivot-${rowDim.dbValue}-${colDim?.dbValue ?: "none"}-$cur-$from-$to" }) { ExportTable(a.multiReport, header, body) }
            }
            DataTable(header, body, firstWidth = 150.dp, width = 110.dp, boldLastRow = true)
        }
    }
}

/** 简单的横向可滚动表格。 */
@Composable
internal fun DataTable(header: List<String>, rows: List<List<String>>, firstWidth: Dp = 150.dp, width: Dp = 100.dp, boldLastRow: Boolean = false) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp).horizontalScroll(rememberScrollState())) {
            Row { header.forEachIndexed { i, h -> TableCell(h, if (i == 0) firstWidth else width, header = true, start = i == 0) } }
            HorizontalDivider()
            rows.forEachIndexed { ri, r ->
                Row { r.forEachIndexed { i, c -> TableCell(c, if (i == 0) firstWidth else width, header = boldLastRow && ri == rows.lastIndex, start = i == 0) } }
            }
        }
    }
}

@Composable
private fun TableCell(text: String, width: Dp, header: Boolean, start: Boolean) {
    Text(
        text, modifier = Modifier.width(width).padding(vertical = 4.dp, horizontal = 4.dp),
        style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = if (start) TextAlign.Start else TextAlign.End, maxLines = 1,
    )
}

// ---------------------------------------------------------------------
// 进阶财务：应收账龄与对账、单车利润
// ---------------------------------------------------------------------

@Composable
internal fun AdvancedFinancePanel(state: AdminState) = FeatureGate(Feature.ADVANCED_FINANCE) { AdvancedFinanceContent(state) }

@Composable
private fun AdvancedFinanceContent(state: AdminState) {
    val repo: AdvancedRepository = koinInject()
    val fleet: FleetRepository = koinInject()
    val t = strings
    val a = t.advanced
    var tab by remember { mutableIntStateOf(0) }
    var period by remember { mutableStateOf(Period.THIS_MONTH) }
    var aging by remember { mutableStateOf<List<AgingRow>>(emptyList()) }
    var profit by remember { mutableStateOf<List<VehicleProfitRow>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var reconciling by remember { mutableStateOf<AgingRow?>(null) }
    LaunchedEffect(tab, period, reload) {
        runCatching {
            if (tab == 0) aging = repo.aging()
            else { val (from, to) = period.localDates(); profit = repo.vehicleProfit(from, to) }
        }.onSuccess { error = null }.onFailure { error = it.toUserMessage(t) }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == 0, { tab = 0 }, label = { Text(a.receivables) })
            FilterChip(tab == 1, { tab = 1 }, label = { Text(a.vehicleProfit) })
        }
        ErrorText(error)
        info?.let { Text(it, color = BrandColors.Success, style = MaterialTheme.typography.bodySmall) }
        if (tab == 0) {
            Text(t.workspace.financeHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ExportButton({ "receivables-${com.transitpulse.core.model.today()}" }) {
                ExportTable(a.receivables, listOf("", "", "", a.outstanding, a.days0to30, a.days31to60, a.days61to90, a.days90plus, a.oldest),
                    aging.map { r -> listOf(r.customerName.orEmpty(), r.customerPhone.orEmpty(), r.currency, r.outstanding.toString(), r.d0to30.toString(),
                        r.d31to60.toString(), r.d61to90.toString(), r.d90plus.toString(), r.oldest?.toString().orEmpty()) })
            }
            if (aging.isEmpty()) Text(a.noReceivables, style = MaterialTheme.typography.bodySmall)
            aging.groupBy { it.currency }.forEach { (cur, list) ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Row(Modifier.padding(12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        AgingStat(a.outstanding, money(list.sumOf { it.outstanding }, cur), MaterialTheme.colorScheme.primary)
                        AgingStat(a.days0to30, money(list.sumOf { it.d0to30 }, cur))
                        AgingStat(a.days31to60, money(list.sumOf { it.d31to60 }, cur))
                        AgingStat(a.days61to90, money(list.sumOf { it.d61to90 }, cur), BrandColors.Warning)
                        AgingStat(a.days90plus, money(list.sumOf { it.d90plus }, cur), MaterialTheme.colorScheme.error)
                    }
                }
                list.forEach { r ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.customerName ?: t.unnamed, fontWeight = FontWeight.SemiBold)
                                    Text(listOfNotNull(r.customerPhone, a.ordersCount(r.orders), r.oldest?.let { "${a.oldest} $it" }).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(money(r.outstanding, cur), fontWeight = FontWeight.Bold)
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (r.d0to30 > 0) Text("${a.days0to30} ${money(r.d0to30, cur)}", style = MaterialTheme.typography.labelSmall)
                                if (r.d31to60 > 0) Text("${a.days31to60} ${money(r.d31to60, cur)}", style = MaterialTheme.typography.labelSmall)
                                if (r.d61to90 > 0) Text("${a.days61to90} ${money(r.d61to90, cur)}", style = MaterialTheme.typography.labelSmall, color = BrandColors.Warning)
                                if (r.d90plus > 0) Text("${a.days90plus} ${money(r.d90plus, cur)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                            TextButton(onClick = { reconciling = r }) { Text(a.reconcile) }
                        }
                    }
                }
            }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Period.THIS_MONTH, Period.LAST_MONTH, Period.THIS_YEAR).forEach { p ->
                    FilterChip(period == p, { period = p }, label = { Text(t.fleet.period(p)) })
                }
            }
            val header = listOf(t.fleet.plateNumber, a.trips, a.revenue, a.tripCost, a.expenses, a.profit, a.distance, a.revenuePerKm)
            val body = profit.map { r ->
                listOf("${r.plateNumber} · ${r.currency}", r.trips.toString(), money(r.revenue, r.currency), money(r.tripCost, r.currency),
                    money(r.expenses, r.currency), money(r.profit, r.currency), r.distanceKm.toString(),
                    r.revenuePerKm?.let { money(it, r.currency) } ?: "—")
            }
            ExportButton({ "vehicle-profit-${period.name.lowercase()}" }) { ExportTable(a.vehicleProfit, header, body) }
            if (profit.isEmpty()) Text(a.noData, style = MaterialTheme.typography.bodySmall) else DataTable(header, body, firstWidth = 140.dp, width = 104.dp)
        }
    }
    reconciling?.let { row ->
        ReconcileDialog(row, fleet, repo, onDismiss = { reconciling = null }) { n -> info = a.reconciled(n); reload++ }
    }
}

@Composable
private fun AgingStat(label: String, value: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(value, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** 对账：列出该客户未收清的已完成订单，勾选后一次标记为已收。 */
@Composable
private fun ReconcileDialog(row: AgingRow, fleet: FleetRepository, repo: AdvancedRepository, onDismiss: () -> Unit, onDone: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    val t = strings
    val a = t.advanced
    var orders by remember { mutableStateOf<List<Order>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var method by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(row.customerKey) {
        runCatching { fleet.unpaidCompleted(row.customerName, row.currency) }
            .onSuccess { list ->
                orders = list.filter { (it.customerName?.trim()?.lowercase() ?: it.passengerId) == row.customerKey }
                selected = orders.map { it.id }.toSet()
            }.onFailure { error = it.toUserMessage(t) }
    }
    fun owed(o: Order) = ((o.finalFare ?: o.agreedPrice ?: o.estimatedFare ?: 0.0) - (o.paidAmount ?: 0.0)).coerceAtLeast(0.0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${a.reconcile} · ${row.customerName ?: t.unnamed}") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(a.reconcileHint, style = MaterialTheme.typography.bodySmall)
                if (orders.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(selected.size == orders.size, { selected = if (it) orders.map { o -> o.id }.toSet() else emptySet() })
                    Text(a.selectAll, modifier = Modifier.weight(1f))
                    Text(money(orders.filter { it.id in selected }.sumOf(::owed), row.currency), fontWeight = FontWeight.Bold)
                }
                orders.forEach { o ->
                    Row(Modifier.fillMaxWidth().clickable { selected = if (o.id in selected) selected - o.id else selected + o.id },
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(o.id in selected, { selected = if (o.id in selected) selected - o.id else selected + o.id })
                        Column(Modifier.weight(1f)) {
                            Text(o.orderNo, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                            Text(listOfNotNull(o.scheduledAt?.dateText(), o.pickupAddress).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        Text(money(owed(o), row.currency), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                CapsuleTextField(method, { method = it.take(40) }, label = { Text(a.paymentMethod) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                CapsuleTextField(note, { note = it.take(200) }, label = { Text(a.paymentNote) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = {
                scope.launch {
                    runCatching { repo.recordPayments(selected.toList(), method.trim().ifEmpty { null }, note.trim().ifEmpty { null }) }
                        .onSuccess { onDone(it); onDismiss() }.onFailure { error = it.toUserMessage(t) }
                }
            }) { Text(a.markPaid) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.fleet.cancel) } },
    )
}

// ---------------------------------------------------------------------
// API 密钥（仅老板）
// ---------------------------------------------------------------------

@Composable
internal fun ApiKeysPanel() = FeatureGate(Feature.API) { ApiKeysContent() }

@Composable
private fun ApiKeysContent() {
    val repo: AdvancedRepository = koinInject()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val t = strings
    val a = t.advanced
    var keys by remember { mutableStateOf<List<ApiKey>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var created by remember { mutableStateOf<String?>(null) }
    var revoking by remember { mutableStateOf<ApiKey?>(null) }
    LaunchedEffect(reload) {
        runCatching { repo.apiKeys() }.onSuccess { keys = it; error = null }.onFailure { error = it.toUserMessage(t) }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(a.apiKeys, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { creating = true }) { Text(a.createKey) }
        }
        ErrorText(error)
        if (keys.isEmpty()) Text(a.noKeys, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        keys.forEach { k ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(k.name, fontWeight = FontWeight.SemiBold)
                        Text("${k.prefix}… · ${if (k.canWrite) a.readWrite else a.readOnly}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        Text(if (!k.active) a.revoked else a.lastUsed + " " + (k.lastUsedAt?.toString()?.take(16)?.replace('T', ' ') ?: a.neverUsed),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (k.active) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                    }
                    if (k.active) TextButton(onClick = { revoking = k }) { Text(a.revoke, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(a.apiDocsTitle, fontWeight = FontWeight.SemiBold)
                Text(AdvancedRepository.API_BASE_URL, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                Text(a.apiDocs, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        var write by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(a.createKey) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CapsuleTextField(name, { name = it.take(60) }, label = { Text(a.keyName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.allowWrite, modifier = Modifier.weight(1f))
                        PlatformSwitch(write, { write = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    creating = false
                    scope.launch {
                        runCatching { repo.createApiKey(name.trim(), write) }
                            .onSuccess { created = it.apiKey; reload++ }.onFailure { error = it.toUserMessage(t) }
                    }
                }) { Text(a.createKey) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(t.fleet.cancel) } },
        )
    }
    created?.let { key ->
        var copied by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {},
            title = { Text(a.keyCreatedTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(a.keyCreatedHint, style = MaterialTheme.typography.bodySmall)
                    Text(key, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)).padding(8.dp))
                    TextButton(onClick = { clipboard.setText(AnnotatedString(key)); copied = true }) { Text(if (copied) a.copied else a.copy) }
                }
            },
            confirmButton = { TextButton(onClick = { created = null }) { Text(t.workspace.gotIt) } },
        )
    }
    revoking?.let { k ->
        PlatformAlert(
            title = "${a.revoke} · ${k.name}", message = a.revokeConfirm,
            actions = listOf(
                AlertAction(t.fleet.cancel, AlertAction.Style.CANCEL),
                AlertAction(a.revoke, AlertAction.Style.DESTRUCTIVE) {
                    scope.launch { runCatching { repo.revokeApiKey(k.id) }.onSuccess { reload++ }.onFailure { error = it.toUserMessage(t) } }
                },
            ),
            onDismiss = { revoking = null },
        )
    }
}
