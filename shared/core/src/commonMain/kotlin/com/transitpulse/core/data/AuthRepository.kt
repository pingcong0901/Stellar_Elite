package com.transitpulse.core.data

import io.github.jan.supabase.postgrest.postgrest

import kotlinx.serialization.json.JsonNull

import kotlinx.serialization.json.JsonPrimitive

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.ThemePreference
import com.transitpulse.core.model.UserRole
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AuthRepository(private val supabase: SupabaseClient) {

    companion object {
        /** 官网（与下载站同一服务器）上的邮件落地页，须在 Supabase 的 Redirect URLs 白名单里。 */
        const val SITE_URL = "https://www.app.stellarelite-xingyuzhenlv.com"
        const val RESET_PASSWORD_URL = "$SITE_URL/reset-password"
        const val EMAIL_CONFIRM_URL = "$SITE_URL/email-confirm"
    }

    /** 是否已登录。 */
    val isSignedIn: Flow<Boolean> =
        supabase.auth.sessionStatus.map { it is SessionStatus.Authenticated }

    val currentUserId: String? get() = supabase.auth.currentUserOrNull()?.id

    suspend fun signIn(email: String, password: String) {
        supabase.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    /**
     * 注册。[role] 只能是 PASSENGER 或 DRIVER；数据库触发器会忽略任何 admin 请求。
     * 运输公司注册用 [signUpCompany]（成为待审核公司的管理员）。
     */
    suspend fun signUp(
        email: String, password: String, fullName: String, phoneE164: String, role: UserRole, language: AppLanguage,
        /** 司机注册时可填公司邀请码，直接加入该公司（无效则忽略，之后可在司机端再填）。 */
        companyCode: String? = null,
        /** 注册页已勾选“我已阅读并同意”：数据库按身份记录同意的文件与版本。 */
        legalAccepted: Boolean = false,
    ) {
        require(role != UserRole.ADMIN) { "不能自助注册管理员" }
        supabase.auth.signUpWith(Email, redirectUrl = EMAIL_CONFIRM_URL) {
            this.email = email
            this.password = password
            data = buildJsonObject {
                put("full_name", fullName)
                put("phone", phoneE164)
                put("role", role.name.lowercase())
                // 不保存语言：界面默认跟随系统语言，用户可在设置里手动指定
                companyCode?.takeIf { it.isNotBlank() }?.let { put("company_code", it.trim()) }
                if (legalAccepted) put("legal_accepted", true)
            }
        }
    }

    /**
     * 运输公司（老板）自助注册：只需昵称、邮箱、手机号与密码。数据库触发器会以昵称建一家“待审核”公司，
     * 老板之后在设置里填写企业资料、上传 K_BIS_INFO 并完成 KYC，平台审核通过后才能录单、派车。
     */
    suspend fun signUpCompany(
        email: String, password: String, nickname: String, phoneE164: String,
        legalAccepted: Boolean = false,
    ) {
        supabase.auth.signUpWith(Email, redirectUrl = EMAIL_CONFIRM_URL) {
            this.email = email
            this.password = password
            data = buildJsonObject {
                put("full_name", nickname)
                put("phone", phoneE164)
                put("role", "company")
                put("company_email", email)
                if (legalAccepted) put("legal_accepted", true)
            }
        }
    }

    /**
     * 管理者注册：凭企业老板生成的邀请码加入该公司的后台（一次性、7 天有效）。
     * 邀请码无效或过期时数据库会拒绝注册。
     */
    suspend fun signUpManager(
        email: String, password: String, fullName: String, phoneE164: String, inviteCode: String,
        legalAccepted: Boolean = false,
    ) {
        require(inviteCode.isNotBlank()) { "请填写邀请码" }
        supabase.auth.signUpWith(Email, redirectUrl = EMAIL_CONFIRM_URL) {
            this.email = email
            this.password = password
            data = buildJsonObject {
                put("full_name", fullName)
                put("phone", phoneE164)
                put("role", "manager")
                put("invite_code", inviteCode.trim().uppercase())
                if (legalAccepted) put("legal_accepted", true)
            }
        }
    }

    /** 保存语言 / 显示币种偏好（RLS 只允许改自己的资料）。 */
    suspend fun updatePreferences(language: AppLanguage? = null, currency: Currency? = null) {
        val uid = currentUserId ?: return
        if (language == null && currency == null) return
        supabase.from(Db.PROFILES).update({
            language?.let { set("preferred_language", it.code) }
            currency?.let { set("preferred_currency", it.dbValue()) }
        }) { filter { eq("id", uid) } }
    }

    /** 清除语言偏好：界面跟随系统语言。 */
    suspend fun clearLanguage() {
        val uid = currentUserId ?: return
        supabase.from(Db.PROFILES).update({ setToNull("preferred_language") }) { filter { eq("id", uid) } }
    }

    /** 主题：null = 跟随系统。 */
    suspend fun updateTheme(theme: ThemePreference?) {
        val uid = currentUserId ?: return
        supabase.from(Db.PROFILES).update({
            if (theme == null) setToNull("preferred_theme") else set("preferred_theme", theme.dbValue())
        }) { filter { eq("id", uid) } }
    }

    suspend fun clearDisplayCurrency() {
        val uid = currentUserId ?: return
        supabase.from(Db.PROFILES).update({ setToNull("preferred_currency") }) { filter { eq("id", uid) } }
    }

    /** 注册后是否还要到邮箱确认（开启邮箱确认时注册不会直接登录）。 */
    val awaitingEmailConfirmation: Boolean get() = supabase.auth.currentSessionOrNull() == null

    /** 发送重置密码邮件；邮件里的链接打开官网的重置页，在网页上设置新密码。 */
    suspend fun sendPasswordReset(email: String) {
        supabase.auth.resetPasswordForEmail(email.trim(), redirectUrl = RESET_PASSWORD_URL)
    }

    suspend fun signOut() = supabase.auth.signOut()

    /** 单设备登录：让其他设备的登录失效，并把本机登记为当前设备。 */
    suspend fun claimDevice(device: String) {
        runCatching { supabase.auth.signOut(io.github.jan.supabase.auth.SignOutScope.OTHERS) }
        supabase.postgrest.rpc("claim_device", buildJsonObject { put("p_device", device) })
    }

    /** 这台设备是否仍是当前登录设备（false = 已在其他设备登录）。 */
    suspend fun isActiveSession(): Boolean = supabase.postgrest.rpc("is_active_session").decodeAs()

    /** 同步开关与个人设置（传 null 的项不变）。 */
    suspend fun setSyncSettings(messages: Boolean?, data: Boolean?, settings: kotlinx.serialization.json.JsonObject?) {
        supabase.postgrest.rpc("set_sync_settings", buildJsonObject {
            put("p_messages", messages?.let(::JsonPrimitive) ?: JsonNull)
            put("p_data", data?.let(::JsonPrimitive) ?: JsonNull)
            put("p_settings", settings ?: JsonNull)
        })
    }

    suspend fun currentProfile(): Profile? {
        val uid = currentUserId ?: return null
        return supabase.from(Db.PROFILES)
            .select { filter { eq("id", uid) } }
            .decodeSingleOrNull<Profile>()
    }
}
