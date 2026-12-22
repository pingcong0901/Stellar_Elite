package com.transitpulse.designsystem

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.windowInsetsPadding

import androidx.compose.foundation.layout.safeDrawing

import androidx.compose.foundation.layout.WindowInsets

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.transitpulse.core.data.OcrQuotaExceededException
import com.transitpulse.core.data.ServiceNotConfiguredException
import com.transitpulse.core.data.VerificationRepository
import com.transitpulse.core.i18n.verification
import com.transitpulse.core.model.AddressForm
import com.transitpulse.core.model.DocumentKind
import com.transitpulse.core.model.Gender
import com.transitpulse.core.model.PhoneNumbers
import com.transitpulse.core.model.PlaceSuggestion
import com.transitpulse.core.model.VerificationDocument
import com.transitpulse.core.model.VerificationStatus
import com.transitpulse.core.model.daysFrom
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.extension
import io.github.vinceglb.filekit.compressImage
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.koin.compose.koinInject
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

// =====================================================================
// 认证表单通用组件：全屏弹窗、日期、性别、手机号、地址搜索、证件上传、问题列表
// =====================================================================

/** 选好的文件（图片已压缩为 JPEG）。 */
class PickedFile(val bytes: ByteArray, val extension: String, val mime: String)

private suspend fun PlatformFile.toPicked(): PickedFile {
    val ext = extension.lowercase()
    if (ext == "pdf") return PickedFile(readBytes(), "pdf", "application/pdf")
    // 照片统一压缩成 JPEG（最长边 2400 像素），既保证识别清晰度，也控制上传大小
    val jpeg = runCatching { FileKit.compressImage(this, quality = 85, maxWidth = 2400, maxHeight = 2400) }.getOrNull()
    return if (jpeg != null) PickedFile(jpeg, "jpg", "image/jpeg")
    else PickedFile(readBytes(), ext.ifBlank { "jpg" }, if (ext == "png") "image/png" else "image/jpeg")
}

/** 全屏页面（不是弹窗）：标题居中、返回在左上角，[actions] 放在右上角（iOS 为原生标题栏按钮，用 [HeaderTextButton] 等）。 */
@Composable
fun FullScreenDialog(title: String, onDismiss: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    val host = LocalFullScreenHost.current
    if (host != null) {
        // 在底部五页框架里：作为全屏页面盖在当前页面上（不是弹窗），沿用调用处的主题、文案与权限等环境
        val locals = androidx.compose.runtime.currentCompositionLocalContext
        val latestTitle by androidx.compose.runtime.rememberUpdatedState(title)
        val latestDismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
        val latestContent by androidx.compose.runtime.rememberUpdatedState(content)
        val latestActions by androidx.compose.runtime.rememberUpdatedState(actions)
        val latestLocals by androidx.compose.runtime.rememberUpdatedState(locals)
        val key = remember { Any() }
        androidx.compose.runtime.DisposableEffect(host) {
            host.pages.add(key to {
                CompositionLocalProvider(latestLocals) {
                    CompositionLocalProvider(LocalNavCovered provides host.covered(key)) {
                        FullScreenPage(latestTitle, { latestDismiss() }, actions = { latestActions() }) { latestContent() }
                    }
                }
            })
            onDispose { host.pages.removeAll { it.first === key } }
        }
        return
    }
    val t = strings
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    // 与子页面一致：标题居中、返回在左上角
                    PageHeader(title, onBack = onDismiss, actions = actions)
                    HorizontalDivider()
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) { content() }
                }
            }
        }
    }
}

/** 全屏页面：标题居中、返回在左上角，内容可滚动；宽屏时内容居中、最宽 720。 */
@Composable
fun FullScreenPage(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        GlassPage(title, onBack = onBack, actions = actions) { top ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .padding(top = top + 8.dp, bottom = 24.dp).wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content() }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
fun VerificationStatusChip(status: VerificationStatus?, valid: Boolean = status == VerificationStatus.VERIFIED) {
    val v = strings.verification
    StatusChip(
        v.status(status),
        when {
            status == VerificationStatus.VERIFIED && valid -> BrandColors.Success
            status == VerificationStatus.REJECTED -> MaterialTheme.colorScheme.error
            status == VerificationStatus.VERIFIED -> BrandColors.Warning
            else -> BrandColors.Sky
        },
    )
}

/** 数据库自动检测出的问题。 */
@Composable
fun IssuesList(issues: List<String>) {
    if (issues.isEmpty()) return
    val v = strings.verification
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(v.savedWithIssues, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
            issues.forEach { Text("• " + v.issue(it), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** 文本输入（带格式过滤与提示）。 */
@Composable
fun FilteredField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    filter: (String) -> String = { it },
    hint: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    enabled: Boolean = true,
) {
    CapsuleTextField(
        value, { onChange(filter(it)) }, label = { Text(label) }, singleLine = true, enabled = enabled, isError = isError,
        supportingText = hint?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth(),
    )
}


/** 日期：点开系统日历选择（iOS 原生）。 */
@Composable
fun DateField(label: String, value: LocalDate?, onChange: (LocalDate?) -> Unit, enabled: Boolean = true, showExpiry: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth()) {
    val v = strings.verification
    var open by remember { mutableStateOf(false) }
    val days = value?.daysFrom()
    Box(modifier) {
        CapsuleTextField(
            value?.toString().orEmpty(), {}, label = { Text(label) }, readOnly = true, singleLine = true, enabled = enabled,
            placeholder = { Text(v.pickDate) },
            isError = showExpiry && days != null && days < 0,
            supportingText = if (showExpiry && days != null) ({ Text(if (days < 0) v.expired else v.expiresIn(days)) }) else null,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable(enabled = enabled) { open = true })
    }
    if (open) PlatformDatePicker(label, value, onPick = { onChange(it) }, onDismiss = { open = false })
}

/** 时间（24 小时制）：点开系统时间选择。 */
@Composable
fun TimeField(label: String, value: LocalTime?, onChange: (LocalTime) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, isError: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        CapsuleTextField(
            value?.let { "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" }.orEmpty(), {},
            label = { Text(label) }, readOnly = true, singleLine = true, enabled = enabled, isError = isError,
            placeholder = { Text("--:--") }, modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable(enabled = enabled) { open = true })
    }
    if (open) PlatformTimePicker(label, value, onPick = onChange, onDismiss = { open = false })
}

/** 性别：弹出式选项 男 / 女。 */
@Composable
fun GenderField(value: Gender?, onChange: (Gender) -> Unit, enabled: Boolean = true) {
    val v = strings.verification
    var open by remember { mutableStateOf(false) }
    Box {
        CapsuleTextField(
            if (value == null) "" else v.gender(value), {}, label = { Text(v.gender) }, readOnly = true, singleLine = true,
            enabled = enabled, placeholder = { Text(v.select) }, modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable(enabled = enabled) { open = true })
    }
    if (open) {
        PlatformAlert(v.gender, null,
            Gender.entries.map { g -> AlertAction(v.gender(g)) { onChange(g) } } + AlertAction(v.cancel, AlertAction.Style.CANCEL)) { open = false }
    }
}

/** 手机号：区号只提供 +60 / +65 / +86 / +852。 */
@Composable
fun MobileField(dial: String, local: String, onDial: (String) -> Unit, onLocal: (String) -> Unit, label: String, enabled: Boolean = true) {
    val t = strings
    var open by remember { mutableStateOf(false) }
    val e164 = PhoneNumbers.toAllowedMobile(dial, local)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.height(56.dp)) {
                Text("${PhoneNumbers.mobileDialCodes.firstOrNull { it.dial == dial }?.iso.orEmpty()} $dial")
            }
            if (hasNativeNavBar) {
                // iOS：系统原生选项表
                if (open) PlatformActionSheet(null, PhoneNumbers.mobileDialCodes.map { code ->
                    AlertAction("${code.dial}  ${code.name(t.language)}") { onDial(code.dial) }
                }) { open = false }
            } else DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                PhoneNumbers.mobileDialCodes.forEach { code ->
                    DropdownMenuItem(text = { Text("${code.dial}  ${code.name(t.language)}") }, onClick = { onDial(code.dial); open = false })
                }
            }
        }
        CapsuleTextField(
            local, { onLocal(it.filter { c -> c.isDigit() || c in " -" }.take(16)) }, label = { Text(label) }, singleLine = true,
            enabled = enabled, isError = local.isNotBlank() && e164 == null,
            supportingText = if (local.isNotBlank() && e164 == null) ({ Text(t.phoneInvalid) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 地址：上方是 Google 地图地址搜索（选中后一键填充），下方是拆分的地址字段。
 * [upper] 为 true 时只允许英文、数字、标点并自动大写（企业注册地址）。
 */
@OptIn(ExperimentalUuidApi::class)
@Composable
fun AddressFields(
    address: AddressForm,
    onChange: (AddressForm) -> Unit,
    upper: Boolean,
    showCountry: Boolean,
    showPostcode: Boolean = true,
    enabled: Boolean = true,
) {
    val repo: VerificationRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val v = t.verification
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var token by remember { mutableStateOf(Uuid.random().toString()) }
    var searching by remember { mutableStateOf(false) }
    val f: (String) -> String = if (upper) { s -> com.transitpulse.core.model.InputRules.upperAddress(s) } else { s -> s.take(200) }

    LaunchedEffect(query) {
        if (query.trim().length < 3) { suggestions = emptyList(); return@LaunchedEffect }
        delay(400)
        searching = true
        runCatching { repo.searchPlaces(query, token, if (t.language == com.transitpulse.core.model.AppLanguage.ZH) "zh" else "en") }
            .onSuccess { suggestions = it; message = null }
            .onFailure { message = if (it is ServiceNotConfiguredException) v.placesNotConfigured else it.message }
        searching = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            CapsuleTextField(
                query, { query = it }, label = { Text(v.searchAddress) }, singleLine = true, enabled = enabled,
                supportingText = { Text(message ?: v.searchHint) },
                trailingIcon = if (searching) ({ CircularProgressIndicator(Modifier.height(20.dp).widthIn(max = 20.dp), strokeWidth = 2.dp) }) else null,
                modifier = Modifier.fillMaxWidth(),
            )
            DropdownMenu(expanded = suggestions.isNotEmpty(), onDismissRequest = { suggestions = emptyList() }) {
                suggestions.forEach { s ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(s.primary, fontWeight = FontWeight.SemiBold)
                                if (s.secondary.isNotBlank()) Text(s.secondary, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        onClick = {
                            suggestions = emptyList()
                            scope.launch {
                                runCatching { repo.placeAddress(s.placeId, token) }
                                    .onSuccess { place ->
                                        val merged = address.mergeFrom(place)
                                        onChange(if (upper) merged.upper() else merged)
                                        query = ""
                                        token = Uuid.random().toString()     // 一次搜索会话结束
                                    }
                                    .onFailure { message = if (it is ServiceNotConfiguredException) v.placesNotConfigured else it.message }
                            }
                        },
                    )
                }
            }
        }
        // 粘贴的整段地址（含 5 位邮编或逗号）可直接本地拆分，不走地图搜索
        if (query.trim().length >= 8 && (Regex("""\b\d{5}\b""").containsMatchIn(query) || query.count { it == ',' } >= 2)) {
            TextButton(onClick = {
                val parts = com.transitpulse.core.model.DocumentParsers.splitAddress(query)
                val merged = address.copy(
                    unit = parts.unit, street = parts.street, garden = parts.garden,
                    city = parts.city.ifBlank { address.city }, state = parts.state.ifBlank { address.state },
                    postcode = parts.postcode.ifBlank { address.postcode },
                )
                onChange(if (upper) merged.upper() else merged)
                suggestions = emptyList(); query = ""
            }, enabled = enabled) { Text(v.splitFullAddress) }
        } else Text(v.fullAddressHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (upper) Text(v.upperEnglishHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilteredField(v.addrUnit + v.optional, address.unit, { onChange(address.copy(unit = it)) }, f, enabled = enabled)
        FilteredField(v.addrStreet, address.street, { onChange(address.copy(street = it)) }, f, enabled = enabled)
        FilteredField(v.addrGarden + v.optional, address.garden, { onChange(address.copy(garden = it)) }, f, enabled = enabled)
        FilteredField(v.addrCity, address.city, { onChange(address.copy(city = it)) }, f, enabled = enabled)
        FilteredField(v.addrState, address.state, { onChange(address.copy(state = it)) }, f, enabled = enabled)
        if (showPostcode) {
            FilteredField(
                v.addrPostcode + if (showCountry) v.optional else "", address.postcode, { onChange(address.copy(postcode = it)) },
                { f(it).filter { c -> c.isLetterOrDigit() || c == ' ' || c == '-' }.take(10) }, enabled = enabled,
            )
        }
        if (showCountry) FilteredField(v.addrCountry, address.country, { onChange(address.copy(country = it)) }, f, enabled = enabled)
    }
}

/**
 * 一种证件文件：显示是否已上传，提供拍照 / 相册 / 文件（PDF）上传与查看。
 * 选好文件后由 [onPicked] 负责上传与识别。
 */
@Composable
fun DocumentUploadRow(
    kind: DocumentKind,
    document: VerificationDocument?,
    busy: Boolean,
    onPicked: (PickedFile) -> Unit,
    enabled: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val v = strings.verification
    var viewing by remember { mutableStateOf(false) }
    val handle: (PlatformFile?) -> Unit = { file -> if (file != null) scope.launch { onPicked(file.toPicked()) } }
    val camera = rememberCameraCapture(handle)
    val photos = rememberFilePickerLauncher(type = FileKitType.Image, onResult = handle)
    val files = rememberFilePickerLauncher(type = FileKitType.File(listOf("pdf", "jpg", "jpeg", "png")), onResult = handle)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(v.docKind(kind) + v.required, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusChip(if (document != null) v.uploaded else v.notUploaded, if (document != null) BrandColors.Success else BrandColors.Warning)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val can = enabled && !busy
                camera?.let { open -> OutlinedButton(onClick = open, enabled = can) { Text(v.takePhoto) } }
                OutlinedButton(onClick = { photos.launch() }, enabled = can) { Text(v.choosePhoto) }
                if (kind.allowsPdf) OutlinedButton(onClick = { files.launch() }, enabled = can) { Text(v.chooseFile) }
                if (document != null) TextButton(onClick = { viewing = true }) { Text(v.view) }
            }
        }
    }
    if (viewing && document != null) DocumentViewerDialog(document) { viewing = false }
}

/** 查看证件文件：图片直接显示，PDF 用系统浏览器打开（临时链接 10 分钟有效）。 */
@Composable
fun DocumentViewerDialog(document: VerificationDocument, onDismiss: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val uri = LocalUriHandler.current
    val v = strings.verification
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(document.id) {
        if (document.isPdf) {
            runCatching { uri.openUri(repo.signedUrl(document)) }.onFailure { error = it.message }
            if (error == null) onDismiss()
        } else {
            runCatching { repo.download(document).decodeToImageBitmap() }.onSuccess { image = it }.onFailure { error = it.message }
        }
    }
    if (document.isPdf && error == null) return
    FullScreenDialog(v.docKind(document.kind), onDismiss) {
        ErrorText(error)
        image?.let { Image(it, contentDescription = v.docKind(document.kind), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 900.dp)) }
            ?: if (error == null) CircularProgressIndicator() else Unit
    }
}

/** 上传证件后识别文字，失败时给出可读提示（识别只用于预填，不影响上传）。 */
suspend fun recognizeText(repo: VerificationRepository, doc: VerificationDocument, onMessage: (String) -> Unit, messages: com.transitpulse.core.i18n.VerificationStrings): String? =
    try {
        repo.recognize(doc)
    } catch (e: ServiceNotConfiguredException) {
        onMessage(messages.ocrNotConfigured); null
    } catch (e: OcrQuotaExceededException) {
        onMessage(messages.ocrQuota); null
    } catch (e: Exception) {
        onMessage(messages.recognizeNothing); null
    }
