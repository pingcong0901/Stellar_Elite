package com.transitpulse.core.data

import com.transitpulse.core.model.CompanyProfile
import com.transitpulse.core.model.CompanyProfileForm
import com.transitpulse.core.model.DocumentKind
import com.transitpulse.core.model.KycForm
import com.transitpulse.core.model.KycProfile
import com.transitpulse.core.model.MemberKyc
import com.transitpulse.core.model.MyVerificationStatus
import com.transitpulse.core.model.PlaceAddress
import com.transitpulse.core.model.PlaceDetails
import com.transitpulse.core.model.PlaceSuggestion
import com.transitpulse.core.model.VehicleVerification
import com.transitpulse.core.model.VehicleVerificationForm
import com.transitpulse.core.model.VerificationDocument
import com.transitpulse.core.model.VerificationPaths
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.storage
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** 证件识别 / 地址搜索服务尚未配置 Google Key。 */
class ServiceNotConfiguredException : Exception("not_configured")

/** 今天的证件识别次数已用完。 */
class OcrQuotaExceededException : Exception("quota_exceeded")

/**
 * 认证：企业资料、KYC、车辆认证、证件文件、证件识别、地址搜索、复审。
 * 权限与有效性全部由数据库保证（见迁移 20261210000000_verification.sql）。
 */
class VerificationRepository(private val supabase: SupabaseClient) {
    private val json = Json { ignoreUnknownKeys = true }

    // ---------- 概况 ----------

    suspend fun myStatus(): MyVerificationStatus? =
        supabase.postgrest.rpc(Db.RPC_MY_VERIFICATION_STATUS).decodeList<MyVerificationStatus>().firstOrNull()

    // ---------- KYC ----------

    suspend fun myKyc(): KycProfile? {
        val uid = supabase.auth.currentUserOrNull()?.id ?: return null
        return kycOf(uid)
    }

    suspend fun kycOf(userId: String): KycProfile? =
        supabase.from(Db.KYC_PROFILES).select { filter { eq("user_id", userId) } }.decodeSingleOrNull()

    suspend fun submitKyc(form: KycForm): KycProfile =
        supabase.postgrest.rpc(Db.RPC_SUBMIT_KYC, buildJsonObject { put("p", form.toJson()) }).decodeAs()

    /** 老板：本企业其他成员；平台管理员传 [companyId] 查看该企业所有成员。 */
    suspend fun memberKyc(companyId: String? = null): List<MemberKyc> =
        supabase.postgrest.rpc(Db.RPC_COMPANY_MEMBER_KYC, buildJsonObject { companyId?.let { put("p_company_id", it) } }).decodeList()

    suspend fun reviewKyc(userId: String, approve: Boolean, note: String?): KycProfile =
        supabase.postgrest.rpc(Db.RPC_REVIEW_KYC, review("p_user", userId, approve, note)).decodeAs()

    // ---------- 企业资料 ----------

    suspend fun companyProfile(companyId: String): CompanyProfile =
        supabase.from(Db.COMPANIES).select(Columns.list(COMPANY_PROFILE_COLUMNS)) { filter { eq("id", companyId) } }.decodeSingle()

    suspend fun submitCompanyProfile(form: CompanyProfileForm): CompanyProfile =
        supabase.postgrest.rpc(Db.RPC_SUBMIT_COMPANY_PROFILE, buildJsonObject { put("p", form.toJson()) }).decodeAs()

    suspend fun reviewCompanyProfile(companyId: String, approve: Boolean, note: String?) {
        supabase.postgrest.rpc(Db.RPC_REVIEW_COMPANY_PROFILE, review("p_company_id", companyId, approve, note))
    }

    // ---------- 车辆 ----------

    suspend fun vehicles(companyId: String): List<VehicleVerification> =
        supabase.from(Db.VEHICLES).select(Columns.list(VEHICLE_COLUMNS)) {
            filter { eq("company_id", companyId) }
            order("plate_number", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
        }.decodeList()

    /** [vehicleId] 为空时新建车辆（之后才能上传它的证件）。 */
    suspend fun submitVehicle(vehicleId: String?, form: VehicleVerificationForm): VehicleVerification =
        supabase.postgrest.rpc(Db.RPC_SUBMIT_VEHICLE, buildJsonObject {
            put("p_vehicle_id", vehicleId)
            put("p", form.toJson())
        }).decodeAs()

    suspend fun reviewVehicle(vehicleId: String, approve: Boolean, note: String?) {
        supabase.postgrest.rpc(Db.RPC_REVIEW_VEHICLE, review("p_vehicle_id", vehicleId, approve, note))
    }

    // ---------- 证件文件 ----------

    suspend fun documents(subject: String, subjectId: String): List<VerificationDocument> =
        supabase.from(Db.VERIFICATION_DOCUMENTS).select {
            filter { eq("subject", subject); eq("subject_id", subjectId) }
        }.decodeList()

    /**
     * 上传证件文件并登记。[subjectId]：KYC 为用户 id，企业文件为公司 id，车辆文件为车辆 id；
     * 车辆文件还需要 [companyId]。
     */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun upload(kind: DocumentKind, subjectId: String, companyId: String?, bytes: ByteArray, extension: String, mime: String): VerificationDocument {
        require(bytes.size <= MAX_BYTES) { "文件不能超过 10 MB" }
        val file = "${kind.name.lowercase()}-${Uuid.random()}.${extension.lowercase()}"
        val path = when (kind.subject) {
            "kyc" -> VerificationPaths.kyc(subjectId, file)
            "company" -> VerificationPaths.company(subjectId, file)
            else -> VerificationPaths.vehicle(requireNotNull(companyId), subjectId, file)
        }
        supabase.storage.from(VerificationPaths.BUCKET).upload(path, bytes) {
            upsert = false
            contentType = ContentType.parse(mime)
        }
        return supabase.postgrest.rpc(Db.RPC_REGISTER_DOCUMENT, buildJsonObject {
            put("p_subject", kind.subject)
            put("p_subject_id", subjectId)
            put("p_kind", json.encodeToJsonElement(DocumentKind.serializer(), kind).toString().trim('"'))
            put("p_path", path)
            put("p_mime", mime)
            put("p_size", bytes.size)
        }).decodeAs()
    }

    suspend fun download(doc: VerificationDocument): ByteArray =
        supabase.storage.from(VerificationPaths.BUCKET).downloadAuthenticated(doc.storagePath)

    suspend fun signedUrl(doc: VerificationDocument): String =
        supabase.storage.from(VerificationPaths.BUCKET).createSignedUrl(doc.storagePath, 10.minutes)

    // ---------- 证件识别（Edge Function ocr-document） ----------

    /** 返回识别出的文字；没配置 Google Key 抛 [ServiceNotConfiguredException]。 */
    suspend fun recognize(doc: VerificationDocument): String {
        val response = invoke(FN_OCR, buildJsonObject { put("path", doc.storagePath) })
        return json.decodeFromString<OcrResult>(response).text
    }

    // ---------- 地址搜索（Edge Function places） ----------

    suspend fun searchPlaces(input: String, sessionToken: String, language: String): List<PlaceSuggestion> {
        if (input.trim().length < 2) return emptyList()
        val response = invoke(FN_PLACES, buildJsonObject {
            put("action", "autocomplete"); put("input", input); put("sessionToken", sessionToken); put("language", language)
        })
        return json.decodeFromString<PlaceSearchResult>(response).suggestions
    }

    suspend fun placeAddress(placeId: String, sessionToken: String): PlaceAddress {
        val response = invoke(FN_PLACES, buildJsonObject {
            put("action", "details"); put("placeId", placeId); put("sessionToken", sessionToken)
        })
        return PlaceAddress.from(json.decodeFromString<PlaceDetails>(response))
    }

    private suspend fun invoke(function: String, body: JsonObject): String =
        try {
            supabase.functions.invoke(function, body).bodyAsText()
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            when {
                "not_configured" in msg -> throw ServiceNotConfiguredException()
                "quota_exceeded" in msg -> throw OcrQuotaExceededException()
                else -> throw e
            }
        }

    private fun review(idParam: String, id: String, approve: Boolean, note: String?) = buildJsonObject {
        put(idParam, id); put("p_approve", approve); put("p_note", note?.trim()?.ifBlank { null })
    }

    @Serializable private data class OcrResult(val text: String = "")
    @Serializable private data class PlaceSearchResult(val suggestions: List<PlaceSuggestion> = emptyList())

    companion object {
        const val MAX_BYTES = 10 * 1024 * 1024
        private const val FN_OCR = "ocr-document"
        private const val FN_PLACES = "places"
        private val COMPANY_PROFILE_COLUMNS = listOf(
            "id", "name_zh", "name_en", "business_reg_no", "addr_unit", "addr_street", "addr_garden", "addr_city",
            "addr_state", "addr_postcode", "addr_country", "business_start_date", "registration_date",
            "registration_expiry_date", "contact_email", "website", "wechat", "contact_phone", "profile_status",
            "profile_issues", "profile_review_note", "verification_grace_until",
        )
        private val VEHICLE_COLUMNS = listOf(
            "id", "company_id", "plate_number", "vehicle_card_no", "brand", "model", "body_type", "fuel_type",
            "vehicle_class", "road_tax_expiry", "insurance_expiry", "verification_status", "verification_issues", "review_note",
        )
    }
}
