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
import kotlinx.coroutines.launch
import com.transitpulse.core.i18n.chat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    // 本机存储（聊天记录、附件、通知，只存在这台设备）
    remember {
        if (com.transitpulse.core.data.LocalStoreHolder.store == null) com.transitpulse.core.data.LocalStoreHolder.store =
            object : com.transitpulse.core.data.LocalStore {
                override fun read(name: String) = LocalBackupStore.read(name)
                override fun write(name: String, bytes: ByteArray) { LocalBackupStore.write(name, bytes) }
                override fun delete(name: String) = LocalBackupStore.delete(name)
            }
        0
    }
    val session: SessionController? = if (SupabaseConfig.Default.isConfigured) {
        val auth: AuthRepository = koinInject()
        val push: com.transitpulse.core.data.PushRepository = koinInject()
        remember(role) {
            SessionController(auth = auth, scope = scope, requiredRole = role, initialLanguage = systemLanguage,
                beforeSignOut = { push.unregisterCurrent() }, deviceName = { platformDeviceName() })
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
    // 手动选的主题也应用到 iOS 系统窗口（原生控件跟着变色）
    SyncNativeAppearance(when (state?.profile?.preferredTheme) {
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
        null -> null
    })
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
                        // 同步开关跟随账号；开了同步数据就套用服务器上的个人设置（要在聊天等子页面读取前完成）
                        remember(profile.id, profile.syncMessages, profile.syncData, profile.appSettings) { AppPrefs.applyProfile(profile); 0 }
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
              // 启动动画：盖住登录检查与首页数据加载，数据就绪后淡出
              if (session != null && state != null) LaunchSplash(checking = state.checking, signedIn = state.profile != null)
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

/** 设置（顶栏按钮用）：全屏打开设置页。 */
@Composable
fun SettingsDialog(session: SessionController, showCurrency: Boolean, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { SettingsScreen(session, showCurrency, onDismiss) }
        }
    }
}

/**
 * 设置子页面：语言、主题（原生分段控件：iOS UISegmentedControl）、参考币种。
 * 认证与协议在“我”页有单独入口，这里不重复。
 */
@Composable
fun SettingsScreen(session: SessionController, showCurrency: Boolean, onBack: () -> Unit) {
    val state by session.state.collectAsState()
    val t = strings
    val c = t.compliance
    val profile = state.profile
    Column(Modifier.fillMaxSize()) {
        PageHeader(t.settings, onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
            .widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsLabel(t.languageLabel, divider = false)
            val languages = listOf<AppLanguage?>(null) + AppLanguage.entries
            PlatformSegmented(languages.map { it?.nativeName() ?: c.followSystem }, languages.indexOf(profile?.preferredLanguage).coerceAtLeast(0),
                { session.setLanguage(languages[it]) })
            SettingsLabel(c.theme)
            val themes = listOf(null, ThemePreference.LIGHT, ThemePreference.DARK)
            PlatformSegmented(listOf(c.followSystem, c.themeLight, c.themeDark), themes.indexOf(profile?.preferredTheme).coerceAtLeast(0),
                { session.setTheme(themes[it]) })
            if (showCurrency) {
                SettingsLabel(t.displayCurrency)
                val currencies = listOf<Currency?>(null) + Currency.entries
                PlatformSegmented(currencies.map { it?.name ?: t.orderCurrencyOnly }, currencies.indexOf(profile?.preferredCurrency).coerceAtLeast(0),
                    { session.setDisplayCurrency(currencies[it]) })
                Text(t.displayCurrencyHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LocalPrefsSection(session)
        }
    }
}

/**
 * 文字大小（本机）；同步讯息 / 同步数据（账号设置，默认关闭，决定服务器保存期限）；
 * 聊天本机备份（像 WhatsApp，只存在这台设备）；单设备登录说明。
 */
@Composable
private fun LocalPrefsSection(session: SessionController) {
    val ch = strings.chat
    val profile = session.state.collectAsState().value.profile
    val repo: com.transitpulse.core.data.ChatRepository = org.koin.compose.koinInject()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val openFile = com.transitpulse.designsystem.chat.rememberAttachmentOpener()
    val me = repo.myId
    var last by remember(me) { mutableStateOf(me?.let { com.transitpulse.designsystem.chat.ChatBackup.lastBackupAt(it) }) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    SettingsLabel(ch.textSize)
    // 开启同步数据时，个人设置一并保存到服务器（换设备登录后自动恢复）
    fun pushSettings() { if (profile?.syncData == true) scope.launch { runCatching { session.setSync(settings = AppPrefs.settingsJson()) } } }
    var confirmSyncOff by remember { mutableStateOf(false) }
    var syncBusy by remember { mutableStateOf<String?>(null) }

    PlatformSegmented(listOf(ch.textSmall, ch.textMedium, ch.textLarge), AppPrefs.textSize.ordinal,
        { AppPrefs.updateTextSize(TextSizePref.entries[it]); pushSettings() })

    SettingsLabel(ch.syncSection)
    PrefSwitchRow(ch.syncMessages, ch.syncMessagesHint, profile?.syncMessages == true, enabled = syncBusy == null) { on ->
        if (on) scope.launch { runCatching { session.setSync(messages = true) }.onFailure { message = ch.backupFailed } }
        else confirmSyncOff = true
    }
    syncBusy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp)) }
    SettingsDivider(Modifier.padding(start = 4.dp))
    PrefSwitchRow(ch.syncData, ch.syncDataHint, profile?.syncData == true) { on ->
        scope.launch { runCatching { session.setSync(data = on, settings = if (on) AppPrefs.settingsJson() else null) } }
    }
    if (confirmSyncOff) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmSyncOff = false },
        title = { Text(ch.syncOffConfirmTitle) },
        text = { Text(ch.syncOffConfirm) },
        confirmButton = {
            TextButton(onClick = {
                confirmSyncOff = false
                syncBusy = ch.savingToDevice
                scope.launch {
                    // 先把服务器上的记录与附件存到本机，再关闭（之后服务器送达后删除）
                    val n = runCatching { repo.saveAllToDevice(attachments = true) { syncBusy = "${ch.savingToDevice} $it" } }
                    if (n.isSuccess) {
                        runCatching { session.setSync(messages = false) }
                        message = ch.savedToDevice(n.getOrDefault(0))
                    } else message = ch.backupFailed
                    syncBusy = null
                }
            }) { Text(ch.turnOffSync) }
        },
        dismissButton = { TextButton(onClick = { confirmSyncOff = false }) { Text(ch.cancel) } },
    )

    SettingsLabel(ch.chatBackup)
    PrefSwitchRow(ch.chatBackup, ch.chatBackupHint, AppPrefs.chatBackup) { AppPrefs.updateChatBackup(it); pushSettings() }
    if (AppPrefs.chatBackup) {
        SettingsDivider(Modifier.padding(start = 4.dp))
        Text(ch.autoBackup, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        PlatformSegmented(listOf(ch.backupDaily, ch.backupWeekly, ch.backupMonthly), AppPrefs.backupFrequency.ordinal,
            { AppPrefs.updateBackupFrequency(BackupFrequency.entries[it]); pushSettings() })
    }
    Text("${ch.lastBackup}：${last?.shortText() ?: ch.neverBackedUp}", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
    PrimaryButton(ch.backupNow, onClick = {
        busy = true; message = null
        scope.launch {
            runCatching { com.transitpulse.designsystem.chat.ChatBackup.run(repo, ch) }
                .onSuccess { message = ch.backupDone; last = me?.let { com.transitpulse.designsystem.chat.ChatBackup.lastBackupAt(it) } }
                .onFailure { message = ch.backupFailed }
            busy = false
        }
    }, modifier = Modifier.fillMaxWidth(), enabled = me != null && !busy, loading = busy)
    if (last != null && me != null) androidx.compose.material3.OutlinedButton(onClick = {
        com.transitpulse.designsystem.chat.ChatBackup.read(me)?.let {
            openFile(it, com.transitpulse.designsystem.chat.ChatBackup.fileName(me), "text/plain")
        }
    }, modifier = Modifier.fillMaxWidth()) { Text(ch.openBackup) }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp)) }

    SettingsLabel(ch.currentDevice)
    Text(listOfNotNull(profile?.activeDevice ?: platformDeviceName()).joinToString(), style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 4.dp))
    Text(ch.singleDeviceNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp))
}

@Composable
private fun PrefSwitchRow(title: String, hint: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 4.dp, end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PlatformSwitch(checked, onChange, enabled)
    }
}

/** 设置分组标题；除第一组外，上方用分隔线与前一组隔开。 */
@Composable
private fun SettingsLabel(text: String, divider: Boolean = true) {
    if (divider) SettingsDivider(Modifier.padding(top = 12.dp))
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = if (divider) 4.dp else 12.dp, start = 4.dp))
}

@Composable
private fun SettingsDivider(modifier: Modifier = Modifier) =
    androidx.compose.material3.HorizontalDivider(modifier, thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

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
