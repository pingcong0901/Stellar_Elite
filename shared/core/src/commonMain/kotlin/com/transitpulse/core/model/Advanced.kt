package com.transitpulse.core.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.datetime.Instant

// =====================================================================
// 第三、四阶段：部门、分行、管理者权限、进阶 / 多维报表、进阶财务、开放 API
// （与迁移 20261214000000_advanced_modules.sql 同步）
// =====================================================================

@Serializable
data class Department(
    val id: String? = null,
    @SerialName("company_id") val companyId: String,
    val name: String,
    val note: String? = null,
)

@Serializable
data class Branch(
    val id: String? = null,
    @SerialName("company_id") val companyId: String,
    val name: String,
    @SerialName("city_code") val cityCode: String? = null,
    val address: String? = null,
    val phone: String? = null,
)

/** 司机 / 车辆的部门与分行归属（只在开通对应模块时写入）。 */
@Serializable
data class OrgAssignment(
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("branch_id") val branchId: String? = null,
)

/** 管理者可操作的模块（数据库 manager_access.permissions）。 */
enum class Permission(val dbValue: String) {
    BOOKINGS("bookings"),
    DISPATCH("dispatch"),
    FINANCE("finance"),
    DRIVERS("drivers"),
    FLEET("fleet"),
    SCHEDULE("schedule"),
    REPORTS("reports"),
    FARES("fares");

    companion object {
        fun fromDb(value: String) = entries.firstOrNull { it.dbValue == value }
    }
}

/** 管理者的权限设置：[permissions] 为空 = 全部模块；[branchId] 为空 = 全部分行。 */
@Serializable
data class ManagerAccess(
    @SerialName("user_id") val userId: String,
    @SerialName("company_id") val companyId: String? = null,
    @SerialName("permissions") val permissionKeys: List<String>? = null,
    @SerialName("branch_id") val branchId: String? = null,
) {
    val permissions: Set<Permission>? get() = permissionKeys?.mapNotNull(Permission::fromDb)?.toSet()
    fun allows(p: Permission) = permissions?.contains(p) ?: true
    val restricted get() = permissionKeys != null || branchId != null
}

enum class TrendBucket(val dbValue: String) { DAY("day"), WEEK("week"), MONTH("month") }

@Serializable
data class TrendRow(
    val period: LocalDate,
    val currency: String,
    val bookings: Long = 0,
    val completed: Long = 0,
    val cancelled: Long = 0,
    val revenue: Double = 0.0,
    val collected: Double = 0.0,
    @SerialName("trip_cost") val tripCost: Double = 0.0,
    val expenses: Double = 0.0,
) {
    val profit get() = revenue - tripCost - expenses
}

/** 多维报表的维度。 */
enum class PivotDimension(val dbValue: String) {
    DRIVER("driver"), VEHICLE("vehicle"), SERVICE("service"), DEPARTMENT("department"),
    BRANCH("branch"), MONTH("month"), CUSTOMER("customer"), CITY("city");
}

@Serializable
data class PivotRow(
    @SerialName("row_key") val rowKey: String,
    @SerialName("row_label") val rowLabel: String,
    @SerialName("col_key") val colKey: String,
    @SerialName("col_label") val colLabel: String,
    val currency: String,
    val bookings: Long = 0,
    val completed: Long = 0,
    val cancelled: Long = 0,
    val revenue: Double = 0.0,
    val collected: Double = 0.0,
    @SerialName("trip_cost") val tripCost: Double = 0.0,
    @SerialName("distance_km") val distanceKm: Long = 0,
)

@Serializable
data class AgingRow(
    @SerialName("customer_key") val customerKey: String,
    @SerialName("customer_name") val customerName: String? = null,
    @SerialName("customer_phone") val customerPhone: String? = null,
    val currency: String,
    val orders: Long = 0,
    val outstanding: Double = 0.0,
    @SerialName("d0_30") val d0to30: Double = 0.0,
    @SerialName("d31_60") val d31to60: Double = 0.0,
    @SerialName("d61_90") val d61to90: Double = 0.0,
    @SerialName("d90_plus") val d90plus: Double = 0.0,
    val oldest: LocalDate? = null,
)

@Serializable
data class VehicleProfitRow(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("plate_number") val plateNumber: String,
    val currency: String,
    val trips: Long = 0,
    val revenue: Double = 0.0,
    val collected: Double = 0.0,
    @SerialName("trip_cost") val tripCost: Double = 0.0,
    val expenses: Double = 0.0,
    val profit: Double = 0.0,
    @SerialName("distance_km") val distanceKm: Long = 0,
) {
    /** 每公里营收（没有里程时为空）。 */
    val revenuePerKm: Double? get() = if (distanceKm > 0) revenue / distanceKm else null
}

@Serializable
data class ApiKey(
    val id: String,
    val name: String,
    val prefix: String,
    @SerialName("can_write") val canWrite: Boolean = false,
    @SerialName("created_at") val createdAt: Instant? = null,
    @SerialName("last_used_at") val lastUsedAt: Instant? = null,
    @SerialName("revoked_at") val revokedAt: Instant? = null,
) {
    val active get() = revokedAt == null
}

@Serializable
data class NewApiKey(val id: String, @SerialName("api_key") val apiKey: String)

/** 报表 / 财务计算的小工具（可单元测试）。 */
object Analytics {
    /** 与上一个同样长度的期间相比的变化率（上一期为 0 时为空）。 */
    fun change(current: Double, previous: Double): Double? = if (previous == 0.0) null else (current - previous) / previous

    /** 上一个同样长度的期间：[from, to] → [from − n, from − 1]。 */
    fun previousPeriod(from: LocalDate, toInclusive: LocalDate): Pair<LocalDate, LocalDate> {
        val days = toInclusive.toEpochDays() - from.toEpochDays() + 1
        return LocalDate.fromEpochDays(from.toEpochDays() - days) to LocalDate.fromEpochDays(from.toEpochDays() - 1)
    }

    /** 透视表：行 × 列 → 指标；列按总量排序。 */
    fun pivot(rows: List<PivotRow>, metric: (PivotRow) -> Double): PivotTable {
        val rowKeys = rows.groupBy { it.rowKey }.entries.sortedByDescending { e -> e.value.sumOf(metric) }
        val colKeys = rows.groupBy { it.colKey }.entries.sortedByDescending { e -> e.value.sumOf(metric) }
        return PivotTable(
            rows = rowKeys.map { it.key to (it.value.firstOrNull { r -> r.rowLabel.isNotBlank() }?.rowLabel ?: "") },
            cols = colKeys.map { it.key to (it.value.firstOrNull { r -> r.colLabel.isNotBlank() }?.colLabel ?: "") },
            cells = rows.groupBy { it.rowKey to it.colKey }.mapValues { (_, v) -> v.sumOf(metric) },
        )
    }
}

data class PivotTable(
    val rows: List<Pair<String, String>>,
    val cols: List<Pair<String, String>>,
    val cells: Map<Pair<String, String>, Double>,
) {
    fun cell(row: String, col: String) = cells[row to col] ?: 0.0
    fun rowTotal(row: String) = cols.sumOf { cell(row, it.first) }
    fun colTotal(col: String) = rows.sumOf { cell(it.first, col) }
    val total get() = cells.values.sum()
}
