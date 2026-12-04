package com.transitpulse.core.model

import com.transitpulse.core.i18n.EnStrings
import com.transitpulse.core.i18n.ZhStrings
import com.transitpulse.core.presentation.toUserMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocaleTest {

    @Test
    fun formatsMoneyWithSymbolAndThousands() {
        assertEquals("RM 1,280.50", formatMoney(1280.5, Currency.MYR))
        assertEquals("S$ 45.00", formatMoney(45.0, Currency.SGD))
        assertEquals("¥ 1,234,567.89", formatMoney(1234567.891, Currency.CNY))
        assertEquals("US$ 0.05", formatMoney(0.049, Currency.USD))
    }

    @Test
    fun convertsViaUsd() {
        val rates = ExchangeRates.of(listOf(ExchangeRate(Currency.USD, 1.0), ExchangeRate(Currency.MYR, 0.25), ExchangeRate(Currency.CNY, 0.125)))
        assertEquals(200.0, rates.convert(100.0, Currency.MYR, Currency.CNY))
        assertEquals(25.0, rates.convert(100.0, Currency.MYR, Currency.USD))
        assertNull(rates.convert(100.0, Currency.MYR, Currency.SGD))
    }

    @Test
    fun normalizesInternationalPhoneNumbers() {
        assertEquals("+60123456789", PhoneNumbers.toE164("+60", "012-345 6789"))
        assertEquals("+6591234567", PhoneNumbers.toE164("+65", "9123 4567"))
        assertEquals("+8613812345678", PhoneNumbers.toE164("+86", "138 1234 5678"))
        assertEquals("+447911123456", PhoneNumbers.toE164("+60", "+44 7911 123456"))
        assertNull(PhoneNumbers.toE164("+60", "12"))
        assertNull(PhoneNumbers.toE164("+60", ""))
    }

    @Test
    fun systemLanguageFallsBackToEnglish() {
        assertEquals(AppLanguage.ZH, AppLanguage.fromSystem("zh-Hans-CN"))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystem("ms"))
    }

    @Test
    fun translatesServerMessagesForEnglish() {
        val e = RuntimeException("您有进行中的订单")
        assertEquals("您有进行中的订单", e.toUserMessage(ZhStrings))
        assertEquals("You already have an ongoing ride", e.toUserMessage(EnStrings))
        assertEquals("Invalid ride status change", RuntimeException("非法的订单状态流转: pending -> completed").toUserMessage(EnStrings))
    }
}
