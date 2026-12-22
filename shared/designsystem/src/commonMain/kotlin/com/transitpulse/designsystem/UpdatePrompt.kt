package com.transitpulse.designsystem

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import com.transitpulse.core.update.AppBuildInfo
import com.transitpulse.core.update.ReleaseInfo
import com.transitpulse.core.update.UpdateChecker

/**
 * 启动时检查下载站是否有新版本，有则弹窗。点“立即更新”用浏览器下载新安装包：
 * Android 上因签名与包名一致，安装时会直接覆盖旧版本，数据和登录状态都会保留。
 */
@Composable
fun UpdatePrompt(app: AppBuildInfo?) {
    if (app == null) return
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(app) { release = UpdateChecker().findUpdate(app) }

    val r = release ?: return
    if (dismissed) return
    PlatformAlert(strings.updateTitle(r.version), strings.updateBody(r.size), listOf(
        AlertAction(strings.updateLater, AlertAction.Style.CANCEL),
        AlertAction(strings.updateNow) { runCatching { uriHandler.openUri(r.downloadUrl) } },
    )) { dismissed = true }
}
