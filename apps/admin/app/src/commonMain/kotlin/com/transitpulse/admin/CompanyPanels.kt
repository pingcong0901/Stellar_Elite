package com.transitpulse.admin

import com.transitpulse.designsystem.CapsuleTextField
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.model.Feature
import com.transitpulse.designsystem.LocalEntitlements
import com.transitpulse.designsystem.allows

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import com.transitpulse.designsystem.SearchField
import com.transitpulse.designsystem.PlatformSegmented
import com.transitpulse.designsystem.BottomBarSpacer
import androidx.compose.runtime.mutableIntStateOf
import com.transitpulse.core.i18n.chat
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ComplianceRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.model.AuditEntry
import com.transitpulse.core.model.Company
import com.transitpulse.core.model.CompanyDocument
import com.transitpulse.core.model.CompanyDocumentKind
import com.transitpulse.core.model.CsvExport
import com.transitpulse.core.model.ExportTable
import com.transitpulse.core.model.Xlsx
import com.transitpulse.core.model.CustomerChannel
import com.transitpulse.core.model.ReportRow
import com.transitpulse.core.model.ServiceType
import com.transitpulse.core.model.SubscriptionPlan
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.BrandColors
import com.transitpulse.designsystem.CompanyDocumentDialog
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.FormField
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.strings
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import com.transitpulse.core.data.StaffRepository
import androidx.compose.foundation.clickable
import com.transitpulse.core.i18n.advanced
import com.transitpulse.core.model.CompanyRole
import com.transitpulse.core.model.ManagerInvite
import com.transitpulse.core.model.StaffMember
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private fun Strings.planName(plan: SubscriptionPlan) = when (plan) {
    SubscriptionPlan.TRIAL -> fleet.trialPlan
    SubscriptionPlan.MONTHLY -> if (language == com.transitpulse.core.model.AppLanguage.ZH) "月付" else "Monthly"
    SubscriptionPlan.YEARLY -> if (language == com.transitpulse.core.model.AppLanguage.ZH) "年付" else "Yearly"
}

// ---------------------------------------------------------------------
// 企业：员工、联系方式、企业文件、客户端（预留）；订阅状态在“订阅与套餐”页
// ---------------------------------------------------------------------

@Composable
internal fun CompanyPanel(company: Company, model: AdminModel, isOwner: Boolean) {
    val repo: ComplianceRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.compliance
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var docs by remember(company.id) { mutableStateOf<List<CompanyDocument>>(emptyList()) }
    var editing by remember { mutableStateOf<CompanyDocumentKind?>(null) }
    LaunchedEffect(company.id) { runCatching { repo.companyDocuments(company.id) }.onSuccess { docs = it } }

    fun act(block: suspend () -> Unit) = scope.launch {
        busy = true; error = null; notice = null
        runCatching { block() }.onFailure { error = it.toUserMessage(t) }
        busy = false
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ErrorText(error) }
        notice?.let { item { Text(it, color = BrandColors.Success, style = MaterialTheme.typography.bodySmall) } }

        // 员工（仅老板）
        if (isOwner) item { StaffCard() }

        // 联系方式
        item {
            var phone by remember(company) { mutableStateOf(company.contactPhone.orEmpty()) }
            var email by remember(company) { mutableStateOf(company.contactEmail.orEmpty()) }
            var address by remember(company) { mutableStateOf(company.address.orEmpty()) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(c.contactTitle, style = MaterialTheme.typography.titleMedium)
                    Text(c.contactHint, style = MaterialTheme.typography.bodySmall)
                    FormField(t.contactPhone, phone, { phone = it }, keyboard = KeyboardType.Phone)
                    FormField(t.contactEmail, email, { email = it.trim() }, keyboard = KeyboardType.Email)
                    FormField(t.fleet.address, address, { address = it }, singleLine = false)
                    OutlinedButton(onClick = {
                        act { repo.updateCompanyContact(phone, email, address); model.loadCompanies(); notice = c.contactSaved }
                    }, enabled = !busy) { Text(t.save) }
                }
            }
        }

        // 企业文件
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(c.companyDocsTitle, style = MaterialTheme.typography.titleMedium)
                    Text(c.companyDocsHint, style = MaterialTheme.typography.bodySmall)
                    CompanyDocumentKind.entries.forEach { kind ->
                        val doc = docs.firstOrNull { it.kind == kind }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.companyDocKind(kind), fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (doc == null || doc.body.isBlank()) c.companyDocEmpty
                                    else c.docUpdated(doc.updatedAt?.toString()?.take(10).orEmpty()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { editing = kind }, enabled = !busy) { Text(t.edit) }
                        }
                    }
                }
            }
        }

        // 客户端（预留）
        item {
            val passengerKinds = listOf(CompanyDocumentKind.PASSENGER_TERMS, CompanyDocumentKind.PASSENGER_PRIVACY, CompanyDocumentKind.RIDE_RULES)
            val ready = passengerKinds.count { k -> docs.any { it.kind == k && it.body.isNotBlank() } }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(c.customerChannelTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusChip(
                            c.customerChannel(company.customerChannel),
                            if (company.customerChannel == CustomerChannel.OFF) BrandColors.Sky else BrandColors.Success,
                        )
                    }
                    Text(c.customerChannelExplain, style = MaterialTheme.typography.bodySmall)
                    Text(c.customerReadiness(ready, passengerKinds.size), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item { Text(t.fleet.disclaimer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    editing?.let { kind ->
        var body by remember(kind) { mutableStateOf(docs.firstOrNull { it.kind == kind }?.body.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(c.companyDocKind(kind)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(c.companyDocsHint, style = MaterialTheme.typography.labelSmall)
                    CapsuleTextField(body, { body = it.take(50_000) }, modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 420.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    act {
                        repo.saveCompanyDocument(company.id, kind, body)
                        docs = repo.companyDocuments(company.id)
                        editing = null
                    }
                }, enabled = !busy) { Text(t.save) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(t.close) } },
        )
    }
}

// ---------------------------------------------------------------------
// 操作日志（企业管理员看本公司；平台管理员从公司卡片打开）
// ---------------------------------------------------------------------

@Composable
internal fun AuditList(companyId: String, modifier: Modifier = Modifier) {
    val repo: ComplianceRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.compliance
    var entries by remember(companyId) { mutableStateOf<List<AuditEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var hasMore by remember(companyId) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load(more: Boolean) = scope.launch {
        loading = true; error = null
        runCatching { repo.auditEntries(companyId, before = if (more) entries.lastOrNull()?.id else null) }
            .onSuccess { page -> entries = if (more) entries + page else page; hasMore = page.size >= 100 }
            .onFailure { error = it.toUserMessage(t) }
        loading = false
    }
    LaunchedEffect(companyId) { load(false) }
    // 顶部搜索框 → 筛选栏 → 每条记录一张卡片
    val ch = t.chat
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    val actions = listOf(null, "insert", "update", "delete")
    val shown = entries.filter { e ->
        (actions[filter] == null || e.action == actions[filter]) &&
            (query.isBlank() || listOf(e.actorName.orEmpty(), c.entity(e.entity), e.entityId.orEmpty(), e.changeSummary(20))
                .any { it.contains(query.trim(), ignoreCase = true) })
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SearchField(query, { query = it }, ch.searchAudit)
        PlatformSegmented(listOf(t.chat.all, c.action("insert"), c.action("update"), c.action("delete")), filter, { filter = it })
        ErrorText(error)
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (shown.isEmpty()) item {
                Text(if (loading) t.loading else if (query.isNotBlank() || filter != 0) ch.noResults else c.auditEmpty,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            }
            items(shown, key = { it.id }) { e -> AuditCard(e) }
            if (hasMore) item {
                TextButton(onClick = { load(true) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(c.loadMore) }
            }
            item { Text(c.auditHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { BottomBarSpacer() }
        }
    }
}

/** 一条操作记录：左上日期时间、右上动作（新增 / 修改 / 删除），日期下方操作者，中间是修改内容。 */
@Composable
private fun AuditCard(e: AuditEntry) {
    val t = strings
    val c = t.compliance
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(e.at.toString().take(16).replace('T', ' '), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("${t.chat.operator}：" + (e.actorName ?: if (e.actorId == null) c.systemActor else e.actorId!!.take(8)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusChip(
                    c.action(e.action),
                    when (e.action) { "insert" -> BrandColors.Success; "delete" -> BrandColors.Danger; else -> BrandColors.Sky },
                )
            }
            HorizontalDivider()
            Text("${c.entity(e.entity)} ${e.entityId.orEmpty().take(24)}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            if (e.action == "update") Text(e.changeSummary(), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** 平台管理员：查看某公司的操作日志。 */
@Composable
internal fun AuditDialog(company: Company, onDismiss: () -> Unit) {
    val t = strings
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${t.compliance.auditTitle} · ${company.name(t.language)}") },
        text = { AuditList(company.id, Modifier.heightIn(max = 520.dp)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

/** 平台管理员：只读查看某公司的企业文件（处理投诉时核查）。 */
@Composable
internal fun CompanyDocsDialog(company: Company, onDismiss: () -> Unit) {
    val repo: ComplianceRepository = koinInject()
    val t = strings
    val c = t.compliance
    var docs by remember(company.id) { mutableStateOf<List<CompanyDocument>?>(null) }
    var viewing by remember { mutableStateOf<CompanyDocument?>(null) }
    LaunchedEffect(company.id) { docs = runCatching { repo.companyDocuments(company.id) }.getOrDefault(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${c.companyDocsTitle} · ${company.name(t.language)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.customerChannelTitle + "：" + c.customerChannel(company.customerChannel), style = MaterialTheme.typography.bodySmall)
                CompanyDocumentKind.entries.forEach { kind ->
                    val doc = docs?.firstOrNull { it.kind == kind }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.companyDocKind(kind), modifier = Modifier.weight(1f))
                        if (doc != null && doc.body.isNotBlank()) TextButton(onClick = { viewing = doc }) { Text(c.view) }
                        else Text(if (docs == null) t.loading else c.companyDocEmpty, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
    viewing?.let { d -> CompanyDocumentDialog(c.companyDocKind(d.kind), d.body) { viewing = null } }
}

// ---------------------------------------------------------------------
// 导出 CSV
// ---------------------------------------------------------------------

/** 导出按钮：生成 Excel（.xlsx，主按钮）或 CSV 并保存到本机，结果显示在按钮旁。[fileBase] 不带扩展名。 */
@Composable
internal fun ExportButton(fileBase: () -> String, table: () -> ExportTable?) {
    val exporter = rememberFileExporter()
    val c = strings.compliance
    var message by remember { mutableStateOf<String?>(null) }
    if (!LocalEntitlements.current.allows(Feature.EXCEL_EXPORT)) {
        // 入门版不含导出：显示锁定提示（数据库无法拦截本地导出，这里仅是界面层的套餐区分）
        val w = strings.workspace
        OutlinedButton(onClick = { message = w.lockedFeature(Feature.EXCEL_EXPORT) }) { Text("🔒 " + w.featureName(Feature.EXCEL_EXPORT)) }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        return
    }
    fun save(excel: Boolean) {
        val t = table()
        message = if (t == null || t.rows.isEmpty()) c.exportNothing else {
            val r = if (excel) exporter.export(fileBase() + ".xlsx", Xlsx.write(listOf(t)), Xlsx.MIME)
            else exporter.export(fileBase() + ".csv", t.toCsv().encodeToByteArray(), "text/csv")
            when (r) {
                is ExportResult.Saved -> c.exportedTo(r.location)
                ExportResult.Shared -> c.exportShared
                is ExportResult.Failed -> c.exportFailed + (r.message?.let { " ($it)" } ?: "")
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { save(excel = true) }) { Text(c.exportExcel) }
        TextButton(onClick = { save(excel = false) }) { Text("CSV") }
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

/**
 * 右上角圆形导出按钮：点开选 Excel / CSV（iOS 原生菜单）。入门版不含导出时弹出套餐提示；结果用系统弹窗显示。
 * 放在子页面标题栏时用 [HeaderActions] 包起来。
 */
@Composable
internal fun ExportMenuButton(fileBase: () -> String, table: () -> ExportTable?) {
    val exporter = rememberFileExporter()
    val gate = com.transitpulse.designsystem.LocalAccessGate.current
    val t = strings
    val c = t.compliance
    var message by remember { mutableStateOf<String?>(null) }
    message?.let { m -> com.transitpulse.designsystem.PlatformAlert(t.chat.export, m, listOf(com.transitpulse.designsystem.AlertAction(t.chat.done))) { message = null } }
    fun save(excel: Boolean) = gate.run(Feature.EXCEL_EXPORT, needsVerification = false) {
        val tb = table()
        val base = fileBase()
        message = if (tb == null || tb.rows.isEmpty()) c.exportNothing else {
            val r = if (excel) exporter.export("$base.xlsx", Xlsx.write(listOf(tb)), Xlsx.MIME)
            else exporter.export("$base.csv", tb.toCsv().encodeToByteArray(), "text/csv")
            when (r) {
                is ExportResult.Saved -> c.exportedTo(r.location)
                ExportResult.Shared -> null
                is ExportResult.Failed -> c.exportFailed + (r.message?.let { " ($it)" } ?: "")
            }
        }
    }
    com.transitpulse.designsystem.PlatformMenuButton("square.and.arrow.up", com.transitpulse.designsystem.AppIcons.Export, t.chat.export, listOf(
        com.transitpulse.designsystem.MenuAction(c.exportExcel, "tablecells") { save(true) },
        com.transitpulse.designsystem.MenuAction(c.exportCsv, "doc.plaintext") { save(false) },
    ))
}

internal fun bookingsTable(state: AdminState, t: Strings): ExportTable? {
    val list = state.visibleBookings
    if (list.isEmpty()) return null
    val f = t.fleet
    return CsvExport.bookingsTable(
        t.compliance.sheetBookings, list, t.compliance.bookingHeader,
        driverName = { state.driverName(it) }, plate = { state.plate(it) },
        status = { t.status(it) }, service = { f.serviceType(it) }, payment = { f.payment(it) },
    )
}

internal fun reportTable(rows: List<ReportRow>, t: Strings): ExportTable? {
    if (rows.isEmpty()) return null
    val c = t.compliance
    return CsvExport.reportTable(c.sheetReport, rows, c.reportHeader, dimension = { c.dimension(it) }) { r ->
        when (r.dimension) {
            ReportRow.TOTAL -> c.dimension(ReportRow.TOTAL)
            ReportRow.SERVICE -> runCatching { t.fleet.serviceType(ServiceType.entries.first { it.name.lowercase() == r.key }) }.getOrDefault(r.label)
            else -> r.label
        }
    }
}

/** 导出文件名（不含扩展名）：公司简称-类型-期间-日期 */
internal fun exportName(state: AdminState, kind: String, period: Period): String =
    listOfNotNull(state.myCompany?.code ?: "ALL", kind, period.name.lowercase(), com.transitpulse.core.model.today().toString())
        .joinToString("-")

// ---------------------------------------------------------------------
// 员工：老板邀请 / 移除管理者
// ---------------------------------------------------------------------

@Composable
private fun StaffCard() {
    val repo: StaffRepository = koinInject()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val t = strings
    val c = t.compliance
    var staff by remember { mutableStateOf<List<StaffMember>>(emptyList()) }
    var invites by remember { mutableStateOf<List<ManagerInvite>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var copiedCode by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<StaffMember?>(null) }
    // 管理者权限（进阶权限 / 分行范围）
    val advanced: com.transitpulse.core.data.AdvancedRepository = koinInject()
    var access by remember { mutableStateOf<List<com.transitpulse.core.model.ManagerAccess>>(emptyList()) }
    var editingAccess by remember { mutableStateOf<StaffMember?>(null) }
    val org = rememberOrg()

    suspend fun reload() {
        staff = repo.staff()
        invites = repo.invites()
        access = runCatching { advanced.managerAccess() }.getOrDefault(emptyList())
    }
    fun act(block: suspend () -> Unit) = scope.launch {
        busy = true; error = null
        runCatching { block(); reload() }.onFailure { error = it.toUserMessage(t) }
        busy = false
    }
    LaunchedEffect(Unit) { runCatching { reload() }.onFailure { error = it.toUserMessage(t) } }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(c.staffTitle, style = MaterialTheme.typography.titleMedium)
            Text(c.staffHint, style = MaterialTheme.typography.bodySmall)
            ErrorText(error)
            staff.forEach { member ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(member.fullName ?: member.email.orEmpty(), fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(member.email, member.phone).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (member.companyRole == CompanyRole.MANAGER) {
                            val acc = access.firstOrNull { it.userId == member.id }
                            Text(t.advanced.permissionSummary(acc?.permissionKeys?.size, org.branchName(acc?.branchId)),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { editingAccess = member })
                        }
                    }
                    StatusChip(c.companyRole(member.companyRole), if (member.companyRole == CompanyRole.OWNER) BrandColors.Success else BrandColors.Sky)
                    if (member.companyRole == CompanyRole.MANAGER) {
                        TextButton(onClick = { editingAccess = member }, enabled = !busy) { Text(t.advanced.permissions) }
                        TextButton(onClick = { removing = member }, enabled = !busy) { Text(c.removeManager, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            HorizontalDivider()
            OutlinedButton(onClick = { act { repo.createInvite() } }, enabled = !busy) { Text(c.createInvite) }
            if (invites.isNotEmpty()) {
                Text(c.activeInvites, style = MaterialTheme.typography.labelMedium)
                invites.forEach { invite ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(invite.code, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                            Text(
                                c.inviteExpires(invite.expiresAt?.toString()?.take(10).orEmpty()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(invite.code)); copiedCode = invite.code }) {
                            Text(if (copiedCode == invite.code) c.copied else c.copy)
                        }
                        TextButton(onClick = { act { repo.revokeInvite(invite.code) } }, enabled = !busy) { Text(c.revoke) }
                    }
                }
            }
        }
    }

    editingAccess?.let { m ->
        ManagerAccessDialog(m, access.firstOrNull { it.userId == m.id }, org.branches, onDismiss = { editingAccess = null }) {
            scope.launch { runCatching { reload() } }
        }
    }
    removing?.let { member ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(c.removeManager) },
            text = { Text(c.removeManagerConfirm(member.fullName ?: member.email.orEmpty())) },
            confirmButton = {
                TextButton(onClick = { removing = null; act { repo.removeManager(member.id) } }) {
                    Text(c.removeManager, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(t.close) } },
        )
    }
}
