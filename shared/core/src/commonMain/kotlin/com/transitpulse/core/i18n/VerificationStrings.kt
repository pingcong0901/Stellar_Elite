package com.transitpulse.core.i18n

import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.DocumentKind
import com.transitpulse.core.model.FuelType
import com.transitpulse.core.model.Gender
import com.transitpulse.core.model.VerificationStatus

/** 认证（企业资料、KYC、车辆认证、证件上传、地址搜索、冻结提示）的界面文案；通过 `strings.verification` 取用。 */
class VerificationStrings private constructor(val language: AppLanguage) {
    private val zh = language == AppLanguage.ZH
    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText

    // ---------- 注册 ----------
    val nickname = tr("昵称", "Nickname")
    val nicknameRule = tr("不能包含标点符号", "No punctuation marks")
    val ownerSignUpHint = tr(
        "注册后请在“设置”中填写企业资料、上传 K_BIS_INFO 并完成 KYC 认证，平台审核通过后即可试用。",
        "After signing up, complete the company profile, upload K_BIS_INFO and finish KYC in Settings. The platform then reviews and starts your trial.",
    )

    // ---------- 设置入口 ----------
    val companyProfile = tr("企业资料", "Company profile")
    val kyc = tr("KYC 认证", "KYC verification")
    val vehicleVerification = tr("车辆认证", "Vehicle verification")
    val memberKyc = tr("成员 KYC 复审", "Member KYC review")
    val sectionTitle = tr("认证", "Verification")
    val checklistTitle = tr("开通前请在此完成以下认证（也可在“设置”中填写）", "Complete these verifications before activation (also available in Settings)")
    val checklistReady = tr("资料已自动检测通过，等待平台审核。", "All items passed the automatic checks. Waiting for platform review.")
    val checklistMissing = tr("请先完成未通过的项目，平台才能审核。", "Finish the incomplete items so the platform can review.")
    val fill = tr("填写", "Fill in")
    val showRecognizedText = tr("查看识别原文", "Show recognised text")
    val hideRecognizedText = tr("收起识别原文", "Hide recognised text")
    fun status(s: VerificationStatus?) = when (s) {
        VerificationStatus.VERIFIED -> tr("已通过", "Verified")
        VerificationStatus.REJECTED -> tr("已退回", "Returned")
        VerificationStatus.DRAFT -> tr("未通过", "Incomplete")
        VerificationStatus.NONE, null -> tr("未提交", "Not submitted")
    }
    val expired = tr("已过期", "Expired")
    fun expiresIn(days: Int) = tr("$days 天后到期", "Expires in $days days")

    // ---------- 冻结 ----------
    val frozenTitle = tr("账号已暂时冻结", "Account temporarily frozen")
    val frozenKyc = tr("你的 KYC 未通过或证件已过期，暂时只能查看。请在设置中完成或更新 KYC 认证。",
        "Your KYC is incomplete or your document has expired, so you can only view data for now. Complete or update KYC in Settings.")
    val frozenCompany = tr("企业资料、公司注册或老板 KYC 未通过或已过期，企业暂停服务。请老板在设置中更新认证。",
        "The company profile, company registration or the owner's KYC is incomplete or expired, so the company is paused. The owner needs to update verification in Settings.")
    fun graceHint(date: String) = tr("请在 $date 前完成认证，逾期未完成将暂停服务。", "Complete verification before $date, or the service will be paused.")
    val openSettings = tr("去认证", "Verify now")

    // ---------- 通用 ----------
    val save = tr("保存并提交", "Save and submit")
    val saved = tr("已提交，自动检测通过", "Submitted and verified")
    val savedWithIssues = tr("已保存，但还有以下问题：", "Saved, but please fix the following:")
    val required = tr("（必填）", " (required)")
    val optional = tr("（选填）", " (optional)")
    val pickDate = tr("选择日期", "Pick a date")
    val select = tr("请选择", "Select")
    val confirm = tr("确定", "OK")
    val cancel = tr("取消", "Cancel")
    val reviewNote = tr("复审意见", "Review note")
    fun reviewedNote(note: String) = tr("退回原因：$note", "Returned: $note")
    val autoCheckHint = tr(
        "提交后系统自动检测格式、日期、证件一致性与必传文件，通过即生效；平台会不定期人工复审。任何证件到期后相关功能会暂时冻结，更新后恢复。",
        "After you submit, the system checks formats, dates, document consistency and required files; it takes effect once it passes. The platform re-reviews from time to time. When a document expires the related features are frozen until you update it.",
    )

    // ---------- 证件上传 ----------
    val takePhoto = tr("拍照", "Camera")
    val choosePhoto = tr("相册", "Photos")
    val chooseFile = tr("文件", "Files")
    val uploaded = tr("已上传", "Uploaded")
    val notUploaded = tr("未上传", "Not uploaded")
    val uploading = tr("上传中…", "Uploading…")
    val recognizing = tr("正在识别并填写…", "Reading the document…")
    val recognized = tr("已识别并填入，请核对", "Filled in from the document. Please check.")
    val backCheckOnly = tr("已上传，背面只用于核对真伪，不填表", "Uploaded. The back is only checked for authenticity, not used to fill the form.")
    val recognizeNothing = tr("没有识别到可填写的内容，请手动填写", "Nothing recognised. Please fill in manually.")
    val ocrNotConfigured = tr("证件识别服务尚未开通，请手动填写", "Document reading is not set up yet. Please fill in manually.")
    val ocrQuota = tr("今天的识别次数已用完，请手动填写", "Today's document reading limit is reached. Please fill in manually.")
    val fileTooLarge = tr("文件不能超过 10 MB", "File must be 10 MB or smaller")
    val view = tr("查看", "View")
    val saveVehicleFirst = tr("请先填写车牌并保存，再上传车辆文件", "Enter the plate number and save first, then upload the documents")
    fun docKind(k: DocumentKind) = when (k) {
        DocumentKind.K_BIS_INFO -> tr("K_BIS_INFO 文件", "K_BIS_INFO document")
        DocumentKind.ID_FRONT -> tr("身份证正面", "ID card (front)")
        DocumentKind.ID_BACK -> tr("身份证背面", "ID card (back)")
        DocumentKind.PASSPORT_FRONT -> tr("护照资料页", "Passport data page")
        DocumentKind.VEHICLE_CARD_FRONT -> tr("车卡正面", "Vehicle card (front)")
        DocumentKind.VEHICLE_CARD_BACK -> tr("车卡背面", "Vehicle card (back)")
        DocumentKind.ROAD_TAX -> tr("路税", "Road tax")
        DocumentKind.INSURANCE -> tr("保单", "Insurance policy")
    }

    // ---------- 地址 ----------
    val searchAddress = tr("搜索地址（Google 地图）", "Search address (Google Maps)")
    val splitFullAddress = tr("按整段地址自动拆分填入", "Split this full address into the fields")
    val fullAddressHint = tr("也可直接粘贴整段地址（门牌、街道、花园、邮编、市、州），点下方按钮自动拆分", "You can also paste a full address and tap the button below to split it")
    val searchHint = tr("输入地址关键字，选择后自动填写", "Type an address and pick a result to fill in")
    val placesNotConfigured = tr("地址搜索尚未开通，请手动填写", "Address search is not set up yet. Please fill in manually.")
    val addrUnit = tr("门牌 / 楼号 / 房间号", "Unit / building / house no.")
    val addrStreet = tr("街道", "Street")
    val addrGarden = tr("花园", "Taman / area")
    val addrCity = tr("市 / 镇 / 县", "City / town")
    val addrState = tr("州", "State")
    val addrPostcode = tr("邮编", "Postcode")
    val addrCountry = tr("国家", "Country")
    val upperEnglishHint = tr("仅限英文、数字、标点，自动大写", "English letters, digits and punctuation only; capitalised automatically")

    // ---------- 企业资料 ----------
    val companyNameZh = tr("公司中文名称（用于展示给客户）", "Company Chinese name (shown to customers)")
    val companyNameEn = tr("公司英文名称（与官方证件一致）", "Company English name (as on official documents)")
    val companyNameEnRule = tr("只能输入英文、空格、数字", "English letters, spaces and digits only")
    val ssmNo = tr("SSM 注册号（与官方证件一致）", "SSM registration no. (as on official documents)")
    val ssmRule = tr("12 位数字", "12 digits")
    val companyAddress = tr("公司注册地址（与官方证件一致）", "Registered address (as on official documents)")
    val businessStartDate = tr("营业开始日期", "Business start date")
    val registrationDate = tr("注册日期", "Registration date")
    val registrationExpiryDate = tr("注册到期日期", "Registration expiry date")
    val companyEmail = tr("公司邮箱", "Company email")
    val companyWebsite = tr("公司官网", "Company website")
    val companyWechat = tr("公司微信", "Company WeChat")
    val companyPhone = tr("公司号码", "Company phone")
    val kbisHint = tr("请上传 K_BIS_INFO（SSM 公司资料），上传后自动识别并填写。", "Upload K_BIS_INFO (SSM company profile); it will be read and filled in automatically.")
    val ownerOnly = tr("只有企业老板可以填写", "Only the company owner can edit this")

    // ---------- KYC ----------
    val kycHint = tr("请拍摄身份证正反面或护照资料页，自动识别并填写。资料须与证件一致。",
        "Take photos of your ID card (front and back) or passport data page; details are filled in automatically. Details must match your document.")
    val fullName = tr("姓名（与身份证 / 护照一致）", "Full name (as on ID / passport)")
    val fullNameRule = tr("只能输入英文及空格，自动大写", "English letters and spaces only; capitalised automatically")
    val idNumber = tr("身份证 / 护照号码（与证件一致）", "ID / passport no. (as on document)")
    val idNumberRule = tr("只能输入英文和数字，自动大写", "Letters and digits only; capitalised automatically")
    val detectedMyKad = tr("识别为：身份证", "Detected: ID card")
    val detectedPassport = tr("识别为：护照", "Detected: passport")
    val gender = tr("性别", "Gender")
    fun gender(g: Gender?) = when (g) {
        Gender.MALE -> tr("男", "Male")
        Gender.FEMALE -> tr("女", "Female")
        null -> tr("请选择", "Select")
    }
    val birthDate = tr("出生日期", "Date of birth")
    val passportExpiry = tr("护照到期日期", "Passport expiry date")
    val residentialAddress = tr("居住地址", "Residential address")
    val email = tr("邮箱", "Email")
    val phone = tr("手机号", "Mobile number")
    val mykadDerived = tr("已根据身份证号自动填写出生日期与性别", "Date of birth and gender filled in from the ID number")

    // ---------- 车辆 ----------
    val addVehicle = tr("新增车辆", "Add vehicle")
    val noVehicles = tr("还没有车辆", "No vehicles yet")
    val plateNumber = tr("车牌号", "Plate number")
    val vehicleCardNo = tr("车卡编号", "Vehicle card no.")
    val brand = tr("品牌", "Make")
    val model = tr("车款", "Model")
    val bodyType = tr("车型", "Body type")
    val fuelType = tr("燃料", "Fuel")
    fun fuel(f: FuelType) = f.name
    val roadTaxExpiry = tr("路税到期日期", "Road tax expiry")
    val insuranceExpiry = tr("保险到期日期", "Insurance expiry")
    val vehicleClass = tr("车辆等级", "Vehicle class")
    val vehicleHint = tr("请上传车卡正反面、路税、保单（拍照、相册或文件），自动识别并填写。",
        "Upload the vehicle card (front and back), road tax and insurance policy (camera, photos or files); details are filled in automatically.")

    // ---------- 复审 ----------
    val approve = tr("复审通过", "Approve")
    val reject = tr("退回", "Return")
    val rejectReasonRequired = tr("请填写退回原因", "Enter a reason")
    val verificationReview = tr("认证资料", "Verification")
    val ownerKyc = tr("老板 KYC", "Owner KYC")
    val membersTitle = tr("管理者与司机", "Managers and drivers")
    val noMembers = tr("暂无成员", "No members yet")
    val valid = tr("有效", "Valid")
    val invalid = tr("无效", "Invalid")

    /** 数据库自动检测的问题代码 → 文案。 */
    fun issue(code: String) = when (code) {
        "name_zh_required" -> tr("请填写公司中文名称", "Enter the company Chinese name")
        "name_en_format" -> tr("公司英文名称只能包含英文、空格、数字", "Company English name: letters, spaces and digits only")
        "ssm_format" -> tr("SSM 注册号必须是 12 位数字", "SSM registration no. must be 12 digits")
        "address_required" -> tr("请填写完整地址（街道、市 / 镇、州、国家等）", "Complete the address (street, city, state, country…)")
        "address_format" -> tr("地址只能使用英文、数字、标点", "Address: English letters, digits and punctuation only")
        "business_start_date" -> tr("营业开始日期不正确", "Business start date is invalid")
        "registration_date" -> tr("注册日期不正确", "Registration date is invalid")
        "registration_expired" -> tr("注册到期日期已过或早于注册日期", "Registration has expired or the expiry is before registration")
        "email_format" -> tr("邮箱格式不正确", "Email is invalid")
        "phone_format" -> tr("电话号码不正确（手机区号仅限 +60 / +65 / +86 / +852）", "Phone number is invalid (mobile codes: +60 / +65 / +86 / +852)")
        "website_format" -> tr("官网地址格式不正确", "Website is invalid")
        "doc_k_bis_info" -> tr("请上传 K_BIS_INFO 文件", "Upload the K_BIS_INFO document")
        "name_format" -> tr("姓名只能是英文大写字母和空格", "Name: capital English letters and spaces only")
        "id_format" -> tr("证件号码格式不正确", "ID number is invalid")
        "mykad_format" -> tr("身份证号码不正确（应为 12 位数字）", "ID card number is invalid (12 digits)")
        "mykad_birth_mismatch" -> tr("出生日期与身份证号码不一致", "Date of birth does not match the ID number")
        "mykad_gender_mismatch" -> tr("性别与身份证号码不一致", "Gender does not match the ID number")
        "gender_required" -> tr("请选择性别", "Select gender")
        "birth_date" -> tr("出生日期不正确（须年满 18 岁）", "Date of birth is invalid (must be 18 or older)")
        "passport_expired" -> tr("护照已过期或未填写到期日期", "Passport has expired or the expiry date is missing")
        "postcode_format" -> tr("邮编格式不正确", "Postcode is invalid")
        "doc_id" -> tr("请上传身份证正面和背面", "Upload both sides of the ID card")
        "doc_passport" -> tr("请上传护照资料页", "Upload the passport data page")
        "doc_unchecked" -> tr("证件尚未完成核对，请重新上传清晰的证件照片", "Documents not checked yet. Upload clear photos again.")
        "doc_not_genuine" -> tr("无法确认证件真实有效，请上传完整清晰、无遮挡的原件照片", "Could not confirm the document is genuine. Upload a clear, complete photo of the original.")
        "doc_number_mismatch" -> tr("证件上的号码与填写的证件号码不一致", "The number on the document does not match the ID number entered")
        "plate_format" -> tr("车牌号格式不正确", "Plate number is invalid")
        "card_format" -> tr("车卡编号格式不正确", "Vehicle card no. is invalid")
        "vehicle_required" -> tr("请填写品牌、车款、车型", "Enter make, model and body type")
        "fuel_required" -> tr("请选择 PETROL 或 DIESEL", "Select PETROL or DIESEL")
        "road_tax_expired" -> tr("路税已过期或未填写到期日期", "Road tax has expired or the expiry date is missing")
        "insurance_expired" -> tr("保险已过期或未填写到期日期", "Insurance has expired or the expiry date is missing")
        "doc_vehicle_card" -> tr("请上传车卡正面和背面", "Upload both sides of the vehicle card")
        "doc_road_tax" -> tr("请上传路税", "Upload the road tax")
        "doc_insurance" -> tr("请上传保单", "Upload the insurance policy")
        "changed" -> tr("车辆资料已修改，请重新认证", "Vehicle details changed; please verify again")
        else -> code
    }

    companion object {
        private val ZH = VerificationStrings(AppLanguage.ZH)
        private val EN = VerificationStrings(AppLanguage.EN)
        fun of(language: AppLanguage) = if (language == AppLanguage.ZH) ZH else EN
    }
}

val Strings.verification: VerificationStrings get() = VerificationStrings.of(language)
