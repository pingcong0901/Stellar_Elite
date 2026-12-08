package com.transitpulse.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

/** 平台的对外联系方式（与政策文件第 1、3、8 号一致）。 */
object PlatformContact {
    const val ENTITY = "Stellar Elite Enterprise"
    const val SSM_NO = "202603215560"
    const val GENERAL_EMAIL = "info@stellartechstudio.com"
    const val SUPPORT_EMAIL = "support@stellartechstudio.com"
    const val WHATSAPP = "+601167936058"
    const val WEBSITE = "https://www.app.stellarelite-xingyuzhenlv.com"

    fun mailto(email: String, subject: String) = "mailto:$email?subject=${UrlText.encode(subject)}"
    fun whatsappUrl(number: String = WHATSAPP) = "https://wa.me/" + number.filter { it.isDigit() }
}

/** 拨号、导航等外部链接。 */
object ExternalLinks {
    /** tel: 链接；号码中只保留数字和开头的 +。 */
    fun tel(phone: String): String? {
        val cleaned = phone.trim().let { p -> (if (p.startsWith("+")) "+" else "") + p.filter { it.isDigit() } }
        return if (cleaned.count { it.isDigit() } >= 3) "tel:$cleaned" else null
    }

    /** 用手机上的地图应用导航（Google Maps 通用链接：已安装则打开 App，否则打开网页）。 */
    fun navigate(address: String?, lat: Double? = null, lng: Double? = null): String? {
        val destination = when {
            lat != null && lng != null -> "$lat,$lng"
            !address.isNullOrBlank() -> address.trim()
            else -> return null
        }
        return "https://www.google.com/maps/dir/?api=1&destination=${UrlText.encode(destination)}"
    }

    /** 三种地图应用的导航链接（经纬度优先，没有就用地址）。 */
    enum class MapApp { GOOGLE, APPLE, WAZE }

    fun navigateWith(app: MapApp, address: String?, lat: Double? = null, lng: Double? = null): String? {
        val hasPoint = lat != null && lng != null
        if (!hasPoint && address.isNullOrBlank()) return null
        val q = if (hasPoint) "$lat,$lng" else UrlText.encode(address!!.trim())
        return when (app) {
            MapApp.GOOGLE -> "https://www.google.com/maps/dir/?api=1&destination=$q"
            MapApp.APPLE -> "https://maps.apple.com/?daddr=$q"
            MapApp.WAZE -> if (hasPoint) "https://waze.com/ul?ll=$q&navigate=yes" else "https://waze.com/ul?q=$q&navigate=yes"
        }
    }

    /** WhatsApp 聊天链接；号码不像手机号时返回 null。 */
    fun whatsapp(number: String): String? {
        val digits = number.filter { it.isDigit() }
        return if (digits.length in 8..15) "https://wa.me/$digits" else null
    }

    /** 打开微信（微信不支持按微信号直接打开对话，先复制再到微信里搜索）。 */
    const val WECHAT_APP = "weixin://"

    /** 马来西亚 / 新加坡紧急电话。 */
    const val EMERGENCY_MY = "999"
}

object UrlText {
    /** 与 JavaScript encodeURIComponent 相同（UTF-8 百分号编码）。 */
    fun encode(text: String): String = buildString {
        text.encodeToByteArray().forEach { b ->
            val c = (b.toInt() and 0xFF)
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-_.!~*'()") append(ch)
            else append('%').append(HEX[c shr 4]).append(HEX[c and 0x0F])
        }
    }

    private const val HEX = "0123456789ABCDEF"
}

/**
 * 政策文件的显示语言：跟随系统语言。中文系统 → 中文；马来文系统 → 马来文；其他 → 英文。
 * 用户在设置里把界面改成中文 / 英文时，以界面语言为准（马来文系统下选英文界面仍显示马来文）。
 */
enum class LegalLanguage {
    ZH, EN, MS;

    companion object {
        fun resolve(systemLanguageTag: String, uiLanguage: AppLanguage): LegalLanguage = when {
            uiLanguage == AppLanguage.ZH -> ZH
            systemLanguageTag.lowercase().let { it.startsWith("ms") || it.startsWith("id") } -> MS
            else -> EN
        }
    }
}

/** 界面主题：null（数据库）= 跟随系统。 */
@Serializable
enum class ThemePreference {
    @SerialName("light") LIGHT,
    @SerialName("dark") DARK,
}

/** public.legal_documents：平台政策全文（Markdown 子集），中 / 英 / 马来三语。 */
@Serializable
data class LegalDocument(
    val code: String,
    @SerialName("doc_no") val docNo: Int,
    val version: String,
    @SerialName("effective_on") val effectiveOn: String,
    @SerialName("title_zh") val titleZh: String,
    @SerialName("title_en") val titleEn: String,
    val audience: String,
    @SerialName("required_for") val requiredFor: List<String> = emptyList(),
    @SerialName("body_zh") val bodyZh: String = "",
    @SerialName("body_en") val bodyEn: String? = null,
    @SerialName("title_ms") val titleMs: String? = null,
    @SerialName("body_ms") val bodyMs: String? = null,
) {
    fun title(lang: LegalLanguage) = when (lang) {
        LegalLanguage.ZH -> titleZh
        LegalLanguage.EN -> titleEn
        LegalLanguage.MS -> titleMs ?: titleEn
    }

    /** 某语言译文缺失时依次退回英文、中文。 */
    fun body(lang: LegalLanguage): String = when (lang) {
        LegalLanguage.ZH -> bodyZh
        LegalLanguage.EN -> bodyEn?.takeIf { it.isNotBlank() } ?: bodyZh
        LegalLanguage.MS -> bodyMs?.takeIf { it.isNotBlank() } ?: bodyEn?.takeIf { it.isNotBlank() } ?: bodyZh
    }

    fun hasTranslation(lang: LegalLanguage) = when (lang) {
        LegalLanguage.ZH -> true
        LegalLanguage.EN -> !bodyEn.isNullOrBlank()
        LegalLanguage.MS -> !bodyMs.isNullOrBlank()
    }
}

/** RPC pending_legal_documents：当前账号还需要同意的文件。 */
@Serializable
data class PendingLegalDocument(
    val code: String,
    @SerialName("doc_no") val docNo: Int,
    val version: String,
    @SerialName("title_zh") val titleZh: String,
    @SerialName("title_en") val titleEn: String,
    @SerialName("title_ms") val titleMs: String? = null,
) {
    fun title(lang: LegalLanguage) = when (lang) {
        LegalLanguage.ZH -> titleZh
        LegalLanguage.EN -> titleEn
        LegalLanguage.MS -> titleMs ?: titleEn
    }
}

/** 注册时需要同意的文件（与数据库 required_for 一致，仅用于注册页显示链接；以数据库记录为准）。 */
object SignupConsent {
    val company = listOf("subscription_agreement", "dpa", "acceptable_use", "admin_privacy", "eula")
    val endUser = listOf("end_user_privacy", "eula")
    fun codesFor(companySignUp: Boolean) = if (companySignUp) company else endUser

    /** 注册页的备用标题（网络未连上、目录还没读到时使用；与数据库中的标题一致）。 */
    private val fallbackTitles = mapOf(
        "subscription_agreement" to Triple("途脉企业入驻与软件订阅服务协议", "Transit Enterprise Onboarding and Software Subscription Service Agreement", "Perjanjian Penyertaan Perusahaan dan Perkhidmatan Langganan Perisian Transit"),
        "dpa" to Triple("数据处理协议（DPA）", "Data Processing Agreement (DPA)", "Perjanjian Pemprosesan Data (DPA)"),
        "acceptable_use" to Triple("可接受使用政策", "Acceptable Use Policy", "Dasar Penggunaan Yang Boleh Diterima"),
        "admin_privacy" to Triple("Stellar 服务商隐私政策（企业管理员）", "Stellar Service Provider Privacy Policy (For Enterprise Administrators)", "Dasar Privasi Penyedia Perkhidmatan Stellar (Untuk Pentadbir Perusahaan)"),
        "eula" to Triple("终端用户许可协议（EULA）", "End User Licence Agreement (EULA)", "Perjanjian Lesen Pengguna Akhir (EULA)"),
        "end_user_privacy" to Triple("途脉平台终端隐私政策", "Transit Platform End-User Privacy Policy", "Dasar Privasi Pengguna Akhir Platform Transit"),
    )

    fun fallbackTitle(code: String, language: LegalLanguage): String =
        fallbackTitles[code]?.let {
            when (language) {
                LegalLanguage.ZH -> it.first
                LegalLanguage.EN -> it.second
                LegalLanguage.MS -> it.third
            }
        } ?: code
}

/** 企业自有文件的类型（政策第 1 号 2.3 条）。 */
@Serializable
enum class CompanyDocumentKind {
    @SerialName("passenger_terms") PASSENGER_TERMS,
    @SerialName("passenger_privacy") PASSENGER_PRIVACY,
    @SerialName("ride_rules") RIDE_RULES,
    @SerialName("driver_agreement") DRIVER_AGREEMENT,
    @SerialName("insurance_note") INSURANCE_NOTE;

    /** 司机端显示的文件。 */
    val forDrivers: Boolean get() = this == DRIVER_AGREEMENT || this == RIDE_RULES || this == INSURANCE_NOTE
}

@Serializable
data class CompanyDocument(
    @SerialName("company_id") val companyId: String,
    val kind: CompanyDocumentKind,
    val body: String = "",
    @SerialName("updated_at") val updatedAt: Instant? = null,
)

/** 客户端（乘客端）入口：OFF = 未开放；INVITE_ONLY = 企业专属入口（以后开放，需平台开通）。 */
@Serializable
enum class CustomerChannel {
    @SerialName("off") OFF,
    @SerialName("invite_only") INVITE_ONLY,
}

/** RPC my_company_contact：所属公司的联系方式。 */
@Serializable
data class CompanyContact(
    val id: String,
    val code: String,
    @SerialName("name_zh") val nameZh: String,
    @SerialName("name_en") val nameEn: String,
    @SerialName("contact_phone") val contactPhone: String? = null,
    @SerialName("contact_email") val contactEmail: String? = null,
    val address: String? = null,
) {
    fun name(lang: AppLanguage) = if (lang == AppLanguage.ZH) nameZh else nameEn
}

/** RPC audit_entries：一条操作日志。 */
@Serializable
data class AuditEntry(
    val id: Long,
    val at: Instant,
    @SerialName("actor_id") val actorId: String? = null,
    @SerialName("actor_name") val actorName: String? = null,
    val entity: String,
    @SerialName("entity_id") val entityId: String? = null,
    val action: String,
    val changes: JsonObject = JsonObject(emptyMap()),
) {
    /** 修改记录里变化的字段名；新增 / 删除时为空。 */
    val changedFields: List<String> get() = if (action == "update") changes.keys.sorted() else emptyList()

    /** 修改记录的“旧值 → 新值”文本，最多 [max] 项。 */
    fun changeSummary(max: Int = 6): String =
        changes.entries.sortedBy { it.key }.take(max).joinToString("；") { (k, v) ->
            if (action == "update" && v is kotlinx.serialization.json.JsonArray && v.size == 2) "$k: ${v[0].plain()} → ${v[1].plain()}"
            else "$k: ${v.plain()}"
        }

    private fun JsonElement.plain(): String = when {
        this is JsonPrimitive && isString -> content.take(40)
        this is JsonPrimitive -> content
        else -> toString().take(40)
    }
}

/** 企业后台角色（profiles.company_role）。后台端：老板、管理者；司机端：司机（UserRole.DRIVER）。 */
@Serializable
enum class CompanyRole {
    /** 企业老板：全部权限，含订阅与员工管理。 */
    @SerialName("owner") OWNER,
    /** 管理者：除订阅、员工管理外的全部后台功能。 */
    @SerialName("manager") MANAGER,
}

/** 企业后台账号（老板查看）。 */
@Serializable
data class StaffMember(
    val id: String,
    @SerialName("full_name") val fullName: String? = null,
    val phone: String? = null,
    val email: String? = null,
    @SerialName("company_role") val companyRole: CompanyRole = CompanyRole.MANAGER,
    @SerialName("created_at") val createdAt: Instant? = null,
)

/** 管理者邀请码：一次性，7 天有效。 */
@Serializable
data class ManagerInvite(
    val code: String,
    @SerialName("created_at") val createdAt: Instant? = null,
    @SerialName("expires_at") val expiresAt: Instant? = null,
)
