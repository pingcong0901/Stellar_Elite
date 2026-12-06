package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.transitpulse.core.data.PushRepository
import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.UserRole
import kotlinx.coroutines.flow.StateFlow
import org.koin.compose.koinInject

// =====================================================================
// 推送：本机令牌（Android = FCM，iOS = APNs）登记到 push_devices
// =====================================================================

/** 本平台的推送令牌；没有推送能力（桌面、未配置 Firebase）时一直为 null。 */
@Composable
expect fun rememberPushToken(): StateFlow<String?>

/** "android" / "ios"；桌面为 null（不登记）。 */
expect val pushPlatform: String?

/** iOS 调试版用 APNs 沙盒（"sandbox"），其余 "production"。 */
expect val pushEnvironment: String

/** 登录后挂在界面里：拿到令牌就登记（令牌或语言变化时重新登记）。 */
@Composable
fun PushRegistration(userId: String, role: UserRole, language: AppLanguage) {
    val platform = pushPlatform ?: return
    val repo: PushRepository = koinInject()
    val tokens = rememberPushToken()
    val token by tokens.collectAsState()
    LaunchedEffect(userId, token, language) {
        val t = token ?: return@LaunchedEffect
        val app = when (role) { UserRole.DRIVER -> "driver"; UserRole.ADMIN -> "admin"; UserRole.PASSENGER -> "passenger" }
        runCatching { repo.register(t, platform, app, pushEnvironment, language.code) }
    }
}
