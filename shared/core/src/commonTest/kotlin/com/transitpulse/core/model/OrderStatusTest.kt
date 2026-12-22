package com.transitpulse.core.model

import com.transitpulse.core.data.dbValue
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrderStatusTest {

    @Test
    fun happyPathIsAllowedStepByStep() {
        var s = OrderStatus.PENDING
        assertTrue(s.canTransitionTo(OrderStatus.ASSIGNED))
        s = OrderStatus.ASSIGNED
        while (true) {
            val next = OrderStatus.driverNextStep(s) ?: break
            assertTrue(s.canTransitionTo(next), "$s -> $next")
            s = next
        }
        assertEquals(OrderStatus.COMPLETED, s)
    }

    @Test
    fun cannotSkipSteps() {
        assertFalse(OrderStatus.PENDING.canTransitionTo(OrderStatus.IN_PROGRESS))
        assertFalse(OrderStatus.ASSIGNED.canTransitionTo(OrderStatus.COMPLETED))
    }

    @Test
    fun dispatcherCanUnassignOnlyBeforeDeparture() {
        // 与数据库 order_transition_allowed() 一致：撤回指派只允许 assigned → pending
        assertTrue(OrderStatus.ASSIGNED.canTransitionTo(OrderStatus.PENDING))
        assertFalse(OrderStatus.DRIVER_ARRIVING.canTransitionTo(OrderStatus.PENDING))
        assertFalse(OrderStatus.IN_PROGRESS.canTransitionTo(OrderStatus.PENDING))
    }

    @Test
    fun cancelOnlyBeforePickup() {
        assertTrue(OrderStatus.DRIVER_ARRIVED.isCancellable)
        assertFalse(OrderStatus.IN_PROGRESS.isCancellable)
        assertFalse(OrderStatus.IN_PROGRESS.canTransitionTo(OrderStatus.CANCELLED))
    }

    @Test
    fun terminalStatesHaveNoExit() {
        for (terminal in OrderStatus.entries.filter { it.isTerminal }) {
            assertTrue(OrderStatus.entries.none { terminal.canTransitionTo(it) })
            assertNull(OrderStatus.driverNextStep(terminal))
        }
    }

    @Test
    fun serializesToDatabaseEnumValues() {
        assertEquals("\"driver_arriving\"", Json.encodeToString(OrderStatus.serializer(), OrderStatus.DRIVER_ARRIVING))
        assertEquals("\"business_van\"", Json.encodeToString(VehicleClass.serializer(), VehicleClass.BUSINESS_VAN))
    }

    @Test
    fun filterValuesUseDatabaseNames() {
        // 回归：Postgrest 过滤用 toString() 会得到 "PENDING"，数据库只认 "pending"
        assertEquals("driver_arriving", OrderStatus.DRIVER_ARRIVING.dbValue())
        assertEquals("pending", DriverVerificationStatus.PENDING.dbValue())
        assertEquals("online", DriverOnlineStatus.ONLINE.dbValue())
    }
}
