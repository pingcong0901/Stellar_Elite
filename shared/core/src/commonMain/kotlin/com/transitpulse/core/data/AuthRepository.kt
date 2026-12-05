package com.transitpulse.core.data

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.CompanyApplication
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
        supabase.auth.signUpWith(Email) {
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
     * 运输公司自助入驻：注册账号的同时提交公司资料。数据库触发器会建一家“待审核”公司，
     * 并把该账号设为这家公司的管理员；平台审核通过后才能录单、派车。
     */
    suspend fun signUpCompany(
        email: String, password: String, fullName: String, phoneE164: String, language: AppLanguage,
        application: CompanyApplication,
        legalAccepted: Boolean = false,
    ) {
        require(application.isValid) { "请填写公司名称" }
        supabase.auth.signUpWith(Email) {
            this.email = email
            this.password = password
            data = buildJsonObject {
                put("full_name", fullName)
                put("phone", phoneE164)
                put("role", "company")
                // 不保存语言：界面默认跟随系统语言，用户可在设置里手动指定
                put("company_name_zh", application.nameZh.trim())
                put("company_name_en", application.nameEn.trim())
                put("company_short", application.shortCode.trim().uppercase())
                put("company_license_no", application.licenseNo.trim())
                put("company_reg_no", application.businessRegNo.trim())
                put("company_address", application.address.trim())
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
        supabase.auth.signUpWith(Email) {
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

    suspend fun signOut() = supabase.auth.signOut()

    suspend fun currentProfile(): Profile? {
        val uid = currentUserId ?: return null
        return supabase.from(Db.PROFILES)
            .select { filter { eq("id", uid) } }
            .decodeSingleOrNull<Profile>()
    }
}
