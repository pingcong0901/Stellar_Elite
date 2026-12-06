package com.transitpulse.designsystem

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.PermissionStrings
import com.transitpulse.core.i18n.permissions
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// =====================================================================
// 系统权限：统一查询 / 申请（Android、iOS 各自实现；桌面都不需要）
// =====================================================================

enum class AppPermission {
    /** 使用 App 期间的位置。 */
    LOCATION,
    /** 始终允许位置（司机上班时 App 在后台也共享位置）。 */
    LOCATION_ALWAYS,
    PHOTOS,
    /** 文件：都用系统文件选择器，各平台都不需要授权，只在权限页说明。 */
    FILES,
    MICROPHONE,
    CAMERA,
    NOTIFICATIONS,
    /** iOS“后台 App 刷新”；Android 为“电池不受限制”（忽略电池优化）。 */
    BACKGROUND_REFRESH,
}

enum class PermissionStatus {
    GRANTED,
    /** 部分允许：只允许部分照片 / 只有大概位置。 */
    LIMITED,
    DENIED,
    NOT_ASKED,
    NOT_REQUIRED;

    val ok get() = this == GRANTED || this == LIMITED || this == NOT_REQUIRED
}

interface PermissionCenter {
    fun status(permission: AppPermission): PermissionStatus
    /** 申请权限；系统不会再弹窗时（已拒绝、只能在设置里改）直接打开系统设置。回调在主线程。 */
    fun request(permission: AppPermission, done: (PermissionStatus) -> Unit)
    fun openSettings()
}

@Composable
expect fun rememberPermissionCenter(): PermissionCenter

/** 本机的小开关（例如“权限页已看过”）；Android = SharedPreferences，iOS = NSUserDefaults，桌面 = Preferences。 */
expect object LocalFlags {
    fun get(key: String): Boolean
    fun set(key: String, value: Boolean)
    /** 本机文字设置（文字大小、备份频率、上次备份时间等）；没有时为 null。 */
    fun getString(key: String): String?
    fun setString(key: String, value: String?)
}

private suspend fun PermissionCenter.await(p: AppPermission): PermissionStatus =
    suspendCancellableCoroutine { c -> request(p) { if (c.isActive) c.resume(it) } }

/** 各端要申请的权限（司机多一项“始终允许位置”）。 */
fun appPermissions(driver: Boolean): List<AppPermission> = buildList {
    add(AppPermission.LOCATION)
    if (driver) add(AppPermission.LOCATION_ALWAYS)
    add(AppPermission.NOTIFICATIONS)
    add(AppPermission.MICROPHONE)
    add(AppPermission.CAMERA)
    add(AppPermission.PHOTOS)
    add(AppPermission.FILES)
    add(AppPermission.BACKGROUND_REFRESH)
}

/** 首次登录后是否要显示权限页（每台设备一次；以后从“设置与帮助 → 权限管理”进入）。 */
const val PERMISSIONS_ONBOARDED = "permissions_onboarded_v1"

/**
 * 权限页：逐项说明用途和当前状态，可单项允许 / 去设置，或“逐项允许”依次弹出系统授权框。
 * 系统设置里的改动回到 App 后自动刷新（每秒重新读取状态）。
 */
@Composable
fun PermissionsScreen(driver: Boolean, onDone: () -> Unit) {
    val p = strings.permissions
    val center = rememberPermissionCenter()
    var tick by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); tick++ } }
    val items = appPermissions(driver)
    val statuses = remember(tick) { items.associateWith { center.status(it) } }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        // 依次申请还没决定过的权限（已拒绝的不会再弹窗，留给用户点“去设置”）
        for (perm in items) {
            if (center.status(perm) != PermissionStatus.NOT_ASKED) continue
            if (perm == AppPermission.BACKGROUND_REFRESH) continue
            center.await(perm)
            tick++
        }
        running = false
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader(p.title, onBack = onDone)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(p.intro, style = MaterialTheme.typography.bodySmall)
            MenuGroup {
                items.forEachIndexed { i, perm ->
                    if (i > 0) HorizontalDivider()
                    PermissionRow(perm, statuses.getValue(perm), driver, p,
                        onAllow = { center.request(perm) { tick++ } },
                        onSettings = { center.openSettings() })
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val anyPending = statuses.any { (k, v) -> v == PermissionStatus.NOT_ASKED && k != AppPermission.BACKGROUND_REFRESH }
            if (anyPending) Button(onClick = { running = true }, enabled = !running, modifier = Modifier.fillMaxWidth()) { Text(p.allowAll) }
            if (anyPending) TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(p.later) }
            else Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(p.done) }
        }
    }
}

@Composable
private fun PermissionRow(
    perm: AppPermission, status: PermissionStatus, driver: Boolean, p: PermissionStrings,
    onAllow: () -> Unit, onSettings: () -> Unit,
) {
    val (title, desc) = when (perm) {
        AppPermission.LOCATION -> p.location to (if (driver) p.locationDriver else p.locationAdmin)
        AppPermission.LOCATION_ALWAYS -> p.locationAlways to p.locationAlwaysDisclosure
        AppPermission.PHOTOS -> p.photos to p.photosDesc
        AppPermission.FILES -> p.files to p.filesDesc
        AppPermission.MICROPHONE -> p.microphone to p.microphoneDesc
        AppPermission.CAMERA -> p.camera to p.cameraDesc
        AppPermission.NOTIFICATIONS -> p.notifications to p.notificationsDesc
        AppPermission.BACKGROUND_REFRESH -> p.backgroundRefresh to (p.backgroundRefreshDesc + if (isAndroidPlatform) "\n" + p.backgroundRefreshAndroid else "")
    }
    val (label, color) = when (status) {
        PermissionStatus.GRANTED -> p.granted to BrandColors.Success
        PermissionStatus.LIMITED -> p.limited to BrandColors.Warning
        PermissionStatus.DENIED -> p.denied to MaterialTheme.colorScheme.error
        PermissionStatus.NOT_ASKED -> p.notAsked to MaterialTheme.colorScheme.onSurfaceVariant
        PermissionStatus.NOT_REQUIRED -> p.notRequired to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("● $label", style = MaterialTheme.typography.labelMedium, color = color)
        }
        when {
            status == PermissionStatus.NOT_ASKED && perm != AppPermission.BACKGROUND_REFRESH ->
                Button(onClick = onAllow) { Text(p.allow) }
            status == PermissionStatus.DENIED || status == PermissionStatus.LIMITED ||
                (perm == AppPermission.BACKGROUND_REFRESH && status == PermissionStatus.NOT_ASKED) ->
                OutlinedButton(onClick = if (perm == AppPermission.BACKGROUND_REFRESH) onAllow else onSettings) { Text(p.openSettings) }
            else -> {}
        }
    }
}

/** 当前是否 Android（权限页说明文字略有不同）。 */
expect val isAndroidPlatform: Boolean

