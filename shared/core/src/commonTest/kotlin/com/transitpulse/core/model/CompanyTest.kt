package com.transitpulse.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class CompanyTest {
    private val now = Instant.parse("2026-12-05T00:00:00Z")
    private fun company(endsInDays: Int, suspended: Boolean = false) = Company(
        id = "c", code = "ACME", nameZh = "极速", nameEn = "Acme", joinCode = "ABCD1234",
        subscriptionEndsAt = now + endsInDays.days, graceDays = 7, suspended = suspended,
    )

    @Test
    fun subscriptionStates() {
        assertEquals(SubscriptionState.ACTIVE, company(30).subscriptionState(now))
        assertEquals(SubscriptionState.EXPIRING_SOON, company(5).subscriptionState(now))
        assertEquals(SubscriptionState.GRACE, company(-3).subscriptionState(now))
        assertEquals(SubscriptionState.EXPIRED, company(-8).subscriptionState(now))
        assertEquals(SubscriptionState.SUSPENDED, company(300, suspended = true).subscriptionState(now))
    }

    @Test
    fun onlyActiveStatesCanServe() {
        assertTrue(SubscriptionState.GRACE.canServe)
        assertTrue(SubscriptionState.EXPIRING_SOON.canServe)
        assertFalse(SubscriptionState.EXPIRED.canServe)
        assertFalse(SubscriptionState.SUSPENDED.canServe)
    }

    @Test
    fun fareEstimateMatchesDatabaseFormula() {
        // 与 estimate_fare()：max(最低消费, 起步价 + 每公里 × km + 每分钟 × km/30×60)
        val rule = FareRule("c", "KUL", VehicleClass.PREMIUM, baseFare = 12.0, perKm = 2.4, perMinute = 0.4, minimumFare = 25.0)
        assertEquals(25.0, rule.estimate(2.0))           // 12 + 4.8 + 1.6 = 18.4 → 最低消费 25
        assertEquals(160.16, rule.estimate(46.3))        // 12 + 111.12 + 37.04
    }

    @Test
    fun distanceIsHaversine() {
        val km = distanceKm(GeoPoint(2.7456, 101.7099), GeoPoint(3.1579, 101.7123))   // KLIA → KLCC
        assertTrue(km in 45.0..47.0, "km=$km")
    }
}
