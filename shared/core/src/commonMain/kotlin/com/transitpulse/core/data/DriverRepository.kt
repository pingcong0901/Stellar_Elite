package com.transitpulse.core.data

import com.transitpulse.core.model.Driver
import com.transitpulse.core.model.DriverOnlineStatus
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.Vehicle
import com.transitpulse.core.model.EmploymentStatus
import kotlinx.datetime.LocalDate
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import io.github.jan.supabase.postgrest.query.Order as SortOrder

/** 司机资料、车辆与在线状态。后台审核司机也在这里。 */
class DriverRepository(private val supabase: SupabaseClient) {

    private fun requireUid(): String =
        supabase.auth.currentUserOrNull()?.id ?: error("未登录")

    suspend fun myDriverProfile(): Driver? =
        supabase.from(Db.DRIVERS).select { filter { eq("id", requireUid()) } }.decodeSingleOrNull()

    /** 以我为常用司机的公司车辆（车辆由公司在后台登记）。 */
    suspend fun myVehicles(): List<Vehicle> =
        supabase.from(Db.VEHICLES).select { filter { eq("driver_id", requireUid()) } }.decodeList()

    suspend fun setOnlineStatus(status: DriverOnlineStatus) {
        supabase.from(Db.DRIVERS).update({ set("online_status", status.dbValue()) }) {
            filter { eq("id", requireUid()) }
        }
    }

    suspend fun reportLocation(lat: Double, lng: Double) {
        supabase.from(Db.DRIVERS).update(
            LocationUpdate(lat, lng, Clock.System.now().toString()),
        ) { filter { eq("id", requireUid()) } }
    }

    // ---------- 后台 ----------

    /** 后台司机列表，带上 profiles 中的姓名与电话（PostgREST 外键嵌入查询）。 */
    suspend fun listDriversForAdmin(status: DriverVerificationStatus? = null): List<AdminDriverRow> =
        supabase.from(Db.DRIVERS).select(Columns.raw("*, profile:profiles(full_name, phone, company_id)")) {
            if (status != null) filter { eq("verification_status", status.dbValue()) }
            order("created_at", SortOrder.ASCENDING)
        }.decodeList()

    /** 后台设置司机运营城市（只有管理员能改，数据库触发器拦截司机自改）；null 表示不限城市。 */
    suspend fun setDriverCity(driverId: String, cityCode: String?) {
        supabase.from(Db.DRIVERS).update({
            if (cityCode == null) setToNull("city_code") else set("city_code", cityCode)
        }) { filter { eq("id", driverId) } }
    }

    /** 仅管理员可调用；数据库函数内部会校验 is_admin()。 */
    suspend fun setVerification(driverId: String, status: DriverVerificationStatus) {
        supabase.postgrest.rpc(Db.RPC_SET_DRIVER_VERIFICATION, VerificationParams(driverId, status))
    }

    @Serializable
    private data class LocationUpdate(
        @SerialName("current_lat") val lat: Double,
        @SerialName("current_lng") val lng: Double,
        @SerialName("last_located_at") val at: String,
    )

    @Serializable
    private data class VerificationParams(
        @SerialName("p_driver_id") val driverId: String,
        @SerialName("p_status") val status: DriverVerificationStatus,
    )
}

@Serializable
data class AdminDriverRow(
    val id: String,
    @SerialName("license_number") val licenseNumber: String? = null,
    @SerialName("verification_status") val verificationStatus: DriverVerificationStatus,
    @SerialName("online_status") val onlineStatus: DriverOnlineStatus,
    val rating: Double? = null,
    @SerialName("city_code") val cityCode: String? = null,
    val profile: ProfileSummary? = null,
    // ---- 人事档案 ----
    @SerialName("employee_no") val employeeNo: String? = null,
    @SerialName("employment_status") val employmentStatus: EmploymentStatus = EmploymentStatus.ACTIVE,
    @SerialName("id_number") val idNumber: String? = null,
    @SerialName("license_class") val licenseClass: String? = null,
    @SerialName("license_expiry") val licenseExpiry: LocalDate? = null,
    @SerialName("psv_expiry") val psvExpiry: LocalDate? = null,
    @SerialName("joined_on") val joinedOn: LocalDate? = null,
    @SerialName("emergency_contact") val emergencyContact: String? = null,
    @SerialName("emergency_phone") val emergencyPhone: String? = null,
    @SerialName("emergency_relation") val emergencyRelation: String? = null,
    @SerialName("hr_note") val hrNote: String? = null,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("branch_id") val branchId: String? = null,
) {
    val name: String? get() = profile?.fullName

    /** 可派车：已审核且在职。 */
    val dispatchable: Boolean get() = verificationStatus == DriverVerificationStatus.APPROVED && employmentStatus == EmploymentStatus.ACTIVE

    @Serializable
    data class ProfileSummary(
        @SerialName("full_name") val fullName: String? = null,
        val phone: String? = null,
        @SerialName("company_id") val companyId: String? = null,
    )
}
