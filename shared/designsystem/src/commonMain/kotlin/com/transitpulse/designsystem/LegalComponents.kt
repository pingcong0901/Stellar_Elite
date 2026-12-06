package com.transitpulse.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ComplianceRepository
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.model.CompanyDocument
import com.transitpulse.core.model.LegalDocument
import com.transitpulse.core.model.SignupConsent
import com.transitpulse.core.model.LegalLanguage
import com.transitpulse.core.model.PendingLegalDocument
import com.transitpulse.core.model.PlatformContact
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.presentation.toUserMessage
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

// ---------------------------------------------------------------------
// 简单 Markdown（政策正文只用标题、列表、段落、粗体）
// ---------------------------------------------------------------------

@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        text.lines().forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.isBlank() -> Spacer(Modifier.height(4.dp))
                line.startsWith("### ") -> Text(inline(line.removePrefix("### ")), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                line.startsWith("## ") -> Text(inline(line.removePrefix("## ")), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                line.startsWith("# ") -> Text(inline(line.removePrefix("# ")), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                line.trimStart().startsWith("- ") -> Text(inline("• " + line.trimStart().removePrefix("- ")), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                line.startsWith("> ") -> Text(inline(line.removePrefix("> ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Regex("^\\d+\\. ").containsMatchIn(line) -> Text(inline(line), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                else -> Text(inline(line), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** 处理 **粗体** 与 Markdown 转义的反斜杠。 */
private fun inline(text: String): AnnotatedString = buildAnnotatedString {
    val clean = text.replace(Regex("\\\\([\\\\`*_{}\\[\\]()#+\\-.!])"), "$1")
    val parts = clean.split("**")
    parts.forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}

// ---------------------------------------------------------------------
// 查看一份平台政策
// ---------------------------------------------------------------------

@Composable
fun LegalDocumentDialog(code: String, onDismiss: () -> Unit) {
    val repo: ComplianceRepository = koinInject()
    val t = strings
    val c = t.compliance
    val legal = LocalLegalLanguage.current
    var doc by remember(code) { mutableStateOf<LegalDocument?>(null) }
    var error by remember(code) { mutableStateOf<String?>(null) }
    LaunchedEffect(code) {
        runCatching { repo.legalDocument(code) }
            .onSuccess { doc = it; if (it == null) error = t.genericError }
            .onFailure { error = it.toUserMessage(t) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(doc?.let { "${it.docNo}. ${it.title(legal)}" } ?: t.loading) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val d = doc
                when {
                    error != null -> ErrorText(error)
                    d == null -> CircularProgressIndicator()
                    else -> {
                        Text(c.versionLine(d.version, d.effectiveOn), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!d.hasTranslation(legal)) Text(c.translationPending, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        MarkdownText(d.body(legal))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

/** 查看一份企业自有文件（纯文本，内容由企业负责）。 */
@Composable
fun CompanyDocumentDialog(title: String, body: String, onDismiss: () -> Unit) {
    val t = strings
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(body.ifBlank { t.compliance.companyDocEmpty }, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

// ---------------------------------------------------------------------
// 注册页：“我已阅读并同意”勾选框 + 文件链接
// ---------------------------------------------------------------------

@Composable
fun ConsentCheckbox(codes: List<String>, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val repo: ComplianceRepository = koinInject()
    val t = strings
    val legal = LocalLegalLanguage.current
    var titles by remember { mutableStateOf<Map<String, LegalDocument>>(emptyMap()) }
    var viewing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { repo.legalIndex() }.onSuccess { list -> titles = list.associateBy { it.code } } }
    Row(verticalAlignment = Alignment.Top) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t.compliance.agreePrefix, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { onCheckedChange(!checked) })
            codes.forEach { code ->
                val doc = titles[code]
                Text(
                    (doc?.title(legal) ?: SignupConsent.fallbackTitle(code, legal)).let { if (legal == LegalLanguage.ZH) "《$it》" else "“$it”" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { viewing = code },
                )
            }
        }
    }
    viewing?.let { LegalDocumentDialog(it) { viewing = null } }
}

// ---------------------------------------------------------------------
// 登录后：未同意 / 文件改版时要求确认
// ---------------------------------------------------------------------

/**
 * 登录后检查是否有需要同意的文件（数据库按身份与版本判断）。
 * 有则先显示确认页，同意后才进入 [content]；拒绝则退出登录。网络失败时不阻塞使用。
 */
@Composable
fun LegalGate(profile: Profile, onSignOut: () -> Unit, content: @Composable () -> Unit) {
    val repo: ComplianceRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.compliance
    val legal = LocalLegalLanguage.current
    var checked by remember(profile.id) { mutableStateOf(false) }
    var pending by remember(profile.id) { mutableStateOf<List<PendingLegalDocument>>(emptyList()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(profile.id) {
        runCatching { repo.pendingConsents() }.onSuccess { pending = it }
        checked = true
    }
    when {
        !checked -> LoadingScreen()
        pending.isEmpty() -> content()
        else -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Card(Modifier.widthIn(max = 520.dp)) {
                Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(c.gateTitle, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    Text(c.gateBody, style = MaterialTheme.typography.bodySmall)
                    pending.forEach { doc ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${doc.docNo}. ${doc.title(legal)}（${doc.version}）", modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewing = doc.code }) { Text(c.view) }
                        }
                    }
                    ErrorText(error)
                    PrimaryButton(c.agreeContinue, loading = saving, onClick = {
                        scope.launch {
                            saving = true
                            error = null
                            runCatching { repo.accept(pending.map { it.code }) }
                                .onSuccess { pending = runCatching { repo.pendingConsents() }.getOrDefault(emptyList()) }
                                .onFailure { error = it.toUserMessage(t) }
                            saving = false
                        }
                    })
                    TextButton(onClick = onSignOut, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(c.declineSignOut) }
                }
            }
        }
    }
    viewing?.let { LegalDocumentDialog(it) { viewing = null } }
}

// ---------------------------------------------------------------------
// 设置 → 协议与联系我们
// ---------------------------------------------------------------------

@Composable
fun LegalCenterScreen(profile: Profile?, onDismiss: () -> Unit) {
    val repo: ComplianceRepository = koinInject()
    val uri = LocalUriHandler.current
    val t = strings
    val c = t.compliance
    val legal = LocalLegalLanguage.current
    var index by remember { mutableStateOf<List<LegalDocument>>(emptyList()) }
    var companyDocs by remember { mutableStateOf<List<CompanyDocument>>(emptyList()) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var viewingCompanyDoc by remember { mutableStateOf<CompanyDocument?>(null) }
    var openError by remember { mutableStateOf(false) }
    val isDriver = profile?.role == UserRole.DRIVER
    LaunchedEffect(Unit) {
        runCatching { repo.legalIndex() }.onSuccess { index = it }
        if (profile?.companyId != null) {
            runCatching { repo.companyDocuments(profile.companyId) }.onSuccess { list ->
                companyDocs = list.filter { !isDriver || it.kind.forDrivers }
            }
        }
    }
    fun open(link: String) {
        openError = runCatching { uri.openUri(link) }.isFailure
    }
    // 子页面（标题居中、返回在左上角，不显示底部栏）
    Column(Modifier.fillMaxSize()) {
        PageHeader(c.legalCenter, onBack = onDismiss)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp).widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // 联系我们 / 投诉
                Text(c.contactUs, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                ContactLine(c.supportEmail, PlatformContact.SUPPORT_EMAIL) { open(PlatformContact.mailto(PlatformContact.SUPPORT_EMAIL, c.complaintSubject)) }
                ContactLine(c.generalEmail, PlatformContact.GENERAL_EMAIL) { open(PlatformContact.mailto(PlatformContact.GENERAL_EMAIL, c.complaintSubject)) }
                ContactLine(c.whatsapp, PlatformContact.WHATSAPP) { open(PlatformContact.whatsappUrl()) }
                ContactLine(c.website, PlatformContact.WEBSITE.removePrefix("https://")) { open(PlatformContact.WEBSITE) }
                if (openError) Text(c.openFailed, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text(c.supportHours, style = MaterialTheme.typography.bodySmall)
                Text(c.complaintHint, style = MaterialTheme.typography.bodySmall)
                Text(c.entityLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                // 所属企业的文件（司机：司机协议、乘车规则、保险说明）
                if (profile?.companyId != null && profile.role != UserRole.PASSENGER) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text(c.companyDocsForMe, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val kinds = com.transitpulse.core.model.CompanyDocumentKind.entries.filter { !isDriver || it.forDrivers }
                    kinds.forEach { kind ->
                        val doc = companyDocs.firstOrNull { it.kind == kind }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.companyDocKind(kind), modifier = Modifier.weight(1f))
                            if (doc != null && doc.body.isNotBlank()) TextButton(onClick = { viewingCompanyDoc = doc }) { Text(c.view) }
                            else Text(c.companyDocEmpty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // 平台政策
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text(c.platformPolicies, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (index.isEmpty()) Text(t.loading, style = MaterialTheme.typography.bodySmall)
                index.groupBy { it.audience }.forEach { (audience, docs) ->
                    Text(c.audience(audience), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                    docs.forEach { d ->
                        Text(
                            "${d.docNo}. ${d.title(legal)}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().clickable { viewing = d.code }.padding(vertical = 6.dp),
                        )
                    }
                }
            }
    }
    viewing?.let { LegalDocumentDialog(it) { viewing = null } }
    viewingCompanyDoc?.let { d -> CompanyDocumentDialog(c.companyDocKind(d.kind), d.body) { viewingCompanyDoc = null } }
}

@Composable
private fun ContactLine(label: String, value: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(onClick = onClick) { Text("↗") }
    }
}
