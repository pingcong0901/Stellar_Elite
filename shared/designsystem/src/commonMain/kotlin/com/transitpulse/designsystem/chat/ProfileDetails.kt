package com.transitpulse.designsystem.chat

import com.transitpulse.designsystem.GlassPage
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.data.ProfileRepository
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.model.ChatIdentity
import com.transitpulse.core.model.Profile
import com.transitpulse.core.presentation.toUserMessage
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.Avatar
import com.transitpulse.designsystem.CapsuleTextField
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.MenuRow
import com.transitpulse.designsystem.PageHeader
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.rememberCameraCapture
import com.transitpulse.designsystem.strings
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** 圆形头像：有头像文件时显示照片（私有 bucket avatars，登录后下载并缓存），否则显示名字首字。 */
@Composable
fun ProfileAvatar(path: String?, name: String?, size: Dp, modifier: Modifier = Modifier) {
    val repo: ProfileRepository = koinInject()
    var img by remember(path) { mutableStateOf<ImageBitmap?>(path?.let { repo.cachedAvatar(it) }?.let(::decodeImage)) }
    LaunchedEffect(path) {
        if (path != null && img == null) runCatching { repo.avatar(path) }.onSuccess { img = decodeImage(it) }
    }
    val bitmap = img
    if (bitmap != null) {
        Image(bitmap, contentDescription = name, contentScale = ContentScale.Crop, modifier = modifier.size(size).clip(CircleShape))
    } else {
        Avatar(name, size, modifier = modifier)
    }
}

/** 「我」页顶部卡片：圆形头像，右边三行（昵称、所属公司、ID）；点卡片进入个人资料。 */
@Composable
fun MeProfileCard(profile: Profile, name: String, companyName: String?, onClick: () -> Unit) {
    val repo: ChatRepository = koinInject()
    var identity by remember { mutableStateOf<ChatIdentity?>(null) }
    LaunchedEffect(profile) { runCatching { repo.myIdentity() }.onSuccess { identity = it } }
    Card(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ProfileAvatar(profile.avatarUrl, name, 64.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                companyName?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("ID: " + (identity?.userCode ?: "—"), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private enum class ProfileField { NICKNAME, WECHAT, PHONE, EMAIL }

/**
 * 个人资料（子页面）：头像、昵称、ID、微信号、手机号、邮箱。
 * 昵称属于个人，不属于企业资料；ID 规则见 set_user_code；改邮箱要到新邮箱点确认链接。
 */
@Composable
fun ProfileDetailScreen(profile: Profile, onBack: () -> Unit, onChanged: () -> Unit) {
    val repo: ProfileRepository = koinInject()
    val chatRepo: ChatRepository = koinInject()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val t = strings
    val c = t.chat
    var me by remember(profile.id) { mutableStateOf(profile) }
    var identity by remember { mutableStateOf<ChatIdentity?>(null) }
    var editing by remember { mutableStateOf<ProfileField?>(null) }
    var editId by remember { mutableStateOf(false) }
    var avatarMenu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(editId) { if (!editId) runCatching { chatRepo.myIdentity() }.onSuccess { identity = it } }

    fun upload(file: PlatformFile?) {
        file ?: return
        busy = true; error = null; notice = c.avatarUploading
        scope.launch {
            runCatching {
                val jpeg = avatarJpeg(file.readBytes()) ?: error("avatar_invalid")
                repo.uploadAvatar(jpeg)
            }.onSuccess { me = it; notice = null; onChanged() }.onFailure { error = it.toUserMessage(t); notice = null }
            busy = false
        }
    }
    // 系统原生选图（iOS = PHPicker，Android = 系统照片选择器，桌面 = 文件对话框）与系统相机
    val pickPhoto = rememberFilePickerLauncher(type = FileKitType.Image) { upload(it) }
    val camera = rememberCameraCapture { upload(it) }

    if (editId) {
        identity?.let { id -> key(id.userCode) { EditUserCodeScreen(id.userCode) { editId = false } } }
        return
    }
    editing?.let { field ->
        EditProfileFieldScreen(field, me, repo.email, repo.pendingEmail, onBack = { editing = null }) { updated, sentTo ->
            updated?.let { me = it; onChanged() }
            sentTo?.let { notice = c.emailChangeSent(it) }
            editing = null
        }
        return
    }
    if (avatarMenu) {
        PlatformAlert(c.avatar, null, listOfNotNull(
            AlertAction(c.chooseFromAlbum) { avatarMenu = false; pickPhoto.launch() },
            camera?.let { open -> AlertAction(c.takePhoto) { avatarMenu = false; open() } },
            if (me.avatarUrl != null) AlertAction(c.removeAvatar, AlertAction.Style.DESTRUCTIVE) {
                avatarMenu = false
                scope.launch { runCatching { repo.removeAvatar() }.onSuccess { me = it; onChanged() }.onFailure { error = it.toUserMessage(t) } }
            } else null,
            AlertAction(c.cancel, AlertAction.Style.CANCEL) { avatarMenu = false },
        )) { avatarMenu = false }
    }

    GlassPage(c.profileDetails, onBack = onBack, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { top ->
        Column(Modifier.fillMaxWidth().widthIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(top = top)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) }
            notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp)) }
            Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { avatarMenu = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(c.avatar, modifier = Modifier.weight(1f))
                ProfileAvatar(me.avatarUrl, me.fullName, 56.dp)
                Text("  ›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
            MenuRow(c.nickname, me.fullName ?: c.notSet) { editing = ProfileField.NICKNAME }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editId = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("ID", modifier = Modifier.weight(1f))
                identity?.let { id ->
                    Text(id.userCode, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clip(CircleShape).clickable { clipboard.setText(AnnotatedString(id.userCode)); notice = c.copied }.padding(horizontal = 6.dp))
                }
                Text("  ›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
            MenuRow(c.wechatId, me.wechat ?: c.notSet) { editing = ProfileField.WECHAT }
            HorizontalDivider()
            MenuRow(c.phoneNumber, me.phone ?: c.notSet) { editing = ProfileField.PHONE }
            HorizontalDivider()
            MenuRow(c.emailAddress, repo.email ?: c.notSet) { editing = ProfileField.EMAIL }
            repo.pendingEmail?.let {
                Text(c.emailPending(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            HorizontalDivider()
            Box(Modifier.padding(16.dp))
        }
    }
}

/** 修改单个资料项（子页面）。保存成功回调更新后的资料，或改邮箱时回调新邮箱地址。 */
@Composable
private fun EditProfileFieldScreen(
    field: ProfileField, me: Profile, email: String?, pendingEmail: String?,
    onBack: () -> Unit, onSaved: (Profile?, String?) -> Unit,
) {
    val repo: ProfileRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val c = t.chat
    val initial = when (field) {
        ProfileField.NICKNAME -> me.fullName.orEmpty()
        ProfileField.WECHAT -> me.wechat.orEmpty()
        ProfileField.PHONE -> me.phone.orEmpty()
        ProfileField.EMAIL -> pendingEmail ?: email.orEmpty()
    }
    val (title, hint) = when (field) {
        ProfileField.NICKNAME -> c.nickname to c.nicknameHint
        ProfileField.WECHAT -> c.wechatId to c.wechatHint
        ProfileField.PHONE -> c.phoneNumber to c.phoneHint
        ProfileField.EMAIL -> c.emailAddress to c.emailHint
    }
    var value by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val valid = when (field) {
        ProfileField.NICKNAME -> value.trim().length in 1..40
        ProfileField.WECHAT -> value.isBlank() || Regex("^[A-Za-z0-9_-]{5,40}$").matches(value.trim())
        ProfileField.PHONE -> Regex("^\\+[0-9]{8,15}$").matches(value.replace(Regex("[\\s()-]"), ""))
        ProfileField.EMAIL -> Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(value.trim())
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PageHeader(title, onBack = onBack)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CapsuleTextField(value, { value = it }, label = { Text(title) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = when (field) {
                        ProfileField.PHONE -> KeyboardType.Phone
                        ProfileField.EMAIL -> KeyboardType.Email
                        else -> KeyboardType.Text
                    },
                    imeAction = ImeAction.Done,
                ))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ErrorText(error)
            Button(onClick = {
                busy = true; error = null
                scope.launch {
                    runCatching {
                        when (field) {
                            ProfileField.NICKNAME -> onSaved(repo.update(fullName = value.trim()), null)
                            ProfileField.WECHAT -> onSaved(if (value.isBlank()) repo.update(clearWechat = true) else repo.update(wechat = value.trim()), null)
                            ProfileField.PHONE -> onSaved(repo.update(phone = value.trim()), null)
                            ProfileField.EMAIL -> { repo.changeEmail(value.trim()); onSaved(null, value.trim()) }
                        }
                    }.onFailure { error = it.toUserMessage(t) }
                    busy = false
                }
            }, enabled = !busy && valid && value.trim() != initial, modifier = Modifier.fillMaxWidth()) { Text(t.save) }
            if (!valid && value.isNotEmpty()) Text(when (field) {
                ProfileField.NICKNAME -> c.nicknameInvalid
                ProfileField.WECHAT -> c.wechatInvalid
                ProfileField.PHONE -> c.phoneInvalid
                ProfileField.EMAIL -> c.emailInvalid
            }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
