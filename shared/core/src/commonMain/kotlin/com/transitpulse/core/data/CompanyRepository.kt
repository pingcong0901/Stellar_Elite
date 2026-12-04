package com.transitpulse.core.data

import com.transitpulse.core.model.Company
import com.transitpulse.core.model.CompanyAdmin
import com.transitpulse.core.model.FareRule
import com.transitpulse.core.model.PublicCompany
import com.transitpulse.core.model.UserRole
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import io.github.jan.supabase.postgrest.query.Order as SortOrder

/**
 * 运营公司（多公司 SaaS）。权限全部由数据库保证：
 * 乘客只能通过 public_companies() 看公开信息；公司管理员只能读到自己的公司；
 * 新建公司、续费、暂停、指定管理员只有平台管理员能做。
 */
class CompanyRepository(private val supabase: SupabaseClient) {

    // ---------- 乘客 ----------

    /** 全部公司的公开信息（含是否可接单、开通城市）。 */
    suspend fun publicCompanies(): List<PublicCompany> =
        supabase.postgrest.rpc(Db.RPC_PUBLIC_COMPANIES).decodeList()

    /** 某公司在各城市各车型的价格（所有登录用户可读）。 */
    suspend fun fareRules(companyId: String): List<FareRule> =
        supabase.from(Db.FARE_RULES).select { filter { eq("company_id", companyId) } }.decodeList()

    // ---------- 司机 ----------

    /** 用邀请码加入公司；换公司后需新公司重新审核。返回公司 id。 */
    suspend fun joinCompany(joinCode: String): String =
        supabase.postgrest.rpc(Db.RPC_JOIN_COMPANY, JoinParams(joinCode.trim())).decodeAs()

    // ---------- 后台（RLS：平台管理员看全部，公司管理员只看自己的） ----------

    suspend fun visibleCompanies(): List<Company> =
        supabase.from(Db.COMPANIES).select { order("name_en", SortOrder.ASCENDING) }.decodeList()

    /** 公司管理员保存本公司价格；平台管理员可改任意公司。 */
    suspend fun saveFareRule(rule: FareRule) {
        supabase.from(Db.FARE_RULES).upsert(rule)
    }

    suspend fun deleteFareRule(rule: FareRule) {
        supabase.from(Db.FARE_RULES).delete {
            filter {
                eq("company_id", rule.companyId)
                eq("city_code", rule.cityCode)
                eq("vehicle_class", rule.vehicleClass.dbValue())
            }
        }
    }

    // ---------- 平台管理员 ----------

    suspend fun createCompany(input: NewCompany): Company =
        supabase.from(Db.COMPANIES).insert(input) { select() }.decodeSingle()

    suspend fun updateCompanyInfo(id: String, info: CompanyInfoUpdate) {
        supabase.from(Db.COMPANIES).update(info) { filter { eq("id", id) } }
    }

    /** 删除公司（其订单、车辆、价格一并删除；公司管理员降为普通账号）。仅平台管理员。 */
    suspend fun deleteCompany(id: String) {
        supabase.from(Db.COMPANIES).delete { filter { eq("id", id) } }
    }

    suspend fun setSuspended(id: String, suspended: Boolean) {
        supabase.from(Db.COMPANIES).update({ set("suspended", suspended) }) { filter { eq("id", id) } }
    }

    /** 续费 [months] 个月：从到期日（若已过期则从今天）起算。 */
    suspend fun extendSubscription(id: String, months: Int): Company =
        supabase.postgrest.rpc(Db.RPC_EXTEND_SUBSCRIPTION, ExtendParams(id, months)).decodeAs()

    suspend fun companyAdmins(companyId: String): List<CompanyAdmin> =
        supabase.from(Db.PROFILES).select {
            filter {
                eq("role", UserRole.ADMIN.name.lowercase())
                eq("company_id", companyId)
            }
        }.decodeList()

    /** 把已注册的账号（按邮箱）设为该公司管理员。 */
    suspend fun assignAdmin(email: String, companyId: String) {
        supabase.postgrest.rpc(Db.RPC_ASSIGN_COMPANY_ADMIN, AssignParams(email.trim(), companyId))
    }

    suspend fun removeAdmin(userId: String) {
        supabase.postgrest.rpc(Db.RPC_REMOVE_COMPANY_ADMIN, RemoveParams(userId))
    }

    // ---------- 入驻申请 ----------

    /** 被退回或审核中的公司修改资料后重新提交（申请人）。 */
    suspend fun resubmitApplication(info: ApplicationInfo): Company =
        supabase.postgrest.rpc(Db.RPC_RESUBMIT_APPLICATION, info).decodeAs()

    /** 平台审核：通过即开始试用 [trialDays] 天；退回必须写原因。 */
    suspend fun reviewApplication(companyId: String, approve: Boolean, reason: String?, trialDays: Int = 14): Company =
        supabase.postgrest.rpc(Db.RPC_REVIEW_APPLICATION, ReviewParams(companyId, approve, reason, trialDays)).decodeAs()

    @Serializable
    data class ApplicationInfo(
        @SerialName("p_name_zh") val nameZh: String,
        @SerialName("p_name_en") val nameEn: String,
        @SerialName("p_license_no") val licenseNo: String?,
        @SerialName("p_business_reg_no") val businessRegNo: String?,
        @SerialName("p_contact_phone") val contactPhone: String?,
        @SerialName("p_contact_email") val contactEmail: String?,
        @SerialName("p_address") val address: String?,
    )

    @Serializable
    private data class ReviewParams(
        @SerialName("p_company_id") val companyId: String,
        @SerialName("p_approve") val approve: Boolean,
        @SerialName("p_reason") val reason: String?,
        @SerialName("p_trial_days") val trialDays: Int,
    )

    @Serializable
    data class NewCompany(
        val code: String,
        @SerialName("name_zh") val nameZh: String,
        @SerialName("name_en") val nameEn: String,
        @SerialName("license_no") val licenseNo: String?,
        @SerialName("contact_phone") val contactPhone: String?,
        @SerialName("contact_email") val contactEmail: String?,
        @SerialName("subscription_ends_at") val subscriptionEndsAt: Instant,
        val note: String? = null,
    )

    @Serializable
    data class CompanyInfoUpdate(
        @SerialName("name_zh") val nameZh: String,
        @SerialName("name_en") val nameEn: String,
        @SerialName("license_no") val licenseNo: String?,
        @SerialName("contact_phone") val contactPhone: String?,
        @SerialName("contact_email") val contactEmail: String?,
        val note: String?,
    )

    @Serializable
    private data class JoinParams(@SerialName("p_join_code") val joinCode: String)

    @Serializable
    private data class ExtendParams(
        @SerialName("p_company_id") val companyId: String,
        @SerialName("p_months") val months: Int,
    )

    @Serializable
    private data class AssignParams(
        @SerialName("p_email") val email: String,
        @SerialName("p_company_id") val companyId: String,
    )

    @Serializable
    private data class RemoveParams(@SerialName("p_user_id") val userId: String)
}
