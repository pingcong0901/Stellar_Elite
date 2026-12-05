package com.transitpulse.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 与数据库 subscription_monthly_fee() 的测试用同样的数字。 */
class PlansTest {
    @Test
    fun listPrices() {
        assertEquals(listOf(129, 249, 449, 899), Tier.entries.map { it.monthlyFee })
        assertEquals(1290.0, SubscriptionSelection(Tier.STARTER, yearly = true).periodFee)
        assertEquals(2490.0, SubscriptionSelection(Tier.BUSINESS).yearlyFee)
        assertEquals(4490.0, SubscriptionSelection(Tier.PROFESSIONAL).yearlyFee)
    }

    @Test
    fun businessWithExtras() {
        val s = SubscriptionSelection(Tier.BUSINESS, extraVehicles = 3, extraManagers = 2, extraDrivers = 5)
        assertEquals(317.0, s.monthlyFee)
        assertEquals(13, s.vehicleLimit)
        assertEquals(7, s.managerLimit)
        assertEquals(15, s.driverLimit)
    }

    @Test
    fun includedAddonsAreNotCharged() {
        assertEquals(249.0, SubscriptionSelection(Tier.BUSINESS, addons = setOf(Feature.MAINTENANCE)).monthlyFee)
        assertEquals(207.0, SubscriptionSelection(Tier.STARTER, addons = setOf(Feature.MAINTENANCE, Feature.FINANCE_LEDGER)).monthlyFee)
        assertEquals(1500.0, SubscriptionSelection(Tier.ENTERPRISE, customMonthlyFee = 1500.0).monthlyFee)
    }

    @Test
    fun featuresByTier() {
        assertTrue(Tier.STARTER.features.isEmpty())
        assertTrue(Feature.EXCEL_EXPORT in Tier.BUSINESS.features)
        assertFalse(Feature.DEPARTMENTS in Tier.BUSINESS.features)
        assertTrue(Feature.DEPARTMENTS in Tier.PROFESSIONAL.features)
        assertTrue(Feature.BRANCHES in Tier.ENTERPRISE.features)
        assertEquals(Tier.BUSINESS, Tier.lowestWith(Feature.MAINTENANCE))
        assertEquals(Tier.ENTERPRISE, Tier.lowestWith(Feature.BRANCHES))
        assertEquals(setOf(Feature.ADVANCED_REPORTS, Feature.MAINTENANCE, Feature.FINANCE_LEDGER, Feature.ADVANCED_FINANCE, Feature.BRANCHES),
            Feature.addons.toSet())
    }

    @Test
    fun requestJsonAndEntitlements() {
        val json = SubscriptionSelection(Tier.STARTER, yearly = true, extraDrivers = 2, addons = setOf(Feature.MAINTENANCE, Feature.EXCEL_EXPORT)).toJson()
        assertEquals("starter", json["tier"]!!.jsonPrimitive.content)
        assertEquals("yearly", json["plan"]!!.jsonPrimitive.content)
        assertEquals(listOf("maintenance"), json["addons"]!!.jsonArray.map { it.jsonPrimitive.content })
        val e = Json { ignoreUnknownKeys = true }.decodeFromString<Entitlements>(
            """{"company_id":"c","tier":"starter","plan":"trial","vehicle_limit":3,"vehicles_used":2,"addons":["maintenance"],
               "features":["maintenance"],"monthly_fee":158,"yearly_fee":1580}""")
        assertTrue(e.has(Feature.MAINTENANCE))
        assertFalse(e.has(Feature.EXCEL_EXPORT))
        assertEquals(158.0, e.selection().monthlyFee)
    }

    @Test
    fun navigationLinks() {
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=KLIA%20T1", NavigationLinks.googleMaps("KLIA T1"))
        assertTrue(NavigationLinks.waze("吉隆坡").startsWith("https://waze.com/ul?q=%E5%90%89"))
    }

    @Test
    fun addonScopeFollowsPriceTable() {
        assertEquals(listOf(Feature.FINANCE_LEDGER, Feature.MAINTENANCE, Feature.ADVANCED_REPORTS), Tier.STARTER.addonOptions)
        assertEquals(listOf(Feature.ADVANCED_FINANCE, Feature.BRANCHES), Tier.BUSINESS.addonOptions)
        assertEquals(listOf(Feature.BRANCHES), Tier.PROFESSIONAL.addonOptions)
        assertTrue(Tier.ENTERPRISE.addonOptions.isEmpty())
        // 套餐可加购项与已含项不重叠
        Tier.entries.forEach { t -> assertTrue(t.addonOptions.none { it in t.features }, t.name) }
        // 入门版不能加购多分行，不计费；换到商务版后自动去掉已含的维修保养
        val s = SubscriptionSelection(Tier.STARTER, addons = setOf(Feature.MAINTENANCE, Feature.BRANCHES))
        assertEquals(129.0 + 29, s.monthlyFee)
        assertEquals(setOf(Feature.BRANCHES), s.withTier(Tier.BUSINESS).addons)
        assertEquals(setOf(Feature.BRANCHES), SubscriptionSelection(Tier.BUSINESS, addons = setOf(Feature.BRANCHES)).withTier(Tier.PROFESSIONAL).addons)
    }
}
