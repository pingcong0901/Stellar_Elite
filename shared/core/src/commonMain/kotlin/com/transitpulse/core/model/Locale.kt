package com.transitpulse.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 支持的币种，对应 public.currency_code。订单按城市币种收费，其余币种只做参考换算。 */
@Serializable
enum class Currency(val symbol: String) {
    @SerialName("MYR") MYR("RM"),
    @SerialName("SGD") SGD("S$"),
    @SerialName("USD") USD("US$"),
    @SerialName("CNY") CNY("¥"),
}

/** 界面语言，对应 public.app_language。 */
@Serializable
enum class AppLanguage(val code: String) {
    @SerialName("zh") ZH("zh"),
    @SerialName("en") EN("en");

    companion object {
        /** 按系统语言选默认值：中文系统用中文，其余用英文。 */
        fun fromSystem(languageTag: String): AppLanguage =
            if (languageTag.lowercase().startsWith("zh")) ZH else EN
    }
}

/** public.cities：运营城市。 */
@Serializable
data class City(
    val code: String,
    @SerialName("name_zh") val nameZh: String,
    @SerialName("name_en") val nameEn: String,
    val country: String,
    val currency: Currency,
    val timezone: String,
    @SerialName("center_lat") val centerLat: Double,
    @SerialName("center_lng") val centerLng: Double,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
) {
    fun name(lang: AppLanguage) = if (lang == AppLanguage.ZH) nameZh else nameEn
}

/** public.exchange_rates：1 单位该币种 = rateToUsd 美元。 */
@Serializable
data class ExchangeRate(
    val currency: Currency,
    @SerialName("rate_to_usd") val rateToUsd: Double,
)
