package com.transitpulse.designsystem.chat

import com.transitpulse.designsystem.CapsuleTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.ChatContact
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.Avatar
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.PageHeader
import com.transitpulse.designsystem.RowDivider
import com.transitpulse.designsystem.SearchField
import com.transitpulse.designsystem.strings
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** 新建聊天（点一位同事即开始）或新建群聊（群名 + 勾选成员）。只列出本公司成员。 */
@Composable
internal fun NewChatScreen(group: Boolean, onBack: () -> Unit, onOpen: (OpenChat) -> Unit) {
    val repo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    var contacts by remember { mutableStateOf<List<ChatContact>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { repo.contacts() }.onSuccess { contacts = it }.onFailure { error = it.toUserMessage(t) }
        loaded = true
    }
    fun direct(p: ChatContact) {
        busy = true
        scope.launch {
            runCatching { repo.startDirect(p.userId) }
                .onSuccess { id -> onOpen(OpenChat(id, p.fullName.orEmpty(), false)) }
                .onFailure { error = it.toUserMessage(t) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(if (group) c.newGroup else c.newChat, onBack = onBack) {
            if (group) com.transitpulse.designsystem.HeaderTextButton(
                c.create,
                enabled = !busy && title.isNotBlank() && selected.isNotEmpty(),
                onClick = {
                    busy = true
                    scope.launch {
                        runCatching { repo.createGroup(title.trim(), selected.toList()) }
                            .onSuccess { id -> onOpen(OpenChat(id, title.trim(), true, selected.size + 1)) }
                            .onFailure { error = it.toUserMessage(t) }
                        busy = false
                    }
                },
            )
        }
        Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!group) AddByCodeSection(busy, ::direct)
            if (group) CapsuleTextField(title, { title = it.take(60) }, label = { Text(c.groupName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SearchField(query, { query = it }, c.search)
            if (group) Text(c.chooseMembers + if (selected.isNotEmpty()) " · ${selected.size}" else "",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ErrorText(error)
        }
        val shown = contacts.filter { query.isBlank() || it.fullName.orEmpty().contains(query.trim(), ignoreCase = true) }
        LazyColumn(Modifier.fillMaxSize().widthIn(max = 900.dp)) {
            if (loaded && contacts.isEmpty()) item { Text(c.noContacts, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
            val sections = listOf(c.colleagues to shown.filter { it.colleague }, c.otherContacts to shown.filter { !it.colleague })
            sections.forEach { (label, people) -> if (people.isNotEmpty()) {
            item(key = "h-$label") {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
            }
            items(people, key = { it.userId }) { p ->
                val checked = p.userId in selected
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !busy) {
                        if (group) selected = if (checked) selected - p.userId else selected + p.userId
                        else direct(p)
                    }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Avatar(p.fullName, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(p.fullName ?: "—", fontWeight = FontWeight.Medium)
                        Text(c.personLine(p), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (group) com.transitpulse.designsystem.PlatformCheck(checked, { selected = if (it) selected + p.userId else selected - p.userId })
                }
                RowDivider(72.dp)
            }
            } }
        }
    }
}
