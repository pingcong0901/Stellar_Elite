package com.transitpulse.core.data

import com.transitpulse.core.model.AuditEntry
import com.transitpulse.core.model.Company
import com.transitpulse.core.model.CompanyContact
import com.transitpulse.core.model.CompanyDocument
import com.transitpulse.core.model.CompanyDocumentKind
import com.transitpulse.core.model.LegalDocument
import com.transitpulse.core.model.PendingLegalDocument
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import io.github.jan.supabase.postgrest.query.Order as SortOrder

/**
 * 协议与政策、同意记录、企业自有文件、取消订阅、企业联系方式、操作日志。
 * 权限全部由数据库保证（见迁移 20261207000000_compliance.sql）。
 */
class ComplianceRepository(private val supabase: SupabaseClient) {

    // ---------- 平台政策（未登录也可读） ----------

    /** 文件目录（不含正文）。 */
    suspend fun legalIndex(): List<LegalDocument> =
        supabase.from(Db.LEGAL_DOCUMENTS)
            .select(Columns.list("code", "doc_no", "version", "effective_on", "title_zh", "title_en", "title_ms", "audience", "required_for")) {
                order("doc_no", SortOrder.ASCENDING)
            }.decodeList()

    suspend fun legalDocument(code: String): LegalDocument? =
        supabase.from(Db.LEGAL_DOCUMENTS).select { filter { eq("code", code) } }.decodeSingleOrNull()

    /** 当前账号还需同意的文件（新注册未勾选，或文件改版）。 */
    suspend fun pendingConsents(): List<PendingLegalDocument> =
        supabase.postgrest.rpc(Db.RPC_PENDING_LEGAL).decodeList()

    suspend fun accept(codes: List<String>) {
        if (codes.isEmpty()) return
        supabase.postgrest.rpc(Db.RPC_ACCEPT_LEGAL, AcceptParams(codes))
    }

    // ---------- 企业自有文件 ----------

    /** 本公司的文件（司机、企业管理员）；平台管理员可指定公司查看。 */
    suspend fun companyDocuments(companyId: String? = null): List<CompanyDocument> =
        supabase.from(Db.COMPANY_DOCUMENTS).select {
            if (companyId != null) filter { eq("company_id", companyId) }
        }.decodeList()

    suspend fun saveCompanyDocument(companyId: String, kind: CompanyDocumentKind, body: String) {
        supabase.from(Db.COMPANY_DOCUMENTS).upsert(CompanyDocumentUpsert(companyId, kind, body.trim()))
    }

    // ---------- 企业：订阅与联系方式 ----------

    /** 取消（true）或恢复（false）订阅；取消后服务持续到当期结束。 */
    suspend fun setSubscriptionCancellation(cancel: Boolean): Company =
        supabase.postgrest.rpc(Db.RPC_SET_SUBSCRIPTION_CANCEL, CancelParams(cancel)).decodeAs()

    suspend fun updateCompanyContact(phone: String, email: String, address: String): Company =
        supabase.postgrest.rpc(Db.RPC_UPDATE_COMPANY_CONTACT, ContactParams(phone, email, address)).decodeAs()

    /** 所属公司的联系方式（司机端紧急求助）；没有公司时为 null。 */
    suspend fun myCompanyContact(): CompanyContact? =
        supabase.postgrest.rpc(Db.RPC_MY_COMPANY_CONTACT).decodeList<CompanyContact>().firstOrNull()

    // ---------- 操作日志 ----------

    suspend fun auditEntries(companyId: String, before: Long? = null, limit: Int = 100): List<AuditEntry> =
        supabase.postgrest.rpc(Db.RPC_AUDIT_ENTRIES, AuditParams(companyId, limit, before)).decodeList()

    @Serializable private data class AcceptParams(@SerialName("p_codes") val codes: List<String>)
    @Serializable private data class CancelParams(@SerialName("p_cancel") val cancel: Boolean)
    @Serializable private data class ContactParams(
        @SerialName("p_contact_phone") val phone: String,
        @SerialName("p_contact_email") val email: String,
        @SerialName("p_address") val address: String,
    )
    @Serializable private data class AuditParams(
        @SerialName("p_company_id") val companyId: String,
        @SerialName("p_limit") val limit: Int,
        @SerialName("p_before") val before: Long?,
    )
    @Serializable private data class CompanyDocumentUpsert(
        @SerialName("company_id") val companyId: String,
        val kind: CompanyDocumentKind,
        val body: String,
    )
}
