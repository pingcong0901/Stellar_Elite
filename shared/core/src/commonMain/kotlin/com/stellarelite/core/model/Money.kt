package com.stellarelite.core.model

import kotlin.math.abs
import kotlin.math.roundToLong

/** 金额格式化：RM 1,280.50 / S$ 45.00 / US$ 12.30 / ¥ 88.00 */
fun formatMoney(amount: Double, currency: Currency): String {
    val cents = (abs(amount) * 100).roundToLong()
    val whole = (cents / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    val frac = (cents % 100).toString().padStart(2, '0')
    return "${if (amount < 0) "-" else ""}${currency.symbol} $whole.$frac"
}

/** 汇率表，用于把订单金额换算成用户选的显示币种（仅供参考）。 */
class ExchangeRates(private val toUsd: Map<Currency, Double>) {
    fun convert(amount: Double, from: Currency, to: Currency): Double? {
        if (from == to) return amount
        val a = toUsd[from] ?: return null
        val b = toUsd[to] ?: return null
        return amount * a / b
    }

    companion object {
        val Empty = ExchangeRates(emptyMap())
        fun of(rates: List<ExchangeRate>) = ExchangeRates(rates.associate { it.currency to it.rateToUsd })
    }
}
