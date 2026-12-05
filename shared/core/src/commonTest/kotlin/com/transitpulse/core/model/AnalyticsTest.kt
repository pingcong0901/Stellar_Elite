package com.transitpulse.core.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnalyticsTest {
    @Test
    fun previousPeriodHasSameLength() {
        val (from, to) = Analytics.previousPeriod(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31))
        assertEquals(LocalDate(2026, 10, 31), from)
        assertEquals(LocalDate(2026, 11, 30), to)
    }

    @Test
    fun changeRate() {
        assertEquals(0.5, Analytics.change(150.0, 100.0))
        assertNull(Analytics.change(10.0, 0.0))
    }

    @Test
    fun pivotTotalsAndOrder() {
        fun r(row: String, col: String, rev: Double) = PivotRow(row, row.uppercase(), col, col.uppercase(), "MYR", revenue = rev)
        val t = Analytics.pivot(listOf(r("a", "x", 10.0), r("a", "y", 5.0), r("b", "y", 40.0))) { it.revenue }
        assertEquals(listOf("b", "a"), t.rows.map { it.first })
        assertEquals(listOf("y", "x"), t.cols.map { it.first })
        assertEquals(15.0, t.rowTotal("a"))
        assertEquals(45.0, t.colTotal("y"))
        assertEquals(55.0, t.total)
        assertEquals(0.0, t.cell("b", "x"))
    }

    @Test
    fun managerAccessDefaultsToAll() {
        assertTrue(ManagerAccess("u").allows(Permission.FINANCE))
        val limited = ManagerAccess("u", permissionKeys = listOf("bookings"))
        assertTrue(limited.allows(Permission.BOOKINGS))
        assertTrue(!limited.allows(Permission.DISPATCH))
    }
}
