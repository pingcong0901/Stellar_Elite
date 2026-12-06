package com.transitpulse.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.isSystemInDarkTheme
import com.transitpulse.core.model.LegalLanguage
import com.transitpulse.core.model.ThemePreference
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.i18n.verification
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.intl.Locale
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.i18n.stringsFor
import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.ExchangeRates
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
import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.SupabaseConfig
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.update.AppBuildInfo
import org.koin.compose.koinInject

/**
 * 三端统一的应用外壳：主题 → Supabase 配置检查 → 登录 → 角色校验 → 业务内容。
 * 同时按用户偏好提供界面语言（[LocalStrings]）与金额换算设置（[LocalMoneyDisplay]）。
 * 各端只需要提供 [content]；标题与副标题按语言取，所以传函数。
 */
@Composable
fun TransitPulseAppShell(
    role: UserRole,
    /** 后台端的注册入口是“运输公司入驻注册”。 */
    allowSignUp: Boolean = true,
    /** 传入则启动时检查新版本（Android / 后台桌面版）；iOS 与开发预览传 null。 */
    buildInfo: AppBuildInfo? = null,
    content: @Composable (profile: Profile, session: SessionController) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val systemTag = Locale.current.language
    val systemLanguage = remember { AppLanguage.fromSystem(systemTag) }
    val session: SessionController? = if (SupabaseConfig.Default.isConfigured) {
        val auth: AuthRepository = koinInject()
        val push: com.transitpulse.core.data.PushRepository = koinInject()
        remember(role) {
            SessionController(auth = auth, scope = scope, requiredRole = role, initialLanguage = systemLanguage,
                beforeSignOut = { push.unregisterCurrent() })
        }
    } else null
    val state = session?.state?.collectAsState()?.value
    val t = stringsFor(state?.language ?: systemLanguage)

    // 主题：默认跟随系统；登录后按用户在设置里的选择
    val darkTheme = when (state?.profile?.preferredTheme) {
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
        null -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(LocalStrings provides t, LocalLegalLanguage provides LegalLanguage.resolve(systemTag, t.language)) {
        TransitPulseTheme(darkTheme = darkTheme) {
            // 全面屏：底色铺满屏幕，内容避开状态栏 / 刘海；底部安全区由底部五页框架或这里处理
            val tabBars = remember { mutableIntStateOf(0) }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
              Box(
                  Modifier.fillMaxSize()
                      .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                      .then(if (tabBars.intValue == 0) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier),
              ) {
              CompositionLocalProvider(LocalTabBarCount provides tabBars) {
                UpdatePrompt(buildInfo)
                if (session == null || state == null) {
                    MessageScreen(t.notConfiguredTitle, t.notConfiguredMessage)
                    return@CompositionLocalProvider
                }
                val profile = state.profile
                when {
                    state.checking -> LoadingScreen()
                    profile == null -> AuthScreen(
                        allowSignUp = allowSignUp,
                        loading = state.loading,
                        error = state.error,
                        onSignIn = session::signIn,
                        onSignUp = session::signUp,
                        onSignUpCompany = if (role == UserRole.ADMIN) session::signUpCompany else null,
                        onSignUpManager = if (role == UserRole.ADMIN) session::signUpManager else null,
                        onForgotPassword = session::sendPasswordReset,
                        notice = state.notice,
                    )
                    else -> {
                        val reference: ReferenceRepository = koinInject()
                        var rates by remember { mutableStateOf(ExchangeRates.Empty) }
                        LaunchedEffect(profile.id) { runCatching { reference.exchangeRates() }.onSuccess { rates = it } }
                        CompositionLocalProvider(LocalMoneyDisplay provides MoneyDisplay(profile.preferredCurrency, rates)) {
                            LegalGate(profile, onSignOut = session::signOut) {
                                // 登录后登记本机推送令牌（用户允许通知时）
                                PushRegistration(profile.id, role, state.language)
                                content(profile, session)
                            }
                        }
                    }
                }
              }
              }
            }
        }
    }
}

/** 顶栏上的“设置”按钮：语言、参考币种。 */
@Composable
fun SettingsButton(session: SessionController, showCurrency: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text(strings.settings) }
    if (open) SettingsDialog(session, showCurrency) { open = false }
}

@Composable
fun SettingsDialog(session: SessionController, showCurrency: Boolean, onDismiss: () -> Unit) {
    val state by session.state.collectAsState()
    val t = strings
    var legalOpen by remember { mutableStateOf(false) }
    var verifyOpen by remember { mutableStateOf<VerificationEntry?>(null) }
    if (legalOpen) {
        LegalCenterDialog(state.profile) { legalOpen = false }
        return
    }
    val me = state.profile
    when (verifyOpen) {
        null -> Unit
        else -> if (me != null) {
            VerificationEntryDialog(verifyOpen!!, me) { verifyOpen = null }
            return
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.settings) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val c = t.compliance
                val profile = state.profile
                Text(t.languageLabel, style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = profile?.preferredLanguage == null, onClick = { session.setLanguage(null) }, label = { Text(c.followSystem) })
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(selected = profile?.preferredLanguage == lang, onClick = { session.setLanguage(lang) }, label = { Text(lang.nativeName()) })
                    }
                }
                Text(c.theme, style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = profile?.preferredTheme == null, onClick = { session.setTheme(null) }, label = { Text(c.followSystem) })
                    FilterChip(selected = profile?.preferredTheme == ThemePreference.LIGHT, onClick = { session.setTheme(ThemePreference.LIGHT) }, label = { Text(c.themeLight) })
                    FilterChip(selected = profile?.preferredTheme == ThemePreference.DARK, onClick = { session.setTheme(ThemePreference.DARK) }, label = { Text(c.themeDark) })
                }
                if (showCurrency) {
                    Text(t.displayCurrency, style = MaterialTheme.typography.titleSmall)
                    val current = state.profile?.preferredCurrency
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = current == null, onClick = { session.setDisplayCurrency(null) }, label = { Text(t.orderCurrencyOnly) })
                        Currency.entries.forEach { c ->
                            FilterChip(selected = current == c, onClick = { session.setDisplayCurrency(c) }, label = { Text(c.name) })
                        }
                    }
                    Text(t.displayCurrencyHint, style = MaterialTheme.typography.bodySmall)
                }
                if (me != null) {
                    val entries = VerificationEntry.forProfile(me)
                    if (entries.isNotEmpty()) {
                        Text(t.verification.sectionTitle, style = MaterialTheme.typography.titleSmall)
                        entries.forEach { e -> OutlinedButton(onClick = { verifyOpen = e }, modifier = Modifier.fillMaxWidth()) { Text(e.label(t.verification)) } }
                    }
                }
                OutlinedButton(onClick = { legalOpen = true }) { Text(t.compliance.legalCenter) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

/** 设置里的认证入口：老板四个，管理者与司机只有 KYC。 */
enum class VerificationEntry {
    COMPANY_PROFILE, KYC, VEHICLE, MEMBER_KYC;

    fun label(v: com.transitpulse.core.i18n.VerificationStrings) = when (this) {
        COMPANY_PROFILE -> v.companyProfile
        KYC -> v.kyc
        VEHICLE -> v.vehicleVerification
        MEMBER_KYC -> v.memberKyc
    }

    companion object {
        fun forProfile(p: Profile): List<VerificationEntry> = when {
            p.role == UserRole.DRIVER -> listOf(KYC)
            p.role == UserRole.ADMIN && p.companyId == null -> emptyList()   // 平台管理员在“企业”页复审
            p.role == UserRole.ADMIN && p.isCompanyOwner -> listOf(COMPANY_PROFILE, KYC, VEHICLE, MEMBER_KYC)
            p.role == UserRole.ADMIN -> listOf(KYC)
            else -> emptyList()
        }
    }
}

@Composable
fun VerificationEntryDialog(entry: VerificationEntry, profile: Profile, onDismiss: () -> Unit) {
    val companyId = profile.companyId
    when (entry) {
        VerificationEntry.KYC -> KycDialog(profile, onDismiss)
        VerificationEntry.COMPANY_PROFILE -> if (companyId != null) CompanyProfileDialog(companyId, onDismiss)
        VerificationEntry.VEHICLE -> if (companyId != null) VehicleVerificationDialog(companyId, onDismiss)
        VerificationEntry.MEMBER_KYC -> MemberKycDialog(onDismiss)
    }
}

/** 认证横幅 + 点击后直接打开对应入口（老板未完成企业资料时先开企业资料）。 */
@Composable
fun VerificationNotice(profile: Profile, refreshKey: Any? = null) {
    var open by remember { mutableStateOf<VerificationEntry?>(null) }
    VerificationBanner(profile, refreshKey) {
        open = VerificationEntry.forProfile(profile).firstOrNull()
    }
    open?.let { VerificationEntryDialog(it, profile) { open = null } }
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
