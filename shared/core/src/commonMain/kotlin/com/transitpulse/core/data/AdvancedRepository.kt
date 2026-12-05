package com.transitpulse.core.data

import com.transitpulse.core.model.AgingRow
import com.transitpulse.core.model.ApiKey
import com.transitpulse.core.model.Branch
import com.transitpulse.core.model.Department
import com.transitpulse.core.model.ManagerAccess
import com.transitpulse.core.model.NewApiKey
import com.transitpulse.core.model.OrgAssignment
import com.transitpulse.core.model.Permission
import com.transitpulse.core.model.PivotDimension
import com.transitpulse.core.model.PivotRow
import com.transitpulse.core.model.TrendBucket
import com.transitpulse.core.model.TrendRow
import com.transitpulse.core.model.VehicleProfitRow
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order as SortOrder
import io.github.jan.supabase.postgrest.rpc
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 第三、四阶段模块：部门、分行、管理者权限、进阶 / 多维报表、进阶财务、API 密钥。
 * 套餐、权限、分行范围与跨公司隔离全部由数据库（RLS、触发器、RPC）强制。
 */
class AdvancedRepository(private val supabase: SupabaseClient) {

    private val tz get() = TimeZone.currentSystemDefault().id

    // ---------- 部门 / 分行 ----------

    suspend fun departments(): List<Department> =
        supabase.from(Db.DEPARTMENTS).select { order("name", SortOrder.ASCENDING) }.decodeList()

    suspend fun saveDepartment(d: Department) {
        if (d.id == null) supabase.from(Db.DEPARTMENTS).insert(d)
        else supabase.from(Db.DEPARTMENTS).update(d) { filter { eq("id", d.id) } }
    }

    suspend fun deleteDepartment(id: String) {
        supabase.from(Db.DEPARTMENTS).delete { filter { eq("id", id) } }
    }

    suspend fun branches(): List<Branch> =
        supabase.from(Db.BRANCHES).select { order("name", SortOrder.ASCENDING) }.decodeList()

    suspend fun saveBranch(b: Branch) {
        if (b.id == null) supabase.from(Db.BRANCHES).insert(b)
        else supabase.from(Db.BRANCHES).update(b) { filter { eq("id", b.id) } }
    }

    suspend fun deleteBranch(id: String) {
        supabase.from(Db.BRANCHES).delete { filter { eq("id", id) } }
    }

    suspend fun assignDriver(driverId: String, org: OrgAssignment) {
        supabase.from(Db.DRIVERS).update(org) { filter { eq("id", driverId) } }
    }

    suspend fun assignVehicle(vehicleId: String, org: OrgAssignment) {
        supabase.from(Db.VEHICLES).update(org) { filter { eq("id", vehicleId) } }
    }

    suspend fun setBookingBranch(orderId: String, branchId: String?) {
        supabase.postgrest.rpc("set_booking_branch", buildJsonObject {
            put("p_order_id", orderId); put("p_branch", branchId)
        })
    }

    // ---------- 管理者权限 ----------

    /** 老板：全部管理者的权限设置；管理者：只返回自己的。 */
    suspend fun managerAccess(): List<ManagerAccess> = supabase.from(Db.MANAGER_ACCESS).select().decodeList()

    /** 当前登录的管理者自己的限制（未受限为空）。 */
    suspend fun myAccess(): ManagerAccess? {
        val me = supabase.auth.currentUserOrNull()?.id ?: return null
        return supabase.from(Db.MANAGER_ACCESS).select { filter { eq("user_id", me) } }.decodeList<ManagerAccess>().firstOrNull()
    }

    /** [permissions] 为空 = 全部模块；[branchId] 为空 = 全部分行。 */
    suspend fun setManagerAccess(userId: String, permissions: Set<Permission>?, branchId: String?) {
        supabase.postgrest.rpc("set_manager_access", buildJsonObject {
            put("p_user", userId)
            put("p_permissions", permissions?.let { ps -> JsonArray(ps.map { JsonPrimitive(it.dbValue) }) } ?: JsonNull)
            put("p_branch", branchId)
        })
    }

    // ---------- 报表 ----------

    suspend fun trend(from: LocalDate, toInclusive: LocalDate, bucket: TrendBucket): List<TrendRow> =
        supabase.postgrest.rpc("report_trend", buildJsonObject {
            put("p_from", from.toString()); put("p_to", toInclusive.toString()); put("p_bucket", bucket.dbValue); put("p_tz", tz)
        }).decodeList()

    suspend fun pivot(from: LocalDate, toInclusive: LocalDate, row: PivotDimension, col: PivotDimension?): List<PivotRow> =
        supabase.postgrest.rpc("report_pivot", buildJsonObject {
            put("p_from", from.toString()); put("p_to", toInclusive.toString())
            put("p_row", row.dbValue); put("p_col", col?.dbValue ?: "none"); put("p_tz", tz)
        }).decodeList()

    // ---------- 进阶财务 ----------

    suspend fun aging(): List<AgingRow> =
        supabase.postgrest.rpc("receivables_aging", buildJsonObject { put("p_tz", tz) }).decodeList()

    suspend fun vehicleProfit(from: LocalDate, toInclusive: LocalDate): List<VehicleProfitRow> =
        supabase.postgrest.rpc("vehicle_profit", buildJsonObject {
            put("p_from", from.toString()); put("p_to", toInclusive.toString()); put("p_tz", tz)
        }).decodeList()

    /** 批量对账：把订单标记为已收清，返回实际更新的张数。 */
    suspend fun recordPayments(orderIds: List<String>, method: String?, note: String?): Int =
        supabase.postgrest.rpc("record_payments", buildJsonObject {
            put("p_order_ids", JsonArray(orderIds.map(::JsonPrimitive))); put("p_method", method); put("p_note", note)
        }).decodeAs<Int>()

    // ---------- API 密钥（仅老板）----------

    suspend fun apiKeys(): List<ApiKey> =
        supabase.from(Db.COMPANY_API_KEYS).select { order("created_at", SortOrder.DESCENDING) }.decodeList()

    /** 返回明文密钥（只此一次）。 */
    suspend fun createApiKey(name: String, canWrite: Boolean): NewApiKey =
        supabase.postgrest.rpc("create_api_key", buildJsonObject { put("p_name", name); put("p_write", canWrite) })
            .decodeList<NewApiKey>().first()

    suspend fun revokeApiKey(id: String) {
        supabase.postgrest.rpc("revoke_api_key", buildJsonObject { put("p_id", id) })
    }

    companion object {
        /** company-api Edge Function 的地址（给开发者看的文档用）。 */
        val API_BASE_URL get() = "${SupabaseConfig.Default.url.trimEnd('/')}/functions/v1/company-api"
    }
}
