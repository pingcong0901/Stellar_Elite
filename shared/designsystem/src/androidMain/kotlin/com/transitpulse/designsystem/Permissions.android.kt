package com.transitpulse.designsystem

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** 进程启动时由系统创建，记下 Application Context（与 Firebase 等库的做法相同），供 [LocalFlags] 等不在界面里的代码使用。 */
class AppContextProvider : ContentProvider() {
    override fun onCreate(): Boolean { context?.applicationContext?.let { AppContext.value = it }; return true }
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

object AppContext {
    lateinit var value: Context
}

actual object LocalFlags {
    private val prefs by lazy { AppContext.value.getSharedPreferences("transitpulse_flags", Context.MODE_PRIVATE) }
    actual fun get(key: String): Boolean = prefs.getBoolean(key, false)
    actual fun set(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    actual fun getString(key: String): String? = prefs.getString(key, null)
    actual fun setString(key: String, value: String?) { prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply() }
}

actual val isAndroidPlatform: Boolean = true

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private class AndroidPermissionCenter(
    private val context: Context,
    private val launch: (Array<String>, (Map<String, Boolean>) -> Unit) -> Unit,
) : PermissionCenter {
    private fun asked(p: AppPermission) = LocalFlags.get("perm_asked_${p.name}")
    private fun markAsked(p: AppPermission) = LocalFlags.set("perm_asked_${p.name}", true)
    private fun orNotAsked(p: AppPermission) = if (asked(p)) PermissionStatus.DENIED else PermissionStatus.NOT_ASKED

    private val photoPermissions: Array<String> get() = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun runtimePermissions(p: AppPermission): Array<String> = when (p) {
        AppPermission.LOCATION -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        AppPermission.LOCATION_ALWAYS -> if (Build.VERSION.SDK_INT >= 29) arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            else runtimePermissions(AppPermission.LOCATION)
        AppPermission.PHOTOS -> photoPermissions
        AppPermission.MICROPHONE -> arrayOf(Manifest.permission.RECORD_AUDIO)
        AppPermission.CAMERA -> arrayOf(Manifest.permission.CAMERA)
        AppPermission.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()
        AppPermission.FILES, AppPermission.BACKGROUND_REFRESH -> emptyArray()
    }

    override fun status(permission: AppPermission): PermissionStatus = when (permission) {
        AppPermission.LOCATION -> when {
            context.has(Manifest.permission.ACCESS_FINE_LOCATION) -> PermissionStatus.GRANTED
            context.has(Manifest.permission.ACCESS_COARSE_LOCATION) -> PermissionStatus.LIMITED
            else -> orNotAsked(permission)
        }
        AppPermission.LOCATION_ALWAYS -> when {
            Build.VERSION.SDK_INT < 29 -> if (status(AppPermission.LOCATION).ok) PermissionStatus.GRANTED else orNotAsked(permission)
            context.has(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> PermissionStatus.GRANTED
            else -> orNotAsked(permission)
        }
        AppPermission.PHOTOS -> when {
            Build.VERSION.SDK_INT >= 33 && context.has(Manifest.permission.READ_MEDIA_IMAGES) -> PermissionStatus.GRANTED
            Build.VERSION.SDK_INT >= 34 && context.has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> PermissionStatus.LIMITED
            Build.VERSION.SDK_INT < 33 && context.has(Manifest.permission.READ_EXTERNAL_STORAGE) -> PermissionStatus.GRANTED
            else -> orNotAsked(permission)
        }
        AppPermission.FILES -> PermissionStatus.NOT_REQUIRED
        AppPermission.MICROPHONE -> if (context.has(Manifest.permission.RECORD_AUDIO)) PermissionStatus.GRANTED else orNotAsked(permission)
        AppPermission.CAMERA -> if (context.has(Manifest.permission.CAMERA)) PermissionStatus.GRANTED else orNotAsked(permission)
        AppPermission.NOTIFICATIONS -> {
            val enabled = (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
            when {
                enabled -> PermissionStatus.GRANTED
                Build.VERSION.SDK_INT >= 33 -> orNotAsked(permission)
                else -> PermissionStatus.DENIED
            }
        }
        AppPermission.BACKGROUND_REFRESH -> {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (pm.isIgnoringBatteryOptimizations(context.packageName)) PermissionStatus.GRANTED else PermissionStatus.NOT_ASKED
        }
    }

    override fun request(permission: AppPermission, done: (PermissionStatus) -> Unit) {
        val current = status(permission)
        if (current == PermissionStatus.GRANTED || current == PermissionStatus.NOT_REQUIRED) { done(current); return }
        // “后台刷新”在 Android 上是“电池不受限制”：只能在应用详情页里改
        if (permission == AppPermission.BACKGROUND_REFRESH) { openSettings(); done(current); return }
        // 始终允许位置要先有“使用期间”的位置权限
        if (permission == AppPermission.LOCATION_ALWAYS && !status(AppPermission.LOCATION).ok) {
            request(AppPermission.LOCATION) { s -> if (s.ok) request(AppPermission.LOCATION_ALWAYS, done) else done(status(permission)) }
            return
        }
        val needed = runtimePermissions(permission)
        if (needed.isEmpty()) { openSettings(); done(current); return }
        // 已拒绝且系统不再弹窗：去系统设置
        val activity = context.findActivity()
        val blocked = asked(permission) && activity != null && needed.none { activity.shouldShowRequestPermissionRationale(it) }
        if (blocked) { openSettings(); done(current); return }
        markAsked(permission)
        launch(needed) { done(status(permission)) }
    }

    override fun openSettings() {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
actual fun rememberPermissionCenter(): PermissionCenter {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((Map<String, Boolean>) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val cb = pending; pending = null; cb?.invoke(result)
    }
    return remember(context) {
        AndroidPermissionCenter(context) { perms, cb -> pending = cb; launcher.launch(perms) }
    }
}
