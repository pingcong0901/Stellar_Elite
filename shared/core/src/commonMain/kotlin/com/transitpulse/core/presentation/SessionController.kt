package com.transitpulse.core.presentation

import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.i18n.ZhStrings
import com.transitpulse.core.i18n.stringsFor
import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.ThemePreference
import com.transitpulse.core.model.UserRole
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
    /** 成功提示（如“重置邮件已发送”“请到邮箱确认”）。 */
    val notice: String? = null,
    /** 当前界面语言：已登录用资料里的偏好，否则用系统语言 / 登录页上的选择。 */
    val language: AppLanguage = AppLanguage.ZH,
) {
    val strings: Strings get() = stringsFor(language)
}

/**
 * 三端共用的登录态管理。[requiredRole] 表示本端只允许哪种角色登录，
 * 例如司机端用乘客账号登录会被拒绝并自动登出。
 */
class SessionController(
    private val auth: AuthRepository,
    private val scope: CoroutineScope,
    private val requiredRole: UserRole,
    initialLanguage: AppLanguage = AppLanguage.ZH,
    /** 退出登录前执行（例如注销本机推送令牌）；失败不影响退出。 */
    private val beforeSignOut: suspend () -> Unit = {},
    /** 本机设备名（单设备登录时记录，如“Pixel 8”）。 */
    private val deviceName: () -> String = { "" },
) {
    /** 刚在这台设备登录（登录 / 注册成功后登记为当前设备，其他设备被踢出）。 */
    private var claimOnLoad = false
    private var watchJob: kotlinx.coroutines.Job? = null

    /** 系统语言：没有手动指定语言时使用。 */
    private val systemLanguage = initialLanguage
    private val _state = MutableStateFlow(SessionState(language = initialLanguage))
    val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        scope.launch {
            auth.isSignedIn.collect { signedIn ->
                if (signedIn) loadProfile() else _state.update { SessionState(checking = false, language = systemLanguage) }
            }
        }
    }

    fun signIn(email: String, password: String) = run { claimOnLoad = true; auth.signIn(email, password) }

    fun signUp(email: String, password: String, fullName: String, phoneE164: String) =
        run { claimOnLoad = true; auth.signUp(email, password, fullName, phoneE164, requiredRole, _state.value.language, legalAccepted = true); afterSignUp() }

    /** 后台端：企业老板注册（企业资料与 KYC 之后在设置里填写）。 */
    fun signUpCompany(email: String, password: String, nickname: String, phoneE164: String) =
        run { claimOnLoad = true; auth.signUpCompany(email, password, nickname, phoneE164, legalAccepted = true); afterSignUp() }

    /** 后台端：管理者凭老板的邀请码注册。 */
    fun signUpManager(email: String, password: String, fullName: String, phoneE164: String, inviteCode: String) =
        run { claimOnLoad = true; auth.signUpManager(email, password, fullName, phoneE164, inviteCode, legalAccepted = true); afterSignUp() }

    /** 忘记密码：发送重置邮件。 */
    fun sendPasswordReset(email: String) = run {
        auth.sendPasswordReset(email)
        _state.update { it.copy(notice = it.strings.workspace.resetLinkSent) }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    private fun afterSignUp() {
        if (auth.awaitingEmailConfirmation) _state.update { it.copy(notice = it.strings.workspace.confirmEmailSent) }
    }

    /** 切换语言：null = 跟随系统。立即生效，已登录时同步保存到资料。 */
    fun setLanguage(language: AppLanguage?) {
        _state.update { it.copy(language = language ?: systemLanguage, profile = it.profile?.copy(preferredLanguage = language)) }
        if (_state.value.profile != null) scope.launch {
            runCatching { if (language != null) auth.updatePreferences(language = language) else auth.clearLanguage() }
        }
    }

    /** 主题：null = 跟随系统。 */
    fun setTheme(theme: ThemePreference?) {
        val profile = _state.value.profile ?: return
        _state.update { it.copy(profile = profile.copy(preferredTheme = theme)) }
        scope.launch { runCatching { auth.updateTheme(theme) } }
    }

    /** 设置参考币种（订单金额旁显示换算）；传 null 表示不换算。 */
    fun setDisplayCurrency(currency: Currency?) {
        val profile = _state.value.profile ?: return
        _state.update { it.copy(profile = profile.copy(preferredCurrency = currency)) }
        scope.launch {
            runCatching {
                if (currency != null) auth.updatePreferences(currency = currency) else auth.clearDisplayCurrency()
            }
        }
    }

    fun signOut() = run { runCatching { beforeSignOut() }; auth.signOut() }

    /** 同步讯息 / 同步数据开关与个人设置（同步数据开启时保存到服务器）。传 null 的项不变。 */
    suspend fun setSync(messages: Boolean? = null, data: Boolean? = null, settings: kotlinx.serialization.json.JsonObject? = null) {
        val profile = _state.value.profile ?: return
        auth.setSyncSettings(messages, data, settings)
        val dataOn = data ?: profile.syncData
        _state.update {
            it.copy(profile = it.profile?.copy(syncMessages = messages ?: profile.syncMessages, syncData = dataOn,
                appSettings = if (dataOn) settings ?: profile.appSettings else null))
        }
    }

    /** 账号已在其他设备登录：本机退出并提示。 */
    private suspend fun kickedOut() {
        watchJob?.cancel()
        runCatching { auth.signOut() }
        _state.update { SessionState(checking = false, language = it.language, error = com.transitpulse.core.i18n.ChatStrings.of(it.language).signedInElsewhere) }
    }

    /** 每分钟确认这台设备仍是当前登录设备。 */
    private fun watchSession() {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                if (_state.value.profile == null) break
                if (runCatching { auth.isActiveSession() }.getOrDefault(true) == false) { kickedOut(); break }
            }
        }
    }

    /** 个人资料改动后重新读取（昵称、头像等）。 */
    fun refreshProfile() { scope.launch { loadProfile() } }

    private suspend fun loadProfile() {
        val profile = runCatching { auth.currentProfile() }.getOrNull()
        when {
            profile == null -> _state.update { it.copy(checking = false, loading = false, profile = null) }
            profile.role != requiredRole -> {
                auth.signOut()
                _state.update { SessionState(checking = false, language = systemLanguage, error = it.strings.wrongRole(profile.role)) }
            }
            else -> {
                // 单设备登录：刚登录（或旧版本升级后尚未登记）→ 登记为当前设备；否则确认没有在其他设备登录
                if (claimOnLoad || profile.activeSessionId == null) {
                    claimOnLoad = false
                    runCatching { auth.claimDevice(deviceName()) }
                } else if (runCatching { auth.isActiveSession() }.getOrDefault(true) == false) {
                    kickedOut()
                    return
                }
                _state.update {
                    it.copy(checking = false, loading = false, profile = profile, error = null, language = profile.preferredLanguage ?: systemLanguage)
                }
                watchSession()
            }
        }
    }

    private fun run(block: suspend () -> Unit) {
        scope.launch {
            _state.update { it.copy(loading = true, error = null, notice = null) }
            runCatching { block() }
                .onSuccess { _state.update { it.copy(loading = false) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.toUserMessage(it.strings)) } }
        }
    }
}

/** 把底层异常转成可展示给用户的提示。数据库函数里 raise 的中文信息在英文界面下会被翻译。 */
/** 配额错误里的上限数字（“…上限（10）…”）。 */
private fun quotaNumber(msg: String) = Regex("[（(](\\d+)[）)]").find(msg)?.groupValues?.get(1)?.toIntOrNull() ?: 0

fun Throwable.toUserMessage(strings: Strings = ZhStrings): String {
    val msg = message.orEmpty()
    return when {
        "Invalid login credentials" in msg -> strings.invalidCredentials
        "User already registered" in msg -> strings.alreadyRegistered
        "Email not confirmed" in msg -> strings.emailNotConfirmed
        // 注册触发器拒绝（邀请码无效 / 过期、公司资料不完整）时 Supabase Auth 只返回这句
        "Database error saving new user" in msg -> strings.compliance.signUpRejected
        "quota_vehicles" in msg -> strings.workspace.quotaFull(strings.workspace.vehicles, quotaNumber(msg))
        "quota_drivers" in msg -> strings.workspace.quotaFull(strings.workspace.drivers, quotaNumber(msg))
        "quota_managers" in msg -> strings.workspace.quotaFull(strings.workspace.managers, quotaNumber(msg))
        "feature_maintenance" in msg -> strings.workspace.lockedFeature(com.transitpulse.core.model.Feature.MAINTENANCE)
        "feature_driver_schedule" in msg -> strings.workspace.lockedFeature(com.transitpulse.core.model.Feature.DRIVER_SCHEDULE)
        "feature_finance_ledger" in msg -> strings.workspace.lockedFeature(com.transitpulse.core.model.Feature.FINANCE_LEDGER)
        "shift_overlap" in msg -> strings.workspace.shiftOverlapLocal
        "user_code_invalid" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).userCodeInvalid
        "user_code_reserved" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).userCodeReserved
        "user_code_taken" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).userCodeTaken
        "user_code_too_soon" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).userCodeTooSoon
        "nickname_invalid" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).nicknameInvalid
        "wechat_invalid" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).wechatInvalid
        "phone_invalid" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).phoneInvalid
        "avatar_invalid" in msg || "avatar_too_large" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).avatarFailed
        "lookup_rate_limited" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).lookupLimited
        "lookup_query_too_short" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).lookupTooShort
        "support_call_unsupported" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).supportCallUnsupported
        "group_call_unsupported" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).groupCallUnsupported
        "chat_not_allowed" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).chatNotAllowed
        "chat_messages" in msg && "row-level security" in msg -> com.transitpulse.core.i18n.ChatStrings.of(strings.language).chatBlocked
        "privacy_request_open" in msg -> com.transitpulse.core.i18n.PrivacyStrings.of(strings.language).requestOpen
        "owner_has_active_company" in msg -> com.transitpulse.core.i18n.PrivacyStrings.of(strings.language).ownerActive
        "privacy_reason_required" in msg -> com.transitpulse.core.i18n.PrivacyStrings.of(strings.language).reasonRequired
        "no_permission" in msg -> com.transitpulse.core.i18n.AdvancedStrings.of(strings.language).noPermission
        "branch_scope" in msg -> com.transitpulse.core.i18n.AdvancedStrings.of(strings.language).branchScopeError
        Regex("feature_([a-z_]+)").find(msg) != null ->
            com.transitpulse.core.model.Feature.fromDb(Regex("feature_([a-z_]+)").find(msg)!!.groupValues[1])
                ?.let { strings.workspace.lockedFeature(it) } ?: strings.serverMessage(msg.lineSequence().first().take(120))
        msg.isBlank() -> strings.genericError
        else -> strings.serverMessage(msg.lineSequence().first().take(120))
    }
}
