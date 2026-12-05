package com.transitpulse.core.data

import com.transitpulse.core.model.BookingInput
import com.transitpulse.core.model.DriverHrUpdate
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.PaymentStatus
import com.transitpulse.core.model.ReportRow
import com.transitpulse.core.model.TripRecordInput
import com.transitpulse.core.model.Vehicle
import com.transitpulse.core.model.VehicleMaintenance
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import io.github.jan.supabase.postgrest.query.Order as SortOrder

/**
 * 车队管理：订单台账与调度、车辆车队、保养记录、司机人事、营运报表。
 * 写操作走数据库 RPC 或受 RLS 限制的表；公司之间的隔离全部由数据库保证。
 */
class FleetRepository(private val supabase: SupabaseClient) {

    // ---------- 订单台账 ----------

    /** 按用车时间区间列出订单（RLS：公司管理员只看到本公司）。区间按预约时间，没有预约按下单时间。 */
    suspend fun bookings(
        companyId: String?,
        from: Instant,
        to: Instant,
        status: OrderStatus? = null,
        limit: Long = 500,
    ): List<Order> =
        supabase.from(Db.ORDERS).select {
            filter {
                companyId?.let { eq("company_id", it) }
                status?.let { eq("status", it.dbValue()) }
                or {
                    and {
                        gte("scheduled_at", from.toString())
                        lt("scheduled_at", to.toString())
                    }
                    and {
                        exact("scheduled_at", null)
                        gte("created_at", from.toString())
                        lt("created_at", to.toString())
                    }
                }
            }
            order("scheduled_at", SortOrder.ASCENDING, nullsFirst = false)
            limit(limit)
        }.decodeList()

    /** 对账用：某客户已完成但未收清的订单（[customerName] 为空时取没有填写客户名的订单）。 */
    suspend fun unpaidCompleted(customerName: String?, currency: String): List<Order> =
        supabase.from(Db.ORDERS).select {
            filter {
                eq("status", OrderStatus.COMPLETED.dbValue())
                neq("payment_status", "paid")
                eq("currency", currency)
                if (customerName == null) exact("customer_name", null) else ilike("customer_name", customerName.trim())
            }
            order("completed_at", SortOrder.ASCENDING)
            limit(500)
        }.decodeList()

    /** 新建（[orderId] 为空）或整单修改。平台管理员新建时需传 [companyId]。 */
    suspend fun saveBooking(orderId: String?, companyId: String?, input: BookingInput): Order =
        supabase.postgrest.rpc(Db.RPC_SAVE_BOOKING, SaveBookingParams(orderId, companyId, input)).decodeAs()

    suspend fun assign(orderId: String, driverId: String, vehicleId: String): Order =
        supabase.postgrest.rpc(Db.RPC_ASSIGN_BOOKING, AssignParams(orderId, driverId, vehicleId)).decodeAs()

    suspend fun unassign(orderId: String): Order =
        supabase.postgrest.rpc(Db.RPC_UNASSIGN_BOOKING, OrderIdParams(orderId)).decodeAs()

    suspend fun setPayment(orderId: String, status: PaymentStatus, paidAmount: Double?, method: String?, note: String?): Order =
        supabase.postgrest.rpc(Db.RPC_SET_BOOKING_PAYMENT, PaymentParams(orderId, status, paidAmount, method, note)).decodeAs()

    /** 行程台账：司机本人或公司管理员填写。 */
    suspend fun saveTripRecord(orderId: String, record: TripRecordInput): Order =
        supabase.postgrest.rpc(Db.RPC_SAVE_TRIP_RECORD, TripParams(orderId, record)).decodeAs()

    // ---------- 车辆车队 ----------

    suspend fun vehicles(companyId: String?): List<Vehicle> =
        supabase.from(Db.VEHICLES).select {
            companyId?.let { filter { eq("company_id", it) } }
            order("plate_number", SortOrder.ASCENDING)
        }.decodeList()

    /** 新增或修改车辆（[VehicleForm.id] 为空表示新增）。 */
    suspend fun saveVehicle(form: VehicleForm): Vehicle =
        if (form.id == null) supabase.from(Db.VEHICLES).insert(form) { select() }.decodeSingle()
        else supabase.from(Db.VEHICLES).update(form) {
            filter { eq("id", form.id) }
            select()
        }.decodeSingle()

    suspend fun maintenance(vehicleId: String): List<VehicleMaintenance> =
        supabase.from(Db.VEHICLE_MAINTENANCE).select {
            filter { eq("vehicle_id", vehicleId) }
            order("service_date", SortOrder.DESCENDING)
        }.decodeList()

    suspend fun addMaintenance(record: VehicleMaintenance) {
        supabase.from(Db.VEHICLE_MAINTENANCE).insert(record.copy(id = null))
    }

    suspend fun deleteMaintenance(id: String) {
        supabase.from(Db.VEHICLE_MAINTENANCE).delete { filter { eq("id", id) } }
    }

    // ---------- 司机人事 ----------

    /** 修改司机人事档案（数据库触发器只允许本公司管理员修改）。 */
    suspend fun updateDriverHr(driverId: String, hr: DriverHrUpdate) {
        supabase.from(Db.DRIVERS).update(hr) { filter { eq("id", driverId) } }
    }

    // ---------- 营运报表 ----------

    suspend fun report(companyId: String, from: Instant, to: Instant): List<ReportRow> =
        supabase.postgrest.rpc(Db.RPC_COMPANY_REPORT, ReportParams(companyId, from, to)).decodeList()

    // ---------- 参数 ----------

    /** 车辆表可写字段；company_id 必须是自己的公司（RLS 校验）。 */
    @Serializable
    data class VehicleForm(
        @kotlinx.serialization.Transient val id: String? = null,
        @SerialName("company_id") val companyId: String,
        @SerialName("plate_number") val plateNumber: String,
        val brand: String,
        val model: String,
        val color: String?,
        @SerialName("vehicle_class") val vehicleClass: com.transitpulse.core.model.VehicleClass,
        @SerialName("fleet_status") val fleetStatus: com.transitpulse.core.model.FleetStatus,
        @SerialName("driver_id") val driverId: String?,
        val seats: Int?,
        val year: Int?,
        @SerialName("road_tax_expiry") val roadTaxExpiry: LocalDate?,
        @SerialName("insurance_expiry") val insuranceExpiry: LocalDate?,
        @SerialName("permit_no") val permitNo: String?,
        @SerialName("permit_expiry") val permitExpiry: LocalDate?,
        @SerialName("inspection_expiry") val inspectionExpiry: LocalDate?,
        @SerialName("odometer_km") val odometerKm: Int?,
        val note: String?,
    )

    @Serializable
    private data class SaveBookingParams(
        @SerialName("p_order_id") val orderId: String?,
        @SerialName("p_company_id") val companyId: String?,
        @SerialName("p_data") val data: BookingInput,
    )

    @Serializable
    private data class AssignParams(
        @SerialName("p_order_id") val orderId: String,
        @SerialName("p_driver_id") val driverId: String,
        @SerialName("p_vehicle_id") val vehicleId: String,
    )

    @Serializable
    private data class OrderIdParams(@SerialName("p_order_id") val orderId: String)

    @Serializable
    private data class PaymentParams(
        @SerialName("p_order_id") val orderId: String,
        @SerialName("p_status") val status: PaymentStatus,
        @SerialName("p_paid_amount") val paidAmount: Double?,
        @SerialName("p_method") val method: String?,
        @SerialName("p_note") val note: String?,
    )

    @Serializable
    private data class TripParams(
        @SerialName("p_order_id") val orderId: String,
        @SerialName("p_data") val data: TripRecordInput,
    )

    @Serializable
    private data class ReportParams(
        @SerialName("p_company_id") val companyId: String,
        @SerialName("p_from") val from: Instant,
        @SerialName("p_to") val to: Instant,
    )
}
