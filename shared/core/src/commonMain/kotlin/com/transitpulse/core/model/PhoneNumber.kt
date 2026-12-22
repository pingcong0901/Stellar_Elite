package com.transitpulse.core.model

/** 注册时可选的国家 / 地区区号。常用的放前面。 */
data class DialCode(val dial: String, val iso: String, val nameZh: String, val nameEn: String) {
    fun name(lang: AppLanguage) = if (lang == AppLanguage.ZH) nameZh else nameEn
}

object PhoneNumbers {
    val dialCodes = listOf(
        DialCode("+60", "MY", "马来西亚", "Malaysia"),
        DialCode("+65", "SG", "新加坡", "Singapore"),
        DialCode("+86", "CN", "中国大陆", "China"),
        DialCode("+852", "HK", "中国香港", "Hong Kong"),
        DialCode("+853", "MO", "中国澳门", "Macau"),
        DialCode("+886", "TW", "中国台湾", "Taiwan"),
        DialCode("+62", "ID", "印度尼西亚", "Indonesia"),
        DialCode("+66", "TH", "泰国", "Thailand"),
        DialCode("+63", "PH", "菲律宾", "Philippines"),
        DialCode("+84", "VN", "越南", "Vietnam"),
        DialCode("+673", "BN", "文莱", "Brunei"),
        DialCode("+81", "JP", "日本", "Japan"),
        DialCode("+82", "KR", "韩国", "South Korea"),
        DialCode("+91", "IN", "印度", "India"),
        DialCode("+61", "AU", "澳大利亚", "Australia"),
        DialCode("+64", "NZ", "新西兰", "New Zealand"),
        DialCode("+44", "GB", "英国", "United Kingdom"),
        DialCode("+1", "US", "美国 / 加拿大", "USA / Canada"),
        DialCode("+971", "AE", "阿联酋", "UAE"),
    )

    /** 注册与认证资料只接受这 4 个区号：马来西亚、新加坡、中国、香港。 */
    val mobileDialCodes = dialCodes.take(4)

    private val allowedMobile = Regex("^\\+(60|65|86|852)[0-9]{6,12}$")

    /** 与数据库 allowed_mobile() 一致。 */
    fun isAllowedMobile(phone: String) = allowedMobile.matches(phone)

    /** 区号 + 本地号码 → E.164，且必须是允许的区号。 */
    fun toAllowedMobile(dial: String, local: String): String? = toE164(dial, local)?.takeIf(::isAllowedMobile)

    private val e164 = Regex("^\\+[1-9][0-9]{6,14}$")

    fun isValidE164(phone: String) = e164.matches(phone)

    /**
     * 区号 + 本地号码 → E.164（如 "+60" + "012-345 6789" → "+60123456789"）。
     * 去掉空格、横线、括号以及本地拨号的开头 0；不合法返回 null。
     * 数据库同样有 E.164 约束，这里只是为了提前提示用户。
     */
    fun toE164(dial: String, local: String): String? {
        val digits = local.filter { it.isDigit() }
        if (local.trim().startsWith("+")) return ("+$digits").takeIf(::isValidE164)
        val national = digits.trimStart('0')
        return (dial + national).takeIf { national.isNotEmpty() && isValidE164(it) }
    }
}
