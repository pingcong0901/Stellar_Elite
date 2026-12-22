package com.transitpulse.designsystem

import com.transitpulse.core.model.CompanyProfileForm
import com.transitpulse.core.model.KycForm
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * 认证草稿（只存本机 App 私有设置，不上传）：企业资料 / KYC 填到一半退出，下次打开继续；
 * 已上传的证件文件本来就保存在服务器，不用重新上传。点“保存”提交后或认证通过后清除。
 */
object VerificationDraft {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    private fun kycKey(userId: String) = "verify_draft_kyc_$userId"
    private fun companyKey(companyId: String) = "verify_draft_company_$companyId"

    private fun <T> load(key: String, s: KSerializer<T>): T? =
        LocalFlags.getString(key)?.let { runCatching { json.decodeFromString(s, it) }.getOrNull() }

    private fun <T> save(key: String, s: KSerializer<T>, value: T) = LocalFlags.setString(key, json.encodeToString(s, value))

    fun loadKyc(userId: String): KycForm? = load(kycKey(userId), KycForm.serializer())
    fun saveKyc(userId: String, form: KycForm) = save(kycKey(userId), KycForm.serializer(), form)
    fun clearKyc(userId: String) = LocalFlags.setString(kycKey(userId), null)

    fun loadCompany(companyId: String): CompanyProfileForm? = load(companyKey(companyId), CompanyProfileForm.serializer())
    fun saveCompany(companyId: String, form: CompanyProfileForm) = save(companyKey(companyId), CompanyProfileForm.serializer(), form)
    fun clearCompany(companyId: String) = LocalFlags.setString(companyKey(companyId), null)
}
