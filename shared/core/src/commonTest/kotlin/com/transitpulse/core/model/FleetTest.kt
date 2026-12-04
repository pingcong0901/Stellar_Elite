package com.transitpulse.core.model

import com.transitpulse.core.data.dbValue
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FleetTest {
    private val today = LocalDate(2026, 12, 4)

    @Test
    fun expiryLevels() {
        assertNull(expiryLevel(null, today))
        assertEquals(ExpiryLevel.EXPIRED, expiryLevel(LocalDate(2026, 12, 3), today))
        assertEquals(ExpiryLevel.SOON, expiryLevel(today, today))
        assertEquals(ExpiryLevel.SOON, expiryLevel(LocalDate(2027, 1, 3), today))
        assertEquals(ExpiryLevel.OK, expiryLevel(LocalDate(2027, 1, 4), today))
    }

    @Test
    fun tripRecordValidation() {
        assertTrue(TripRecordInput(odometerStart = 1000, odometerEnd = 1150, tollFee = 12.5).isValid)
        assertFalse(TripRecordInput(odometerStart = 1200, odometerEnd = 1100).isValid)
        assertFalse(TripRecordInput(fuelFee = -1.0).isValid)
    }

    @Test
    fun orderLedgerHelpers() {
        val order = Json { ignoreUnknownKeys = true }.decodeFromString(
            Order.serializer(),
            """{"id":"1","order_no":"STARKUL1","vehicle_class":"business_van","status":"completed","company_id":"c",
               "city_code":"KUL","currency":"MYR","pickup_address":"KLIA","dropoff_address":"",
               "source":"manual","service_type":"airport_pickup","customer_name":"王先生","agreed_price":400,
               "final_fare":null,"odometer_start":1000,"odometer_end":1150,"toll_fee":12.5,"parking_fee":5,
               "payment_status":"partial","paid_amount":200}""",
        )
        assertNull(order.passengerId)
        assertEquals(400.0, order.amount)
        assertEquals(17.5, order.expenses)
        assertEquals(150, order.drivenKm)
        assertEquals(PaymentStatus.PARTIAL, order.paymentStatus)
    }

    @Test
    fun bookingInputSerializesToRpcKeys() {
        val json = Json.encodeToJsonElement(
            BookingInput.serializer(),
            BookingInput(serviceType = ServiceType.CROSS_BORDER, customerName = "李小姐", pickupAddress = "JB",
                vehicleClass = VehicleClass.COMFORT, cityCode = "SIN", crossBorder = true, agreedPrice = 250.0),
        ).jsonObject
        assertEquals("cross_border", json["service_type"]!!.jsonPrimitive.content)
        assertEquals("comfort", json["vehicle_class"]!!.jsonPrimitive.content)
        assertEquals("true", json["cross_border"]!!.jsonPrimitive.content)
    }

    @Test
    fun enumDatabaseValues() {
        assertEquals("on_leave", EmploymentStatus.ON_LEAVE.dbValue())
        assertEquals("maintenance", FleetStatus.MAINTENANCE.dbValue())
        assertEquals("pending", CompanyStatus.PENDING.dbValue())
    }

    @Test
    fun pendingCompanyCannotServe() {
        val c = Company(id = "x", code = "STAR", nameZh = "星途", nameEn = "Star", joinCode = "ABC",
            subscriptionEndsAt = kotlin.time.Clock.System.now(), status = CompanyStatus.PENDING)
        assertEquals(SubscriptionState.NOT_APPROVED, c.subscriptionState())
        assertFalse(c.subscriptionState().canServe)
    }
}
