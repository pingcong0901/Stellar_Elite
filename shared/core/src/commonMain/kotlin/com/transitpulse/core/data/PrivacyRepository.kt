package com.transitpulse.core.data

import com.transitpulse.core.model.BreachIncident
import com.transitpulse.core.model.PrivacyContact
import com.transitpulse.core.model.PrivacyRequest
import com.transitpulse.core.model.PrivacyRequestKind
import com.transitpulse.core.model.PrivacyRequestStatus
import com.transitpulse.core.model.RetentionPolicy
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order as SortOrder
import io.github.jan.supabase.postgrest.rpc
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

/**
 * 马来西亚 PDPA：DPO 联系方式、保存期限、本人资料导出、权利请求（查阅 / 更正 / 删除 / 携带 / 撤回同意）、
 * 平台处理请求与注销账号、外泄事件登记、到期资料清理。权限全部由数据库保证。
 */
class PrivacyRepository(private val supabase: SupabaseClient) {

    // ---------- 所有人 ----------

    suspend fun contact(): PrivacyContact? =
        supabase.postgrest.rpc("privacy_contact").decodeList<PrivacyContact>().firstOrNull()

    suspend fun retentionPolicies(): List<RetentionPolicy> =
        supabase.from("data_retention_policies").select { order("sort", SortOrder.ASCENDING) }.decodeList()

    /** 本人全部资料（JSON 文本，可保存或分享）。 */
    suspend fun exportMyData(): String =
        supabase.postgrest.rpc("export_my_data").data

    suspend fun myRequests(userId: String): List<PrivacyRequest> =
        supabase.from("privacy_requests").select {
            filter { eq("user_id", userId) }
            order("created_at", SortOrder.DESCENDING)
        }.decodeList()

    suspend fun submit(kind: PrivacyRequestKind, details: String?) {
        supabase.postgrest.rpc("submit_privacy_request", buildJsonObject {
            put("p_kind", kind.db); put("p_details", details?.trim()?.ifBlank { null })
        })
    }

    suspend fun cancel(id: String) {
        supabase.postgrest.rpc("cancel_privacy_request", buildJsonObject { put("p_id", id) })
    }

    // ---------- 平台管理员 ----------

    suspend fun allRequests(): List<PrivacyRequest> =
        supabase.postgrest.rpc("privacy_requests_admin").decodeList()

    suspend fun handle(id: String, status: PrivacyRequestStatus, response: String?) {
        supabase.postgrest.rpc("handle_privacy_request", buildJsonObject {
            put("p_id", id); put("p_status", status.db); put("p_response", response?.trim())
        })
    }

    /** 执行注销：数据库匿名化 / 删除，然后由 privacy-purge 函数删除存储文件并停用登录账号。返回函数结果（JSON 文本）。 */
    suspend fun processDeletion(requestId: String): String {
        supabase.postgrest.rpc("process_account_deletion", buildJsonObject { put("p_request", requestId) })
        return runPurgeQueue()
    }

    /** 处理排队中的存储文件删除与账号停用（失败的会留在队列里下次再试）。 */
    suspend fun runPurgeQueue(): String =
        supabase.functions.invoke("privacy-purge", buildJsonObject { }).bodyAsText()

    suspend fun updateContact(c: PrivacyContact) {
        supabase.postgrest.rpc("update_privacy_contact", buildJsonObject {
            put("p_controller_name", c.controllerName); put("p_registration_no", c.registrationNo); put("p_address", c.address)
            put("p_dpo_name", c.dpoName); put("p_dpo_email", c.dpoEmail); put("p_dpo_phone", c.dpoPhone)
            put("p_privacy_email", c.privacyEmail); put("p_data_location", c.dataLocation)
        })
    }

    suspend fun breaches(): List<BreachIncident> =
        supabase.from("data_breach_incidents").select { order("detected_at", SortOrder.DESCENDING) }.decodeList()

    suspend fun saveBreach(b: BreachIncident) {
        fun ts(i: Instant?) = i?.let { JsonPrimitive(it.toString()) } ?: JsonPrimitive(null as String?)
        supabase.postgrest.rpc("save_breach_incident", buildJsonObject {
            put("p_id", b.id); put("p_title", b.title); put("p_description", b.description)
            put("p_detected_at", ts(b.detectedAt))
            put("p_categories", JsonArray(b.dataCategories.map { JsonPrimitive(it) }))
            put("p_affected", b.affectedCount); put("p_significant", b.significantHarm)
            put("p_commissioner_notified_at", ts(b.commissionerNotifiedAt)); put("p_subjects_notified_at", ts(b.subjectsNotifiedAt))
            put("p_containment", b.containment); put("p_status", b.statusDb)
        })
    }

    /** 立即清理超过保存期限的资料（平时由每天的定时任务执行）。 */
    suspend fun purgeExpired(): JsonObject =
        supabase.postgrest.rpc("purge_expired_data").decodeAs()
}
