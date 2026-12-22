package com.transitpulse.core.model

/**
 * 导出 CSV（企业自助导出订单台账、营运报表；政策第 5、34 号）。
 * 带 UTF-8 BOM，Excel 打开中文不乱码；字段按 RFC 4180 转义。
 */
object CsvExport {
    const val BOM = "﻿"

    fun escape(value: String?): String {
        val v = value.orEmpty()
        // 防止 Excel 把 = + - @ 开头的内容当公式执行（CSV 注入）
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r" && v.toDoubleOrNull() == null) "'$v" else v
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun build(header: List<String>, rows: List<List<String?>>): String = buildString {
        append(BOM)
        append(header.joinToString(",") { escape(it) }).append("\r\n")
        rows.forEach { row -> append(row.joinToString(",") { escape(it) }).append("\r\n") }
    }


    /** 订单台账。[driverName] / [plate] 由调用方按 id 查名称。 */
    fun bookingsTable(
        title: String,
        orders: List<Order>,
        header: List<String>,
        driverName: (String?) -> String?,
        plate: (String?) -> String?,
        status: (OrderStatus) -> String,
        service: (ServiceType) -> String,
        payment: (PaymentStatus) -> String,
    ) = ExportTable(
        title, header,
        orders.map { o ->
            listOf(
                o.orderNo, o.serviceTime?.toString(), service(o.serviceType), status(o.status),
                o.customerName, o.customerPhone, o.pax, o.flightNo,
                o.pickupAddress, o.dropoffAddress, driverName(o.driverId), plate(o.vehicleId),
                o.currency.name, o.amount, payment(o.paymentStatus), o.paidAmount, o.paymentMethod,
                o.actualStartAt?.toString(), o.actualEndAt?.toString(), o.drivenKm,
                o.tollFee, o.fuelFee, o.parkingFee, o.otherFee, o.expenses,
                o.internalNote, o.tripNote,
            )
        },
    )

    fun bookings(
        orders: List<Order>,
        header: List<String>,
        driverName: (String?) -> String?,
        plate: (String?) -> String?,
        status: (OrderStatus) -> String,
        service: (ServiceType) -> String,
        payment: (PaymentStatus) -> String,
    ): String = bookingsTable("", orders, header, driverName, plate, status, service, payment).toCsv()

    /** 营运报表（所有维度）。 */
    fun reportTable(title: String, rows: List<ReportRow>, header: List<String>, dimension: (String) -> String, label: (ReportRow) -> String) = ExportTable(
        title, header,
        rows.map { r ->
            listOf(
                dimension(r.dimension), label(r), r.currency, r.bookings, r.completed, r.cancelled,
                r.revenue, r.collected, r.outstanding, r.expenses, r.distanceKm,
            )
        },
    )

    fun report(rows: List<ReportRow>, header: List<String>, dimension: (String) -> String, label: (ReportRow) -> String): String =
        reportTable("", rows, header, dimension, label).toCsv()
}
