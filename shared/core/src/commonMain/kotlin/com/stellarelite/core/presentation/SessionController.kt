package com.stellarelite.core.presentation

import com.stellarelite.core.data.AuthRepository
import com.stellarelite.core.model.Profile
import com.stellarelite.core.model.UserRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SessionState(
    val checking: Boolean = true,
    val loading: Boolean = false,
    val profile: Profile? = null,
    val error: String? = null,
)

/**
 * 三端共用的登录态管理。[requiredRole] 表示本端只允许哪种角色登录，
 * 例如司机端用乘客账号登录会被拒绝并自动登出。
 */
class SessionController(
    private val auth: AuthRepository,
    private val scope: CoroutineScope,
    private val requiredRole: UserRole,
) {
    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        scope.launch {
            auth.isSignedIn.collect { signedIn ->
                if (signedIn) loadProfile() else _state.update { SessionState(checking = false) }
            }
        }
    }

    fun signIn(email: String, password: String) = run { auth.signIn(email, password) }

    fun signUp(email: String, password: String, fullName: String) =
        run { auth.signUp(email, password, fullName, requiredRole) }

    fun signOut() = run { auth.signOut() }

    private suspend fun loadProfile() {
        val profile = runCatching { auth.currentProfile() }.getOrNull()
        when {
            profile == null -> _state.update { it.copy(checking = false, loading = false, profile = null) }
            profile.role != requiredRole -> {
                auth.signOut()
                _state.update { SessionState(checking = false, error = "该账号不能登录本端（角色：${profile.role.name.lowercase()}）") }
            }
            else -> _state.update { it.copy(checking = false, loading = false, profile = profile, error = null) }
        }
    }

    private fun run(block: suspend () -> Unit) {
        scope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { block() }
                .onSuccess { _state.update { it.copy(loading = false) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.toUserMessage()) } }
        }
    }
}

/** 把底层异常转成可展示给用户的中文提示。数据库函数里 raise 的中文信息会原样透出。 */
fun Throwable.toUserMessage(): String {
    val msg = message.orEmpty()
    return when {
        "Invalid login credentials" in msg -> "邮箱或密码错误"
        "User already registered" in msg -> "该邮箱已注册"
        "Email not confirmed" in msg -> "请先到邮箱完成验证"
        msg.isBlank() -> "操作失败，请稍后重试"
        else -> msg.lineSequence().first().take(120)
    }
}
