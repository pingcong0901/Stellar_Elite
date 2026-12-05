package com.transitpulse.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 司机班次（表 driver_shifts）。结束时间不晚于开始时间表示跨过午夜。 */
@Serializable
data class DriverShift(
    val id: String? = null,
    @SerialName("company_id") val companyId: String,
    @SerialName("driver_id") val driverId: String,
    @SerialName("shift_date") val date: LocalDate,
    @SerialName("start_time") val start: LocalTime,
    @SerialName("end_time") val end: LocalTime,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val note: String? = null,
) {
    val overnight: Boolean get() = end <= start

    /** 班次时长（分钟）。 */
    val minutes: Int get() {
        val s = start.hour * 60 + start.minute
        val e = end.hour * 60 + end.minute
        return if (e > s) e - s else e + 24 * 60 - s
    }

    fun timeText(): String = "${hm(start)}–${hm(end)}" + if (overnight) " (+1)" else ""

    companion object {
        fun hm(t: LocalTime) = t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')
    }
}

object ShiftWeek {
    /** 某天所在周的周一。 */
    fun monday(of: LocalDate): LocalDate = of.minus(DatePeriod(days = of.dayOfWeek.ordinal - DayOfWeek.MONDAY.ordinal))
    fun days(monday: LocalDate): List<LocalDate> = (0 until 7).map { monday.plus(DatePeriod(days = it)) }

    /** 两个班次是否重叠（与数据库 shift_range 规则一致）。 */
    fun overlaps(a: DriverShift, b: DriverShift): Boolean {
        fun range(s: DriverShift): Pair<Long, Long> {
            val base = s.date.toEpochDays().toLong() * 1440
            val st = base + s.start.hour * 60 + s.start.minute
            return st to st + s.minutes
        }
        if (a.driverId != b.driverId) return false
        val (a1, a2) = range(a)
        val (b1, b2) = range(b)
        return a1 < b2 && b1 < a2
    }

    /** "8"、"0800"、"8:30"、"08.30" → LocalTime；无法识别返回 null。 */
    fun parseTime(text: String): LocalTime? {
        val digits = text.trim().replace('.', ':').replace('：', ':')
        val (h, m) = when {
            ':' in digits -> digits.substringBefore(':') to digits.substringAfter(':')
            digits.length <= 2 -> digits to "0"
            digits.length in 3..4 -> digits.dropLast(2) to digits.takeLast(2)
            else -> return null
        }
        val hour = h.toIntOrNull() ?: return null
        val minute = m.ifEmpty { "0" }.toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime(hour, minute)
    }
}

@Serializable
enum class ExpenseCategory {
    @SerialName("fuel") FUEL, @SerialName("toll") TOLL, @SerialName("parking") PARKING,
    @SerialName("maintenance") MAINTENANCE, @SerialName("insurance") INSURANCE, @SerialName("road_tax") ROAD_TAX,
    @SerialName("salary") SALARY, @SerialName("rental") RENTAL, @SerialName("office") OFFICE,
    @SerialName("meal") MEAL, @SerialName("other") OTHER;

    val dbValue get() = name.lowercase()

    companion object {
        /** 司机可报销的类别。 */
        val claimable = listOf(FUEL, TOLL, PARKING, MAINTENANCE, MEAL, OTHER)
        fun fromDb(v: String) = entries.firstOrNull { it.dbValue == v }
    }
}

@Serializable
enum class ExpenseStatus {
    @SerialName("pending") PENDING, @SerialName("approved") APPROVED, @SerialName("rejected") REJECTED, @SerialName("paid") PAID;
    val dbValue get() = name.lowercase()
    /** 计入成本。 */
    val counted get() = this == APPROVED || this == PAID
}

@Serializable
enum class ExpenseKind { @SerialName("cost") COST, @SerialName("claim") CLAIM }

/** 公司费用 / 司机报销（表 company_expenses）。 */
@Serializable
data class CompanyExpense(
    val id: String? = null,
    @SerialName("company_id") val companyId: String? = null,
    val kind: ExpenseKind = ExpenseKind.COST,
    val category: ExpenseCategory,
    val amount: Double,
    val currency: Currency = Currency.MYR,
    @SerialName("expense_date") val date: LocalDate,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("driver_id") val driverId: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    val description: String? = null,
    val status: ExpenseStatus = ExpenseStatus.APPROVED,
    @SerialName("review_note") val reviewNote: String? = null,
    @SerialName("submitted_by") val submittedBy: String? = null,
)

/** 新增费用（只发送可写字段，其余由数据库决定）。 */
@Serializable
data class NewExpense(
    @SerialName("company_id") val companyId: String? = null,
    val category: ExpenseCategory,
    val amount: Double,
    val currency: Currency = Currency.MYR,
    @SerialName("expense_date") val date: LocalDate,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("driver_id") val driverId: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    val description: String? = null,
)

/** RPC expense_summary 的一行；category = "trip" 表示订单里的行程费用。 */
@Serializable
data class ExpenseSummaryRow(val category: String, val currency: String, val total: Double, val entries: Int)

object ExpenseMath {
    /** 按币种合计（只算计入成本的）。 */
    fun totals(list: List<CompanyExpense>): Map<Currency, Double> =
        list.filter { it.status.counted }.groupBy { it.currency }.mapValues { (_, v) -> v.sumOf { it.amount } }

    /** 按类别合计（单一币种）。 */
    fun byCategory(list: List<CompanyExpense>, currency: Currency): List<Pair<ExpenseCategory, Double>> =
        list.filter { it.status.counted && it.currency == currency }.groupBy { it.category }
            .map { (k, v) -> k to v.sumOf { it.amount } }.sortedByDescending { it.second }
}
