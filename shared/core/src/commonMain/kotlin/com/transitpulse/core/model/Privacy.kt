package com.transitpulse.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * 马来西亚 PDPA 合规：资料使用者 / DPO 联系方式、保存期限、资料当事人权利请求、外泄事件登记。
 * 规则全部在数据库（迁移 20261217000000_pdpa_compliance.sql）。
 */
@Serializable
data class PrivacyContact(
    @SerialName("controller_name") val controllerName: String = "",
    @SerialName("registration_no") val registrationNo: String? = null,
    val address: String? = null,
    @SerialName("dpo_name") val dpoName: String? = null,
    @SerialName("dpo_email") val dpoEmail: String = "",
    @SerialName("dpo_phone") val dpoPhone: String? = null,
    @SerialName("privacy_email") val privacyEmail: String = "",
    @SerialName("data_location") val dataLocation: String = "",
)

@Serializable
data class RetentionPolicy(
    val category: String,
    val sort: Int = 0,
    @SerialName("title_zh") val titleZh: String,
    @SerialName("title_en") val titleEn: String,
    @SerialName("title_ms") val titleMs: String,
    @SerialName("retention_zh") val retentionZh: String,
    @SerialName("retention_en") val retentionEn: String,
    @SerialName("retention_ms") val retentionMs: String,
    @SerialName("legal_basis") val legalBasis: String = "",
) {
    fun title(l: LegalLanguage) = when (l) { LegalLanguage.ZH -> titleZh; LegalLanguage.MS -> titleMs; LegalLanguage.EN -> titleEn }
    fun retention(l: LegalLanguage) = when (l) { LegalLanguage.ZH -> retentionZh; LegalLanguage.MS -> retentionMs; LegalLanguage.EN -> retentionEn }
}

/** 资料当事人权利（PDPA s.12、30、34、38、43A）。 */
enum class PrivacyRequestKind(val db: String) {
    ACCESS("access"), CORRECTION("correction"), DELETION("deletion"), PORTABILITY("portability"),
    WITHDRAW_CONSENT("withdraw_consent"), OTHER("other");

    companion object { fun fromDb(v: String) = entries.firstOrNull { it.db == v } ?: OTHER }
}

enum class PrivacyRequestStatus(val db: String) {
    PENDING("pending"), PROCESSING("processing"), COMPLETED("completed"), REJECTED("rejected");

    val open get() = this == PENDING || this == PROCESSING

    companion object { fun fromDb(v: String) = entries.firstOrNull { it.db == v } ?: PENDING }
}

@Serializable
data class PrivacyRequest(
    val id: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("kind") val kindDb: String,
    val details: String? = null,
    @SerialName("status") val statusDb: String,
    val response: String? = null,
    @SerialName("created_at") val createdAt: Instant,
    @SerialName("due_at") val dueAt: Instant,
    @SerialName("handled_at") val handledAt: Instant? = null,
    // 平台列表（privacy_requests_admin）才有
    @SerialName("user_name") val userName: String? = null,
    @SerialName("user_code") val userCode: String? = null,
    @SerialName("user_email") val userEmail: String? = null,
    @SerialName("user_phone") val userPhone: String? = null,
    @SerialName("user_role") val userRole: String? = null,
) {
    val kind get() = PrivacyRequestKind.fromDb(kindDb)
    val status get() = PrivacyRequestStatus.fromDb(statusDb)
}

enum class BreachStatus(val db: String) {
    OPEN("open"), CONTAINED("contained"), CLOSED("closed");

    companion object { fun fromDb(v: String) = entries.firstOrNull { it.db == v } ?: OPEN }
}

/** 资料外泄事件登记（PDPA s.12B：72 小时内通报个人资料保护专员）。 */
@Serializable
data class BreachIncident(
    val id: String? = null,
    val title: String = "",
    val description: String? = null,
    @SerialName("detected_at") val detectedAt: Instant,
    @SerialName("commissioner_due_at") val commissionerDueAt: Instant? = null,
    @SerialName("data_categories") val dataCategories: List<String> = emptyList(),
    @SerialName("affected_count") val affectedCount: Int? = null,
    @SerialName("significant_harm") val significantHarm: Boolean = false,
    @SerialName("commissioner_notified_at") val commissionerNotifiedAt: Instant? = null,
    @SerialName("subjects_notified_at") val subjectsNotifiedAt: Instant? = null,
    val containment: String? = null,
    @SerialName("status") val statusDb: String = "open",
    @SerialName("created_at") val createdAt: Instant? = null,
) {
    val status get() = BreachStatus.fromDb(statusDb)
}
