package com.transitpulse.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.PrivacyRepository
import com.transitpulse.core.i18n.privacy
import com.transitpulse.core.model.BreachIncident
import com.transitpulse.core.model.BreachStatus
import com.transitpulse.core.model.PrivacyContact
import com.transitpulse.core.model.PrivacyRequest
import com.transitpulse.core.model.PrivacyRequestKind
import com.transitpulse.core.model.PrivacyRequestStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.RetentionPolicy
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.chat.rememberAttachmentOpener
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import org.koin.compose.koinInject

/** 年-月-日 时:分（本机时区）。 */
internal fun Instant.dateTimeText(): String {
    val t = toLocalDateTime(TimeZone.currentSystemDefault())
    fun two(v: Int) = v.toString().padStart(2, '0')
    return "${t.year}-${two(t.month.ordinal + 1)}-${two(t.day)} ${two(t.hour)}:${two(t.minute)}"
}

/** “YYYY-MM-DD HH:MM” 按马来西亚时间（UTC+8）解析。 */
internal fun parseMalaysiaTime(text: String): Instant? = runCatching {
    val (d, hm) = text.trim().split(Regex("\\s+"), limit = 2).let { it[0] to (it.getOrNull(1) ?: "00:00") }
    Instant.parse("${d}T${hm.padEnd(5, '0')}:00+08:00")
}.getOrNull()

// ---------------------------------------------------------------------
// 用户：我的 → 隐私与个人资料
// ---------------------------------------------------------------------

@Composable
fun PrivacyCenterScreen(profile: Profile, onBack: () -> Unit) {
    val repo: PrivacyRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val p = t.privacy
    val legal = LocalLegalLanguage.current
    val openFile = rememberAttachmentOpener()
    var contact by remember { mutableStateOf<PrivacyContact?>(null) }
    var policies by remember { mutableStateOf<List<RetentionPolicy>>(emptyList()) }
    var requests by remember { mutableStateOf<List<PrivacyRequest>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(PrivacyRequestKind.ACCESS) }
    var details by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        runCatching { repo.contact() }.onSuccess { contact = it }
        runCatching { repo.retentionPolicies() }.onSuccess { policies = it }
    }
    LaunchedEffect(version) {
        runCatching { repo.myRequests(profile.id) }.onSuccess { requests = it }.onFailure { error = it.toUserMessage(t) }
    }
    fun submit(k: PrivacyRequestKind, text: String?) {
        busy = true
        scope.launch {
            runCatching { repo.submit(k, text) }
                .onSuccess { message = p.submitted; error = null; details = ""; version++ }
                .onFailure { error = it.toUserMessage(t); message = null }
            busy = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader(p.center, onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(p.intro, style = MaterialTheme.typography.bodySmall)
            ErrorText(error)
            message?.let { Text(it, color = BrandColors.Success, style = MaterialTheme.typography.bodySmall) }

            contact?.let { c ->
                MenuGroup(p.dpo) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InfoLine(p.controller, listOfNotNull(c.controllerName, c.registrationNo?.let { "SSM $it" }).joinToString(" · "))
                        c.address?.let { InfoLine(p.address, it) }
                        InfoLine(p.dpo, listOfNotNull(c.dpoName, c.dpoEmail, c.dpoPhone).joinToString(" · "))
                        InfoLine(p.privacyEmail, c.privacyEmail)
                        InfoLine(p.dataLocation, c.dataLocation)
                    }
                }
            }

            MenuGroup(p.exportData) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(p.exportHint, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = !exporting, onClick = {
                        exporting = true
                        scope.launch {
                            runCatching { repo.exportMyData() }
                                .onSuccess { json ->
                                    val day = Clock.System.now().dateTimeText().take(10).replace("-", "")
                                    openFile(json.encodeToByteArray(), "transitpulse-my-data-$day.json", "application/json")
                                }
                                .onFailure { error = it.toUserMessage(t) }
                            exporting = false
                        }
                    }) { Text(if (exporting) p.exporting else p.exportData) }
                }
            }

            MenuGroup(p.newRequest) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PrivacyRequestKind.entries.filter { it != PrivacyRequestKind.DELETION }.forEach { k ->
                        Row(Modifier.fillMaxWidth().clickable { kind = k }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = kind == k, onClick = { kind = k })
                            Text(p.kind(k))
                        }
                    }
                    OutlinedTextField(details, { details = it.take(2000) }, label = { Text(p.details) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !busy, onClick = { submit(kind, details) }) { Text(p.submit) }
                }
            }

            MenuGroup(p.myRequests) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (requests.isEmpty()) Text(p.noRequests, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    requests.forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.kind(r.kind), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                StatusChip(p.status(r.status), r.status.color())
                            }
                            Text(p.requestedAt(r.createdAt.dateTimeText()) + if (r.status.open) " · " + p.due(r.dueAt.dateTimeText().take(10)) else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            r.details?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            r.response?.let { Text("${p.response}：$it", style = MaterialTheme.typography.bodySmall) }
                            if (r.status == PrivacyRequestStatus.PENDING) TextButton(onClick = {
                                scope.launch { runCatching { repo.cancel(r.id) }.onFailure { error = it.toUserMessage(t) }; version++ }
                            }) { Text(p.cancel) }
                        }
                    }
                }
            }

            if (policies.isNotEmpty()) MenuGroup(p.retention) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    policies.forEach { r -> InfoLine(r.title(legal), r.retention(legal)) }
                }
            }

            MenuGroup(p.deleteAccount) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(p.deleteWarning, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = !busy && requests.none { it.kind == PrivacyRequestKind.DELETION && it.status.open },
                        onClick = { confirmDelete = true }) { Text(p.deleteAccount, color = MaterialTheme.colorScheme.error) }
                }
            }
            Spacer(Modifier.height(16.dp))
            BottomBarSpacer()
        }
    }
    if (confirmDelete) PlatformAlert(
        title = p.deleteAccount, message = p.deleteWarning,
        actions = listOf(
            AlertAction(p.dismiss, AlertAction.Style.CANCEL),
            AlertAction(p.deleteConfirm, AlertAction.Style.DESTRUCTIVE) { submit(PrivacyRequestKind.DELETION, null) },
        ),
        onDismiss = { confirmDelete = false },
    )
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun PrivacyRequestStatus.color() = when (this) {
    PrivacyRequestStatus.PENDING -> BrandColors.Warning
    PrivacyRequestStatus.PROCESSING -> BrandColors.Sky
    PrivacyRequestStatus.COMPLETED -> BrandColors.Success
    PrivacyRequestStatus.REJECTED -> BrandColors.Danger
}

// ---------------------------------------------------------------------
// 平台管理员：合规（资料当事人请求、外泄事件登记、DPO 设置、到期清理）
// ---------------------------------------------------------------------

@Composable
fun PrivacyAdminScreen() {
    val p = strings.privacy
    var section by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 1000.dp)) {
            PlatformSegmented(listOf(p.requestsTitle, p.breachesTitle, p.settingsTitle), section, { section = it })
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 1000.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (section) {
                0 -> PrivacyRequestsAdmin()
                1 -> BreachRegister()
                else -> PrivacySettingsAdmin()
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun PrivacyRequestsAdmin() {
    val repo: PrivacyRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val p = t.privacy
    var list by remember { mutableStateOf<List<PrivacyRequest>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var confirmDeletion by remember { mutableStateOf<PrivacyRequest?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(version) {
        runCatching { repo.allRequests() }.onSuccess { list = it; error = null }.onFailure { error = it.toUserMessage(t) }
    }
    fun run(block: suspend () -> String?) {
        busy = true
        scope.launch {
            runCatching { block() }.onSuccess { r -> info = r?.let(p::result); error = null }.onFailure { error = it.toUserMessage(t) }
            busy = false; version++
        }
    }
    ErrorText(error)
    info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = BrandColors.Success) }
    if (list.isEmpty()) Text(p.noRequests, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val now = Clock.System.now()
    list.forEach { r ->
        var response by remember(r.id) { mutableStateOf(r.response.orEmpty()) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(p.kind(r.kind), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (r.status.open && r.dueAt < now) StatusChip(p.overdue, BrandColors.Danger)
                    StatusChip(p.status(r.status), r.status.color())
                }
                Text("${p.applicant}：" + listOfNotNull(r.userName, r.userCode, r.userEmail, r.userPhone, r.userRole).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall)
                Text(p.requestedAt(r.createdAt.dateTimeText()) + " · " + p.due(r.dueAt.dateTimeText()),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                r.details?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (r.status.open) {
                    OutlinedTextField(response, { response = it.take(2000) }, label = { Text(p.responseHint) }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (r.status == PrivacyRequestStatus.PENDING) OutlinedButton(enabled = !busy, onClick = {
                            run { repo.handle(r.id, PrivacyRequestStatus.PROCESSING, response); null }
                        }) { Text(p.markProcessing) }
                        if (r.kind == PrivacyRequestKind.DELETION) Button(enabled = !busy, onClick = { confirmDeletion = r }) { Text(p.runDeletion) }
                        else Button(enabled = !busy, onClick = { run { repo.handle(r.id, PrivacyRequestStatus.COMPLETED, response); null } }) { Text(p.complete) }
                        OutlinedButton(enabled = !busy, onClick = { run { repo.handle(r.id, PrivacyRequestStatus.REJECTED, response); null } }) {
                            Text(p.reject, color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else r.response?.let { Text("${p.response}：$it", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    confirmDeletion?.let { r ->
        PlatformAlert(
            title = p.runDeletion, message = p.runDeletionConfirm,
            actions = listOf(
                AlertAction(p.dismiss, AlertAction.Style.CANCEL),
                AlertAction(p.runDeletion, AlertAction.Style.DESTRUCTIVE) { run { repo.processDeletion(r.id) } },
            ),
            onDismiss = { confirmDeletion = null },
        )
    }
}

@Composable
private fun BreachRegister() {
    val repo: PrivacyRepository = koinInject()
    val t = strings
    val p = t.privacy
    var list by remember { mutableStateOf<List<BreachIncident>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<BreachIncident?>(null) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) {
        runCatching { repo.breaches() }.onSuccess { list = it; error = null }.onFailure { error = it.toUserMessage(t) }
    }
    editing?.let { b -> BreachEditor(b, onDone = { editing = null; version++ }, onCancel = { editing = null }); return }
    Text(p.breachHint, style = MaterialTheme.typography.bodySmall)
    ErrorText(error)
    Button(onClick = { editing = BreachIncident(detectedAt = Clock.System.now()) }) { Text(p.newBreach) }
    val now = Clock.System.now()
    list.forEach { b ->
        Card(Modifier.fillMaxWidth().clickable { editing = b }) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(b.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    StatusChip(p.breachStatus(b.status), when (b.status) {
                        BreachStatus.OPEN -> BrandColors.Danger; BreachStatus.CONTAINED -> BrandColors.Warning; BreachStatus.CLOSED -> BrandColors.Success
                    })
                }
                Text(p.detectedAt.substringBefore("（").substringBefore(" (") + "：" + b.detectedAt.dateTimeText(), style = MaterialTheme.typography.bodySmall)
                b.commissionerDueAt?.let { due ->
                    val late = b.commissionerNotifiedAt == null && due < now
                    Text(
                        b.commissionerNotifiedAt?.let { "${p.commissionerNotified}：${it.dateTimeText()}" } ?: p.commissionerDue(due.dateTimeText()),
                        style = MaterialTheme.typography.bodySmall, color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (b.dataCategories.isNotEmpty()) Text(b.dataCategories.joinToString("、"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun BreachEditor(initial: BreachIncident, onDone: () -> Unit, onCancel: () -> Unit) {
    val repo: PrivacyRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val p = t.privacy
    var title by remember { mutableStateOf(initial.title) }
    var description by remember { mutableStateOf(initial.description.orEmpty()) }
    var detected by remember { mutableStateOf(initial.detectedAt.malaysiaText()) }
    var categories by remember { mutableStateOf(initial.dataCategories.joinToString(", ")) }
    var affected by remember { mutableStateOf(initial.affectedCount?.toString().orEmpty()) }
    var significant by remember { mutableStateOf(initial.significantHarm) }
    var commissioner by remember { mutableStateOf(initial.commissionerNotifiedAt?.malaysiaText().orEmpty()) }
    var subjects by remember { mutableStateOf(initial.subjectsNotifiedAt?.malaysiaText().orEmpty()) }
    var containment by remember { mutableStateOf(initial.containment.orEmpty()) }
    var status by remember { mutableStateOf(initial.status) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun optionalTime(s: String): Result<Instant?> =
        if (s.isBlank()) Result.success(null) else parseMalaysiaTime(s)?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())
    Text(p.breachHint, style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(title, { title = it.take(200) }, label = { Text(p.breachTitle) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(description, { description = it.take(4000) }, label = { Text(p.breachDescription) }, minLines = 3, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(detected, { detected = it }, label = { Text(p.detectedAt) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(categories, { categories = it }, label = { Text(p.categories) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(affected, { affected = it.filter(Char::isDigit).take(9) }, label = { Text(p.affected) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(significant, { significant = it }); Text(p.significant) }
    OutlinedTextField(commissioner, { commissioner = it }, label = { Text(p.commissionerNotified + " · " + p.detectedAt.substringAfter("（").substringAfter("(").trimEnd('）', ')')) },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(subjects, { subjects = it }, label = { Text(p.subjectsNotified) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(containment, { containment = it.take(4000) }, label = { Text(p.containment) }, minLines = 2, modifier = Modifier.fillMaxWidth())
    PlatformSegmented(BreachStatus.entries.map(p::breachStatus), BreachStatus.entries.indexOf(status), { status = BreachStatus.entries[it] })
    ErrorText(error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onCancel) { Text(p.dismiss) }
        Button(enabled = !busy && title.isNotBlank(), onClick = {
            val d = parseMalaysiaTime(detected)
            val c = optionalTime(commissioner)
            val s = optionalTime(subjects)
            if (d == null || c.isFailure || s.isFailure) { error = p.invalidTime; return@Button }
            busy = true
            scope.launch {
                runCatching {
                    repo.saveBreach(initial.copy(
                        title = title.trim(), description = description.ifBlank { null }, detectedAt = d,
                        dataCategories = categories.split(',', '，', '、').map { it.trim() }.filter { it.isNotEmpty() },
                        affectedCount = affected.toIntOrNull(), significantHarm = significant,
                        commissionerNotifiedAt = c.getOrNull(), subjectsNotifiedAt = s.getOrNull(),
                        containment = containment.ifBlank { null }, statusDb = status.db,
                    ))
                }.onSuccess { onDone() }.onFailure { error = it.toUserMessage(t) }
                busy = false
            }
        }) { Text(t.save) }
    }
}

/** 按马来西亚时间（UTC+8）显示成可编辑的 “YYYY-MM-DD HH:MM”。 */
private fun Instant.malaysiaText(): String {
    val l = toLocalDateTime(TimeZone.of("Asia/Kuala_Lumpur"))
    fun two(v: Int) = v.toString().padStart(2, '0')
    return "${l.year}-${two(l.month.ordinal + 1)}-${two(l.day)} ${two(l.hour)}:${two(l.minute)}"
}

@Composable
private fun PrivacySettingsAdmin() {
    val repo: PrivacyRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val p = t.privacy
    var c by remember { mutableStateOf<PrivacyContact?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { repo.contact() }.onSuccess { c = it }.onFailure { error = it.toUserMessage(t) } }
    fun run(block: suspend () -> String?) {
        busy = true
        scope.launch {
            runCatching { block() }.onSuccess { r -> info = r ?: t.privacy.done; error = null }.onFailure { error = it.toUserMessage(t); info = null }
            busy = false
        }
    }
    ErrorText(error)
    info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = BrandColors.Success) }
    c?.let { cur ->
        MenuGroup(p.settingsTitle) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                @Composable fun field(label: String, value: String?, update: (String) -> PrivacyContact) =
                    OutlinedTextField(value.orEmpty(), { c = update(it) }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                field(p.controllerName, cur.controllerName) { cur.copy(controllerName = it) }
                field(p.registrationNo, cur.registrationNo) { cur.copy(registrationNo = it) }
                field(p.address, cur.address) { cur.copy(address = it) }
                field(p.dpoName, cur.dpoName) { cur.copy(dpoName = it) }
                field(p.dpoEmail, cur.dpoEmail) { cur.copy(dpoEmail = it) }
                field(p.dpoPhone, cur.dpoPhone) { cur.copy(dpoPhone = it) }
                field(p.privacyEmail, cur.privacyEmail) { cur.copy(privacyEmail = it) }
                field(p.dataLocation, cur.dataLocation) { cur.copy(dataLocation = it) }
                Button(enabled = !busy && cur.controllerName.isNotBlank(), onClick = { run { repo.updateContact(cur); null } }) { Text(t.save) }
            }
        }
    }
    MenuGroup(p.purgeTitle) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(p.purgeHint, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = { run { p.result(repo.purgeExpired().toString()) } }) { Text(p.purgeNow) }
                OutlinedButton(enabled = !busy, onClick = { run { p.result(repo.runPurgeQueue()) } }) { Text(p.purgeQueue) }
            }
        }
    }
}
