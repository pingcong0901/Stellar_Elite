package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.prefs.Preferences

// 桌面版：没有运行时权限（摄像头 / 麦克风由操作系统在首次使用时询问）。

private object DesktopPermissionCenter : PermissionCenter {
    override fun status(permission: AppPermission) = PermissionStatus.NOT_REQUIRED
    override fun request(permission: AppPermission, done: (PermissionStatus) -> Unit) = done(PermissionStatus.NOT_REQUIRED)
    override fun openSettings() {}
}

@Composable
actual fun rememberPermissionCenter(): PermissionCenter = remember { DesktopPermissionCenter }

actual object LocalFlags {
    private val prefs = Preferences.userRoot().node("com/transitpulse")
    actual fun get(key: String): Boolean = prefs.getBoolean(key, false)
    actual fun set(key: String, value: Boolean) { prefs.putBoolean(key, value); runCatching { prefs.flush() } }
    actual fun getString(key: String): String? = prefs.get(key, null)
    actual fun setString(key: String, value: String?) { if (value == null) prefs.remove(key) else prefs.put(key, value); runCatching { prefs.flush() } }
}

actual val isAndroidPlatform: Boolean = false
