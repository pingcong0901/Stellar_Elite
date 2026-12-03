package com.stellarelite.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stellarelite.core.data.AuthRepository
import com.stellarelite.core.data.SupabaseConfig
import com.stellarelite.core.model.Profile
import com.stellarelite.core.model.UserRole
import com.stellarelite.core.presentation.SessionController
import com.stellarelite.core.update.AppBuildInfo
import org.koin.compose.koinInject

/**
 * 三端统一的应用外壳：主题 → Supabase 配置检查 → 登录 → 角色校验 → 业务内容。
 * 各端只需要提供 [content]。
 */
@Composable
fun StellarAppShell(
    role: UserRole,
    appTitle: String,
    appSubtitle: String,
    allowSignUp: Boolean = role != UserRole.ADMIN,
    /** 传入则启动时检查新版本（Android / 后台桌面版）；iOS 与开发预览传 null。 */
    buildInfo: AppBuildInfo? = null,
    content: @Composable (profile: Profile, session: SessionController) -> Unit,
) {
    StellarTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            UpdatePrompt(buildInfo)
            if (!SupabaseConfig.Default.isConfigured) {
                MessageScreen("尚未配置 Supabase", "请复制 local.properties.example 为 local.properties，填写 supabase.url 与 supabase.anonKey 后重新构建。")
                return@Surface
            }
            val scope = rememberCoroutineScope()
            val auth: AuthRepository = koinInject()
            val session = remember(role) { SessionController(auth = auth, scope = scope, requiredRole = role) }
            val state by session.state.collectAsState()
            val profile = state.profile
            when {
                state.checking -> LoadingScreen()
                profile == null -> AuthScreen(
                    title = appTitle,
                    subtitle = appSubtitle,
                    allowSignUp = allowSignUp,
                    loading = state.loading,
                    error = state.error,
                    onSignIn = session::signIn,
                    onSignUp = session::signUp,
                )
                else -> content(profile, session)
            }
        }
    }
}

@Composable
fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun MessageScreen(title: String, message: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
