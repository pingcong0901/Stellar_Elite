package com.transitpulse.designsystem.chat

import com.transitpulse.designsystem.CapsuleTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.ChatStrings
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.BlockedUser
import com.transitpulse.core.model.ChatContact
import com.transitpulse.core.model.ChatIdentity
import com.transitpulse.core.model.ChatReport
import com.transitpulse.core.model.ConversationSummary
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.Avatar
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.CapsuleTextField
import com.transitpulse.designsystem.MenuGroup
import com.transitpulse.designsystem.MenuRow
import com.transitpulse.designsystem.PageHeader
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.PlatformSegmented
import com.transitpulse.designsystem.PlatformSwitch
import com.transitpulse.designsystem.RowDivider
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal fun ChatStrings.roleName(kind: String?) = when (kind) {
    "owner" -> roleOwner
    "manager" -> roleManager
    "passenger" -> rolePassenger
    "platform" -> support
    else -> roleDriver
}

/** 身份 · 公司（其他公司的人显示公司名）。 */
internal fun ChatStrings.personLine(p: ChatContact) =
    listOfNotNull(roleName(p.memberKind), p.companyName?.takeIf { !p.colleague && it.isNotBlank() }).joinToString(" · ")

// ---------------------------------------------------------------------
// 讯息页置顶的官方客服
// ---------------------------------------------------------------------
@Composable
internal fun SupportRow(summary: ConversationSummary?, c: ChatStrings, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
        .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(AppIcons.Support, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.support, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                summary?.lastMessageAt?.let { Text(c.timeLabel(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(summary?.lastKind?.let { c.preview(it, summary.lastBody) } ?: c.supportHint, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val unread = summary?.unread ?: 0
                if (unread > 0) Box(Modifier.padding(start = 8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 7.dp, vertical = 2.dp)) {
                    Text(if (unread > 99) "99+" else unread.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------
// 新建聊天：按用户号 / 手机号精确查找
// ---------------------------------------------------------------------
@Composable
internal fun AddByCodeSection(busy: Boolean, onFound: (ChatContact) -> Unit) {
    val repo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ChatContact?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    fun find() {
        if (query.isBlank() || searching) return
        searching = true; message = null; result = null
        scope.launch {
            runCatching { repo.findUser(query) }
                .onSuccess { result = it; if (it == null) message = c.notFound }
                .onFailure { message = it.toUserMessage(t) }
            searching = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(c.addByCode, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CapsuleTextField(query, { query = it.take(30); message = null }, placeholder = { Text(c.addByCodeHint) }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { find() }),
                modifier = Modifier.weight(1f))
            Button(onClick = ::find, enabled = !searching && query.isNotBlank()) { Text(c.find) }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        result?.let { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(p.fullName, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.fullName ?: "—", fontWeight = FontWeight.Medium)
                    Text(c.personLine(p.copy(colleague = false)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { onFound(p) }, enabled = !busy) { Text(c.startChat) }
            }
        }
    }
}

// ---------------------------------------------------------------------
// 聊天信息：单聊 = 拉黑 / 举报；群聊 = 成员、举报、退出
// ---------------------------------------------------------------------
@Composable
internal fun ChatInfoScreen(chat: OpenChat, onBack: () -> Unit, onLeft: () -> Unit) {
    val repo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    val me = repo.myId
    var people by remember { mutableStateOf<List<ChatContact>>(emptyList()) }
    var blocked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmBlock by remember { mutableStateOf<ChatContact?>(null) }
    var reportTarget by remember { mutableStateOf<String?>(null) }   // 被举报人（群聊可为空）
    var reporting by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(chat.conversationId, version) {
        runCatching {
            people = repo.people(chat.conversationId)
            blocked = repo.blockedUsers().map { it.userId }.toSet()
        }.onFailure { error = it.toUserMessage(t) }
    }
    val peer = people.firstOrNull { it.userId != me }

    notice?.let { PlatformAlert(c.chatInfo, it, listOf(AlertAction(c.done))) { notice = null } }
    confirmBlock?.let { p ->
        PlatformAlert(c.block, c.blockConfirm(p.fullName ?: ""), listOf(
            AlertAction(c.cancel, AlertAction.Style.CANCEL),
            AlertAction(c.block, AlertAction.Style.DESTRUCTIVE) {
                scope.launch { runCatching { repo.block(p.userId) }.onSuccess { version++ }.onFailure { error = it.toUserMessage(t) } }
            },
        )) { confirmBlock = null }
    }
    if (reporting) {
        PlatformAlert(c.report, c.reportReason, c.reportReasons.map { reason ->
            AlertAction(reason) {
                scope.launch {
                    runCatching { repo.report(chat.conversationId, reportTarget, null, reason) }
                        .onSuccess { notice = c.reportSent }.onFailure { error = it.toUserMessage(t) }
                }
            }
        } + AlertAction(c.cancel, AlertAction.Style.CANCEL)) { reporting = false }
    }
    if (confirmLeave) {
        PlatformAlert(c.leaveGroup, null, listOf(
            AlertAction(c.cancel, AlertAction.Style.CANCEL),
            AlertAction(c.leaveGroup, AlertAction.Style.DESTRUCTIVE) {
                scope.launch { runCatching { repo.leaveGroup(chat.conversationId) }.onSuccess { onLeft() }.onFailure { error = it.toUserMessage(t) } }
            },
        )) { confirmLeave = false }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        PageHeader(c.chatInfo, onBack = onBack)
        LazyColumn(Modifier.fillMaxSize().widthIn(max = 900.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { ErrorText(error) }
            if (!chat.isGroup && peer != null) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Avatar(peer.fullName, 84.dp)
                        Text(peer.fullName ?: "—", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(c.personLine(peer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item {
                    MenuGroup {
                        if (peer.userId in blocked) MenuRow(c.unblock) {
                            scope.launch { runCatching { repo.unblock(peer.userId) }.onSuccess { version++ }.onFailure { error = it.toUserMessage(t) } }
                        } else MenuRow(c.block) { confirmBlock = peer }
                        HorizontalDivider()
                        MenuRow(c.report) { reportTarget = peer.userId; reporting = true }
                    }
                }
            }
            if (chat.isGroup) {
                item { Text(c.members + " · ${people.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(people, key = { it.userId }) { p ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(p.fullName, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(p.fullName ?: "—", fontWeight = FontWeight.Medium)
                            Text(c.personLine(p), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (p.userId != me) TextButton(onClick = { reportTarget = p.userId; reporting = true }) { Text(c.report) }
                    }
                }
                item {
                    MenuGroup {
                        MenuRow(c.report) { reportTarget = null; reporting = true }
                        HorizontalDivider()
                        MenuRow(c.leaveGroup) { confirmLeave = true }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------
// 「我的」页：用户号、手机号查找开关、黑名单
// ---------------------------------------------------------------------
@Suppress("DEPRECATION")
/**
 * 「我」页顶部卡片：圆形头像，右边三行——昵称、所属公司、ID（点 ID 复制，点“修改”自定义 ID）。
 * ID 默认由后端生成，自定义后全平台唯一（set_user_code）。
 */
@Composable
fun MeProfileCard(name: String, companyName: String?, onEditId: (current: String) -> Unit) {
    val repo: ChatRepository = koinInject()
    val c = strings.chat
    val clipboard = LocalClipboardManager.current
    var identity by remember { mutableStateOf<ChatIdentity?>(null) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { repo.myIdentity() }.onSuccess { identity = it } }
    androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(name, 64.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                companyName?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                identity?.let { id ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ID: " + id.userCode, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).clip(CircleShape).clickable {
                                clipboard.setText(AnnotatedString(id.userCode)); copied = true
                            })
                        if (copied) Text("  " + c.copied, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            identity?.let { id -> TextButton(onClick = { onEditId(id.userCode) }) { Text(c.editUserCode) } }
        }
    }
}

/** 修改 ID（子页面）。 */
@Composable
fun EditUserCodeScreen(current: String, onBack: () -> Unit) {
    val repo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    var code by remember { mutableStateOf(current) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PageHeader(c.editUserCode, onBack = onBack)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CapsuleTextField(code, { v -> code = v.uppercase().filter { it.isLetterOrDigit() || it == '_' }.take(20) },
                label = { Text(c.newUserCode) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
            Text(c.userCodeRules, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ErrorText(error)
            Button(onClick = {
                busy = true; error = null
                scope.launch {
                    runCatching { repo.setUserCode(code) }.onSuccess { onBack() }.onFailure { error = it.toUserMessage(t) }
                    busy = false
                }
            }, enabled = !busy && code.length >= 6 && code != current, modifier = Modifier.fillMaxWidth()) { Text(t.save) }
        }
    }
}

/** 「我」页的隐私分组：允许别人用手机号找到我、黑名单。 */
@Composable
fun ChatPrivacyGroup(onBlockedUsers: () -> Unit) {
    val repo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val c = strings.chat
    var identity by remember { mutableStateOf<ChatIdentity?>(null) }
    LaunchedEffect(Unit) { runCatching { repo.myIdentity() }.onSuccess { identity = it } }
    val id = identity ?: return
    MenuGroup(c.privacySection) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(c.phoneDiscoverable, modifier = Modifier.weight(1f))
            PlatformSwitch(id.phoneDiscoverable, { on ->
                identity = id.copy(phoneDiscoverable = on)
                scope.launch { runCatching { repo.setPhoneDiscoverable(on) }.onFailure { identity = id } }
            })
        }
        HorizontalDivider()
        MenuRow(c.blockedUsers, onClick = onBlockedUsers)
    }
}

/** 黑名单（子页面）。 */
@Composable
fun BlockedUsersScreen(onBack: () -> Unit) {
    val repo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    var list by remember { mutableStateOf<List<BlockedUser>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) { runCatching { repo.blockedUsers() }.onSuccess { list = it }; loaded = true }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PageHeader(c.blockedUsers, onBack = onBack)
        LazyColumn(Modifier.fillMaxSize()) {
            if (loaded && list.isEmpty()) item { Text(c.noBlocked, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
            items(list, key = { it.userId }) { b ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(b.fullName, 40.dp)
                    Text(b.fullName ?: "—", modifier = Modifier.weight(1f))
                    TextButton(onClick = { scope.launch { runCatching { repo.unblock(b.userId) }; version++ } }) { Text(c.unblock) }
                }
                RowDivider(68.dp)
            }
        }
    }
}

// ---------------------------------------------------------------------
// 平台管理员：聊天举报
// ---------------------------------------------------------------------
@Composable
internal fun ReportsScreen(onBack: () -> Unit) {
    val repo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    var list by remember { mutableStateOf<List<ChatReport>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) {
        runCatching { repo.reports() }.onSuccess { list = it; error = null }.onFailure { error = it.toUserMessage(t) }
        loaded = true
    }
    val shown = list.filter { if (filter == 0) it.open else !it.open }
    Column(Modifier.fillMaxSize()) {
        PageHeader(c.reports, onBack = onBack)
        Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlatformSegmented(listOf(c.statusOpen, c.statusResolved), filter, { filter = it })
            ErrorText(error)
        }
        LazyColumn(Modifier.fillMaxSize().widthIn(max = 900.dp)) {
            if (loaded && shown.isEmpty()) item { Text(c.noReports, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
            items(shown, key = { it.id }) { r ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.reason, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(c.timeLabel(r.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${c.reported}：${r.reportedName ?: "—"}" + (r.reportedCode?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.bodySmall)
                    Text("${c.reporter}：${r.reporterName ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    r.snapshotText()?.let {
                        Text("“$it”", style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp))
                    }
                    if (r.open) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { scope.launch { runCatching { repo.handleReport(r.id, true, null) }.onFailure { error = it.toUserMessage(t) }; version++ } }) { Text(c.resolve) }
                        OutlinedButton(onClick = { scope.launch { runCatching { repo.handleReport(r.id, false, null) }.onFailure { error = it.toUserMessage(t) }; version++ } }) { Text(c.dismiss) }
                    } else Text(if (r.status == "resolved") c.statusResolved else c.statusDismissed, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RowDivider(16.dp)
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
}
