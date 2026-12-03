package com.stellarelite.designsystem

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
import com.stellarelite.core.update.AppBuildInfo
import com.stellarelite.core.update.ReleaseInfo
import com.stellarelite.core.update.UpdateChecker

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
    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text(strings.updateTitle(r.version)) },
        text = { Text(strings.updateBody(r.size)) },
        confirmButton = {
            TextButton(onClick = {
                runCatching { uriHandler.openUri(r.downloadUrl) }
                dismissed = true
            }) { Text(strings.updateNow) }
        },
        dismissButton = { TextButton(onClick = { dismissed = true }) { Text(strings.updateLater) } },
    )
}
