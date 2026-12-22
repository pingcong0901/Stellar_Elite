package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.i18n.ZhStrings
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.ExchangeRates
import com.transitpulse.core.model.LegalLanguage
import com.transitpulse.core.model.formatMoney

/** 当前界面文案，由 [TransitPulseAppShell] 按用户语言提供。 */
val LocalStrings = staticCompositionLocalOf<Strings> { ZhStrings }

/** 政策 / 协议 / 手册的显示语言（跟随系统语言，见 [LegalLanguage.resolve]）。 */
val LocalLegalLanguage = staticCompositionLocalOf { LegalLanguage.ZH }

/** 金额显示设置：参考币种（null 表示不换算）+ 汇率。 */
data class MoneyDisplay(val displayCurrency: Currency? = null, val rates: ExchangeRates = ExchangeRates.Empty)

val LocalMoneyDisplay = staticCompositionLocalOf { MoneyDisplay() }

val strings: Strings
    @Composable @ReadOnlyComposable get() = LocalStrings.current

/**
 * 订单金额：按订单币种显示；若用户选了不同的参考币种，后面附上换算，
 * 例如 “RM 159.20 ≈ ¥ 1,000.00”。
 */
@Composable
@ReadOnlyComposable
fun fareText(amount: Double?, currency: Currency): String {
    if (amount == null) return "--"
    val base = formatMoney(amount, currency)
    val money = LocalMoneyDisplay.current
    val target = money.displayCurrency ?: return base
    if (target == currency) return base
    val converted = money.rates.convert(amount, currency, target) ?: return base
    return "$base ≈ ${formatMoney(converted, target)}"
}
