package com.transitpulse.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.Instant

// =====================================================================
// 认证：企业资料、KYC、车辆。是否有效以数据库自动检测（*_issues 函数）为准；
// 这里的规则只用于输入时即时提示与过滤，和数据库保持一致。
// =====================================================================

/** 输入限制（与迁移 20261210000000_verification.sql 的检查一致）。 */
object InputRules {
    /** 注册 / 资料允许的手机区号：马来西亚、新加坡、中国、香港。 */
    val mobileDialCodes = listOf("+60", "+65", "+86", "+852")

    private val punctuation = Regex("[!-/:-@\\[-`{-~，。、！？；：“”‘’（）【】《》…—·￥]")

    /** 昵称：不允许标点符号，最多 40 字。 */
    fun nicknameValid(s: String) = s.isNotBlank() && s.trim().length <= 40 && !punctuation.containsMatchIn(s)
    fun nickname(s: String) = s.filterNot { punctuation.matches(it.toString()) }.take(40)

    /** 证件姓名：只能英文与空格，自动大写。 */
    fun idName(s: String) = s.uppercase().replace('-', ' ').filter { it in 'A'..'Z' || it == ' ' }.replace(Regex(" {2,}"), " ").take(100)

    /** 身份证 / 护照号码：只能英文与数字，自动大写。 */
    fun idNumber(s: String) = s.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(20)

    /** 含英文字母即为护照，否则为身份证。 */
    fun idType(number: String): IdType? = when {
        number.isBlank() -> null
        number.any { it in 'A'..'Z' || it in 'a'..'z' } -> IdType.PASSPORT
        else -> IdType.MYKAD
    }

    /** 公司英文名称：只能英文、空格、数字。 */
    fun companyNameEn(s: String) = s.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == ' ' }.take(150)

    /** SSM 注册号：只能数字，12 位。 */
    fun ssm(s: String) = s.filter { it.isDigit() }.take(12)
    fun ssmValid(s: String) = Regex("^[0-9]{12}$").matches(s)

    /** 英文地址：英文、数字、空格、标点，自动大写（去掉中文等其他字符）。 */
    fun upperAddress(s: String) = s.uppercase().filter { it.code in 0x20..0x7E }.take(200)

    /** 车牌 / 车卡编号：大写英文与数字。 */
    fun plate(s: String) = s.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it == ' ' }.take(12)
    fun cardNo(s: String) = s.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it == '-' }.take(30)

    fun emailValid(s: String) = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$").matches(s.trim())
    fun websiteValid(s: String) = s.isBlank() || Regex("^(https?://)?[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/\\S*)?$").matches(s.trim())
}

enum class IdType {
    @SerialName("mykad") MYKAD,
    @SerialName("passport") PASSPORT,
}

enum class Gender {
    @SerialName("male") MALE,
    @SerialName("female") FEMALE,
}

/** 马来西亚身份证号 YYMMDD-PB-###G：前 6 位为出生日期，末位单数为男、双数为女。 */
object MyKad {
    fun birthDate(number: String, today: LocalDate = Clock.System.todayIn(TimeZone.UTC)): LocalDate? {
        if (!Regex("^[0-9]{12}$").matches(number)) return null
        val yy = number.substring(0, 2).toInt()
        val year = if (yy > today.year % 100) 1900 + yy else 2000 + yy
        return runCatching { LocalDate(year, number.substring(2, 4).toInt(), number.substring(4, 6).toInt()) }.getOrNull()
    }

    fun gender(number: String): Gender? =
        number.lastOrNull()?.digitToIntOrNull()?.let { if (it % 2 == 1) Gender.MALE else Gender.FEMALE }

    fun format(number: String) =
        if (number.length == 12) "${number.substring(0, 6)}-${number.substring(6, 8)}-${number.substring(8)}" else number
}

@Serializable
enum class VerificationStatus {
    @SerialName("none") NONE,
    @SerialName("draft") DRAFT,
    @SerialName("verified") VERIFIED,
    @SerialName("rejected") REJECTED,
}

/** 证件文件种类（verification_documents.kind）。 */
@Serializable
enum class DocumentKind(val subject: String) {
    @SerialName("k_bis_info") K_BIS_INFO("company"),
    @SerialName("id_front") ID_FRONT("kyc"),
    @SerialName("id_back") ID_BACK("kyc"),
    @SerialName("passport_front") PASSPORT_FRONT("kyc"),
    @SerialName("vehicle_card_front") VEHICLE_CARD_FRONT("vehicle"),
    @SerialName("vehicle_card_back") VEHICLE_CARD_BACK("vehicle"),
    @SerialName("road_tax") ROAD_TAX("vehicle"),
    @SerialName("insurance") INSURANCE("vehicle");

    /** 是否允许 PDF 文档（证件照只能拍照或选图片）。 */
    val allowsPdf get() = this in setOf(K_BIS_INFO, VEHICLE_CARD_FRONT, VEHICLE_CARD_BACK, ROAD_TAX, INSURANCE)

    companion object {
        fun kycKinds(type: IdType?) = if (type == IdType.PASSPORT) listOf(PASSPORT_FRONT) else listOf(ID_FRONT, ID_BACK)
        val vehicleKinds = listOf(VEHICLE_CARD_FRONT, VEHICLE_CARD_BACK, ROAD_TAX, INSURANCE)
    }
}

@Serializable
data class VerificationDocument(
    val id: String,
    val subject: String,
    @SerialName("subject_id") val subjectId: String,
    @SerialName("company_id") val companyId: String? = null,
    val kind: DocumentKind,
    @SerialName("storage_path") val storagePath: String,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("uploaded_at") val uploadedAt: Instant? = null,
) {
    val isPdf get() = mimeType == "application/pdf" || storagePath.endsWith(".pdf", ignoreCase = true)
}

/** 存储桶路径：kyc/<用户id>/… 、company/<公司id>/… 、vehicle/<公司id>/<车辆id>/… */
object VerificationPaths {
    const val BUCKET = "verification"
    fun kyc(userId: String, file: String) = "kyc/$userId/$file"
    fun company(companyId: String, file: String) = "company/$companyId/$file"
    fun vehicle(companyId: String, vehicleId: String, file: String) = "vehicle/$companyId/$vehicleId/$file"
}

// ---------------------------------------------------------------------
// 企业资料
// ---------------------------------------------------------------------

/** 企业资料（companies 的认证字段）。 */
@Serializable
data class CompanyProfile(
    val id: String,
    @SerialName("name_zh") val nameZh: String = "",
    @SerialName("name_en") val nameEn: String = "",
    @SerialName("business_reg_no") val ssmNo: String? = null,
    @SerialName("addr_unit") val addrUnit: String? = null,
    @SerialName("addr_street") val addrStreet: String? = null,
    @SerialName("addr_garden") val addrGarden: String? = null,
    @SerialName("addr_city") val addrCity: String? = null,
    @SerialName("addr_state") val addrState: String? = null,
    @SerialName("addr_postcode") val addrPostcode: String? = null,
    @SerialName("addr_country") val addrCountry: String? = null,
    @SerialName("business_start_date") val businessStartDate: LocalDate? = null,
    @SerialName("registration_date") val registrationDate: LocalDate? = null,
    @SerialName("registration_expiry_date") val registrationExpiryDate: LocalDate? = null,
    @SerialName("contact_email") val email: String? = null,
    val website: String? = null,
    val wechat: String? = null,
    @SerialName("contact_phone") val phone: String? = null,
    @SerialName("profile_status") val status: VerificationStatus = VerificationStatus.DRAFT,
    @SerialName("profile_issues") val issues: List<String> = emptyList(),
    @SerialName("profile_review_note") val reviewNote: String? = null,
    @SerialName("verification_grace_until") val graceUntil: Instant? = null,
)

@Serializable
data class CompanyProfileForm(
    val nameZh: String = "",
    val nameEn: String = "",
    val ssmNo: String = "",
    val address: AddressForm = AddressForm(),
    val businessStartDate: LocalDate? = null,
    val registrationDate: LocalDate? = null,
    val registrationExpiryDate: LocalDate? = null,
    val email: String = "",
    val website: String = "",
    val wechat: String = "",
    val phone: String = "",
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("name_zh", nameZh.trim())
        put("name_en", nameEn.trim())
        put("ssm_no", ssmNo)
        put("addr_unit", address.unit)
        put("addr_street", address.street)
        put("addr_garden", address.garden)
        put("addr_city", address.city)
        put("addr_state", address.state)
        put("addr_postcode", address.postcode)
        put("addr_country", address.country)
        put("business_start_date", businessStartDate?.toString().orEmpty())
        put("registration_date", registrationDate?.toString().orEmpty())
        put("registration_expiry_date", registrationExpiryDate?.toString().orEmpty())
        put("email", email.trim())
        put("website", website.trim())
        put("wechat", wechat.trim())
        put("phone", phone.trim())
    }

    companion object {
        fun from(p: CompanyProfile) = CompanyProfileForm(
            nameZh = p.nameZh, nameEn = p.nameEn, ssmNo = p.ssmNo.orEmpty(),
            address = AddressForm(p.addrUnit.orEmpty(), p.addrStreet.orEmpty(), p.addrGarden.orEmpty(), p.addrCity.orEmpty(),
                p.addrState.orEmpty(), p.addrPostcode.orEmpty(), p.addrCountry.orEmpty()),
            businessStartDate = p.businessStartDate, registrationDate = p.registrationDate,
            registrationExpiryDate = p.registrationExpiryDate, email = p.email.orEmpty(), website = p.website.orEmpty(),
            wechat = p.wechat.orEmpty(), phone = p.phone.orEmpty(),
        )
    }
}

/** 地址：门牌 / 楼号 / 房间号、街道、花园、市 / 镇、州、邮编、国家。 */
@Serializable
data class AddressForm(
    val unit: String = "",
    val street: String = "",
    val garden: String = "",
    val city: String = "",
    val state: String = "",
    val postcode: String = "",
    val country: String = "",
) {
    fun upper() = AddressForm(
        InputRules.upperAddress(unit), InputRules.upperAddress(street), InputRules.upperAddress(garden),
        InputRules.upperAddress(city), InputRules.upperAddress(state), InputRules.upperAddress(postcode),
        InputRules.upperAddress(country),
    )

    /** 地址搜索结果覆盖已填内容（搜索结果没有的字段保留原值，门牌号保留用户填写）。 */
    fun mergeFrom(place: PlaceAddress) = copy(
        unit = place.unit.ifBlank { unit },
        street = place.street.ifBlank { street },
        garden = place.garden.ifBlank { garden },
        city = place.city.ifBlank { city },
        state = place.state.ifBlank { state },
        postcode = place.postcode.ifBlank { postcode },
        country = place.country.ifBlank { country },
    )
}

// ---------------------------------------------------------------------
// KYC
// ---------------------------------------------------------------------

@Serializable
data class KycProfile(
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String? = null,
    @SerialName("id_type") val idType: IdType? = null,
    @SerialName("id_number") val idNumber: String? = null,
    val gender: Gender? = null,
    @SerialName("birth_date") val birthDate: LocalDate? = null,
    @SerialName("passport_expiry") val passportExpiry: LocalDate? = null,
    @SerialName("addr_unit") val addrUnit: String? = null,
    @SerialName("addr_street") val addrStreet: String? = null,
    @SerialName("addr_garden") val addrGarden: String? = null,
    @SerialName("addr_city") val addrCity: String? = null,
    @SerialName("addr_state") val addrState: String? = null,
    @SerialName("addr_postcode") val addrPostcode: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val status: VerificationStatus = VerificationStatus.DRAFT,
    val issues: List<String> = emptyList(),
    @SerialName("submitted_at") val submittedAt: Instant? = null,
    @SerialName("reviewed_at") val reviewedAt: Instant? = null,
    @SerialName("review_note") val reviewNote: String? = null,
)

@Serializable
data class KycForm(
    val fullName: String = "",
    val idNumber: String = "",
    val gender: Gender? = null,
    val birthDate: LocalDate? = null,
    val passportExpiry: LocalDate? = null,
    val address: AddressForm = AddressForm(),
    val email: String = "",
    val dialCode: String = InputRules.mobileDialCodes.first(),
    val localPhone: String = "",
) {
    val idType get() = InputRules.idType(idNumber)
    val phoneE164 get() = PhoneNumbers.toAllowedMobile(dialCode, localPhone)

    /** 身份证号能推出出生日期与性别时自动填写。 */
    fun withMyKadDerived(): KycForm {
        if (idType != IdType.MYKAD) return this
        val dob = MyKad.birthDate(idNumber) ?: return this
        return copy(birthDate = dob, gender = MyKad.gender(idNumber) ?: gender)
    }

    fun toJson(): JsonObject = buildJsonObject {
        put("full_name", fullName.trim())
        put("id_number", idNumber)
        put("gender", when (gender) { Gender.MALE -> "male"; Gender.FEMALE -> "female"; null -> "" })
        put("birth_date", birthDate?.toString().orEmpty())
        put("passport_expiry", if (idType == IdType.PASSPORT) passportExpiry?.toString().orEmpty() else "")
        put("addr_unit", address.unit)
        put("addr_street", address.street)
        put("addr_garden", address.garden)
        put("addr_city", address.city)
        put("addr_state", address.state)
        put("addr_postcode", address.postcode)
        put("email", email.trim())
        put("phone", phoneE164.orEmpty())
    }

    companion object {
        fun from(k: KycProfile): KycForm {
            val dial = InputRules.mobileDialCodes.sortedByDescending { it.length }.firstOrNull { k.phone?.startsWith(it) == true }
            return KycForm(
                fullName = k.fullName.orEmpty(), idNumber = k.idNumber.orEmpty(), gender = k.gender, birthDate = k.birthDate,
                passportExpiry = k.passportExpiry,
                address = AddressForm(k.addrUnit.orEmpty(), k.addrStreet.orEmpty(), k.addrGarden.orEmpty(), k.addrCity.orEmpty(),
                    k.addrState.orEmpty(), k.addrPostcode.orEmpty()),
                email = k.email.orEmpty(),
                dialCode = dial ?: InputRules.mobileDialCodes.first(),
                localPhone = if (dial != null) k.phone.orEmpty().removePrefix(dial) else k.phone.orEmpty(),
            )
        }
    }
}

/** 老板查看的本企业成员 KYC。 */
@Serializable
data class MemberKyc(
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String? = null,
    val role: UserRole,
    @SerialName("company_role") val companyRole: CompanyRole? = null,
    val status: VerificationStatus = VerificationStatus.NONE,
    @SerialName("id_type") val idType: IdType? = null,
    @SerialName("passport_expiry") val passportExpiry: LocalDate? = null,
    @SerialName("submitted_at") val submittedAt: Instant? = null,
    @SerialName("reviewed_at") val reviewedAt: Instant? = null,
    @SerialName("review_note") val reviewNote: String? = null,
    val valid: Boolean = false,
)

/** 当前账号的认证概况。 */
@Serializable
data class MyVerificationStatus(
    @SerialName("kyc_status") val kycStatus: VerificationStatus = VerificationStatus.NONE,
    @SerialName("kyc_valid") val kycValid: Boolean = false,
    @SerialName("passport_expiry") val passportExpiry: LocalDate? = null,
    val frozen: Boolean = false,
    @SerialName("company_profile_status") val companyProfileStatus: VerificationStatus? = null,
    @SerialName("company_verification_ok") val companyVerificationOk: Boolean? = null,
    @SerialName("registration_expiry_date") val registrationExpiryDate: LocalDate? = null,
    @SerialName("grace_until") val graceUntil: Instant? = null,
)

// ---------------------------------------------------------------------
// 车辆认证
// ---------------------------------------------------------------------

@Serializable
data class VehicleVerification(
    val id: String,
    @SerialName("company_id") val companyId: String? = null,
    @SerialName("plate_number") val plateNumber: String,
    @SerialName("vehicle_card_no") val vehicleCardNo: String? = null,
    val brand: String = "",
    val model: String = "",
    @SerialName("body_type") val bodyType: String? = null,
    @SerialName("fuel_type") val fuelType: FuelType? = null,
    @SerialName("vehicle_class") val vehicleClass: VehicleClass = VehicleClass.COMFORT,
    @SerialName("road_tax_expiry") val roadTaxExpiry: LocalDate? = null,
    @SerialName("insurance_expiry") val insuranceExpiry: LocalDate? = null,
    val color: String? = null,
    @SerialName("verification_status") val status: VerificationStatus = VerificationStatus.DRAFT,
    @SerialName("verification_issues") val issues: List<String> = emptyList(),
    @SerialName("review_note") val reviewNote: String? = null,
) {
    /** 与数据库 vehicle_valid() 一致。 */
    fun valid(today: LocalDate = Clock.System.todayIn(TimeZone.UTC)) = status == VerificationStatus.VERIFIED &&
        (roadTaxExpiry?.let { it >= today } ?: false) && (insuranceExpiry?.let { it >= today } ?: false)
}

@Serializable
enum class FuelType {
    @SerialName("PETROL") PETROL,
    @SerialName("DIESEL") DIESEL,
}

data class VehicleVerificationForm(
    val plateNumber: String = "",
    val vehicleCardNo: String = "",
    val brand: String = "",
    val model: String = "",
    val bodyType: String = "",
    val fuelType: FuelType? = null,
    val vehicleClass: VehicleClass = VehicleClass.COMFORT,
    val roadTaxExpiry: LocalDate? = null,
    val insuranceExpiry: LocalDate? = null,
    /** 车身颜色（车辆认证一起填写；后台车辆档案只读）。 */
    val color: String = "",
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("plate_number", plateNumber.trim())
        put("vehicle_card_no", vehicleCardNo)
        put("brand", brand.trim())
        put("model", model.trim())
        put("body_type", bodyType.trim())
        put("fuel_type", fuelType?.name.orEmpty())
        put("vehicle_class", when (vehicleClass) {
            VehicleClass.COMFORT -> "comfort"; VehicleClass.PREMIUM -> "premium"
            VehicleClass.LUXURY -> "luxury"; VehicleClass.BUSINESS_VAN -> "business_van"
        })
        put("road_tax_expiry", roadTaxExpiry?.toString().orEmpty())
        put("insurance_expiry", insuranceExpiry?.toString().orEmpty())
        put("color", color.trim())
    }

    companion object {
        fun from(v: VehicleVerification) = VehicleVerificationForm(
            v.plateNumber, v.vehicleCardNo.orEmpty(), v.brand.takeIf { it != "-" }.orEmpty(), v.model.takeIf { it != "-" }.orEmpty(),
            v.bodyType.orEmpty(), v.fuelType, v.vehicleClass, v.roadTaxExpiry, v.insuranceExpiry, v.color.orEmpty(),
        )
    }
}

// ---------------------------------------------------------------------
// 地址搜索（Google Places，经 Edge Function places 转发）
// ---------------------------------------------------------------------

@Serializable
data class PlaceSuggestion(val placeId: String, val primary: String = "", val secondary: String = "")

@Serializable
data class PlaceComponent(val longText: String = "", val shortText: String = "", val types: List<String> = emptyList())

@Serializable
data class PlaceDetails(val formattedAddress: String = "", val components: List<PlaceComponent> = emptyList())

/** 由 Google 地址组件拆出的地址字段。 */
data class PlaceAddress(
    val unit: String = "",
    val street: String = "",
    val garden: String = "",
    val city: String = "",
    val state: String = "",
    val postcode: String = "",
    val country: String = "",
) {
    companion object {
        fun from(details: PlaceDetails): PlaceAddress {
            fun of(vararg types: String) = details.components.firstOrNull { c -> types.any { it in c.types } }?.longText.orEmpty()
            val streetNo = of("street_number")
            val route = of("route")
            val unit = listOf(of("subpremise"), of("premise")).filter { it.isNotBlank() }.joinToString(", ")
            return PlaceAddress(
                unit = unit,
                street = listOf(streetNo, route).filter { it.isNotBlank() }.joinToString(" "),
                garden = of("sublocality_level_1", "sublocality", "neighborhood"),
                city = of("locality", "postal_town", "administrative_area_level_2"),
                state = of("administrative_area_level_1"),
                postcode = of("postal_code"),
                country = of("country"),
            )
        }
    }
}

/** 到期天数（负数 = 已过期）。 */
fun LocalDate.daysFrom(today: LocalDate = Clock.System.todayIn(TimeZone.UTC)): Int = (toEpochDays() - today.toEpochDays()).toInt()
