package com.stellarelite.core.model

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
}
