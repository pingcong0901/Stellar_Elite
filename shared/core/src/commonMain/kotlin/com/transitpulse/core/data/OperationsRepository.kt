package com.transitpulse.core.data

import com.transitpulse.core.model.CompanyExpense
import com.transitpulse.core.model.DriverShift
import com.transitpulse.core.model.ExpenseStatus
import com.transitpulse.core.model.ExpenseSummaryRow
import com.transitpulse.core.model.NewExpense
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.postgrest.query.Order as SortOrder
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 司机排班与费用报销（第二阶段模块）。权限、套餐与跨公司隔离都由数据库（RLS + 触发器）保证：
 * 后台看全公司，司机只看自己的班次与报销。
 */
class OperationsRepository(private val supabase: SupabaseClient) {

    // ---------- 排班 ----------

    suspend fun shifts(from: LocalDate, toInclusive: LocalDate): List<DriverShift> =
        supabase.from(Db.DRIVER_SHIFTS).select {
            filter { gte("shift_date", from.toString()); lte("shift_date", toInclusive.toString()) }
            order("shift_date", SortOrder.ASCENDING)
            order("start_time", SortOrder.ASCENDING)
        }.decodeList()

    suspend fun saveShift(shift: DriverShift) {
        if (shift.id == null) supabase.from(Db.DRIVER_SHIFTS).insert(shift)
        else supabase.from(Db.DRIVER_SHIFTS).update(shift) { filter { eq("id", shift.id) } }
    }

    suspend fun deleteShift(id: String) {
        supabase.from(Db.DRIVER_SHIFTS).delete { filter { eq("id", id) } }
    }

    /** 把 [fromMonday] 那一周的班次复制到 [toMonday] 那一周，返回复制条数（冲突的跳过）。 */
    suspend fun copyWeek(fromMonday: LocalDate, toMonday: LocalDate): Int =
        supabase.postgrest.rpc("copy_week_shifts", buildJsonObject {
            put("p_from", fromMonday.toString()); put("p_to", toMonday.toString())
        }).decodeAs<Int>()

    // ---------- 费用与报销 ----------

    suspend fun expenses(from: LocalDate, toInclusive: LocalDate): List<CompanyExpense> =
        supabase.from(Db.COMPANY_EXPENSES).select {
            filter { gte("expense_date", from.toString()); lte("expense_date", toInclusive.toString()) }
            order("expense_date", SortOrder.DESCENDING)
            order("created_at", SortOrder.DESCENDING)
            limit(1000)
        }.decodeList()

    /** 全部待审核的报销（不限日期）。 */
    suspend fun pendingClaims(): List<CompanyExpense> =
        supabase.from(Db.COMPANY_EXPENSES).select {
            filter { eq("status", ExpenseStatus.PENDING.dbValue) }
            order("created_at", SortOrder.ASCENDING)
        }.decodeList()

    /** 司机：自己提交的报销（RLS 只返回本人的）。 */
    suspend fun myClaims(limit: Long = 100): List<CompanyExpense> =
        supabase.from(Db.COMPANY_EXPENSES).select {
            order("created_at", SortOrder.DESCENDING)
            limit(limit)
        }.decodeList()

    suspend fun addExpense(expense: NewExpense) {
        supabase.from(Db.COMPANY_EXPENSES).insert(expense)
    }

    suspend fun deleteExpense(id: String) {
        supabase.from(Db.COMPANY_EXPENSES).delete { filter { eq("id", id) } }
    }

    suspend fun reviewExpense(id: String, status: ExpenseStatus, note: String? = null) {
        supabase.postgrest.rpc("review_expense", buildJsonObject {
            put("p_id", id); put("p_status", status.dbValue); note?.let { put("p_note", it) }
        })
    }

    suspend fun summary(from: LocalDate, toInclusive: LocalDate): List<ExpenseSummaryRow> =
        supabase.postgrest.rpc("expense_summary", buildJsonObject {
            put("p_from", from.toString()); put("p_to", toInclusive.toString())
        }).decodeList()
}
