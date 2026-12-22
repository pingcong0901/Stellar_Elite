package com.transitpulse.core.model

/**
 * 一张导出表：表头 + 数据行。单元格可以是 [Number]（写成数字，Excel 里可直接求和）、[String] 或 null。
 * 同一份数据既能导出 CSV，也能导出真正的 Excel（.xlsx）。
 */
data class ExportTable(val title: String, val header: List<String>, val rows: List<List<Any?>>) {
    fun toCsv(): String = CsvExport.build(header, rows.map { r -> r.map { cellText(it) } })

    companion object {
        fun cellText(v: Any?): String? = when (v) {
            null -> null
            is Double -> if (v % 1.0 == 0.0) v.toLong().toString() else (kotlin.math.round(v * 100) / 100).toString()
            is Float -> cellText(v.toDouble())
            else -> v.toString()
        }
    }
}

/**
 * 不依赖第三方库的 .xlsx 生成器（Office Open XML）：每张 [ExportTable] 一个工作表，
 * 表头加粗并冻结、自动筛选、按内容估算列宽；数字写成数值单元格，文字用内联字符串。
 * ZIP 用“仅存储”方式打包（不压缩），Excel / Numbers / WPS / Google 表格都能直接打开。
 */
object Xlsx {
    const val MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun write(tables: List<ExportTable>): ByteArray {
        require(tables.isNotEmpty()) { "至少要有一张表" }
        val names = uniqueSheetNames(tables.map { it.title })
        val files = mutableListOf<Pair<String, String>>()
        files += "[Content_Types].xml" to contentTypes(tables.size)
        files += "_rels/.rels" to ROOT_RELS
        files += "docProps/app.xml" to APP_XML
        files += "xl/workbook.xml" to workbook(names)
        files += "xl/_rels/workbook.xml.rels" to workbookRels(tables.size)
        files += "xl/styles.xml" to STYLES
        tables.forEachIndexed { i, t -> files += "xl/worksheets/sheet${i + 1}.xml" to sheet(t) }
        return Zip.store(files.map { it.first to it.second.encodeToByteArray() })
    }

    /** 列号 → 字母（0 → A，26 → AA）。 */
    fun columnName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val r = (n - 1) % 26
            sb.insert(0, 'A' + r)
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    /** Excel 工作表名：最长 31 个字符，不能含 []:*?/\，且不能重名。 */
    fun uniqueSheetNames(titles: List<String>): List<String> {
        val used = mutableSetOf<String>()
        return titles.map { raw ->
            val base = raw.replace(Regex("[\\[\\]:*?/\\\\]"), " ").trim().ifEmpty { "Sheet" }.take(31)
            var name = base
            var n = 2
            while (name.lowercase() in used) { val suffix = " ($n)"; name = base.take(31 - suffix.length) + suffix; n++ }
            used += name.lowercase()
            name
        }
    }

    fun escapeXml(s: String): String = buildString(s.length) {
        for (c in s) when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            // XML 1.0 不允许的控制字符直接去掉（保留换行与制表符）
            c < ' ' && c != '\n' && c != '\t' && c != '\r' -> {}
            c == '￾' || c == '￿' -> {}
            else -> append(c)
        }
    }

    private fun sheet(t: ExportTable): String {
        val cols = maxOf(t.header.size, t.rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
        val widths = DoubleArray(cols) { 8.0 }
        fun measure(i: Int, v: Any?) {
            val text = ExportTable.cellText(v) ?: return
            val w = text.lineSequence().maxOf { line -> line.sumOf { ch -> if (ch.code > 0x2E80) 2.0 else 1.1 } } + 2
            widths[i] = maxOf(widths[i], minOf(w, 60.0))
        }
        t.header.forEachIndexed(::measure)
        t.rows.forEach { r -> r.forEachIndexed(::measure) }
        val lastRef = columnName(cols - 1) + (t.rows.size + 1)
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<dimension ref="A1:$lastRef"/>""")
            append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
            append("<cols>")
            widths.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="${(w * 10).toInt() / 10.0}" customWidth="1"/>""") }
            append("</cols><sheetData>")
            row(1, t.header, header = true)
            t.rows.forEachIndexed { i, r -> row(i + 2, r, header = false) }
            append("</sheetData>")
            if (t.rows.isNotEmpty()) append("""<autoFilter ref="A1:$lastRef"/>""")
            append("</worksheet>")
        }
    }

    private fun StringBuilder.row(n: Int, cells: List<Any?>, header: Boolean) {
        append("""<row r="$n">""")
        cells.forEachIndexed { i, v ->
            val ref = columnName(i) + n
            val style = if (header) """ s="1"""" else ""
            when (v) {
                null -> {}
                is Number -> {
                    val d = v.toDouble()
                    if (d.isNaN() || d.isInfinite()) return@forEachIndexed
                    val text = ExportTable.cellText(v)
                    append("""<c r="$ref"$style><v>$text</v></c>""")
                }
                is Boolean -> append("""<c r="$ref" t="b"$style><v>${if (v) 1 else 0}</v></c>""")
                else -> {
                    val s = v.toString()
                    if (s.isEmpty()) return@forEachIndexed
                    append("""<c r="$ref" t="inlineStr"$style><is><t xml:space="preserve">${escapeXml(s)}</t></is></c>""")
                }
            }
        }
        append("</row>")
    }

    private fun contentTypes(sheets: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
        for (i in 1..sheets) append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("</Types>")
    }

    private fun workbook(names: List<String>) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        names.forEachIndexed { i, n -> append("""<sheet name="${escapeXml(n)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""") }
        append("</sheets>")
        // 自动筛选需要 _FilterDatabase 定义名，否则部分 Excel 版本会提示修复
        append("<definedNames>")
        names.forEachIndexed { i, n -> append("""<definedName name="_xlnm._FilterDatabase" localSheetId="$i" hidden="1">'${escapeXml(n.replace("'", "''"))}'!${'$'}A${'$'}1</definedName>""") }
        append("</definedNames></workbook>")
    }

    private fun workbookRels(sheets: Int) = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheets) append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        append("""<Relationship Id="rId${sheets + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private const val ROOT_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/></Relationships>"""

    private const val APP_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Transit Pulse</Application></Properties>"""

    // 样式 0 = 普通；1 = 表头（加粗、浅灰底）
    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFEDEDF2"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
}

/** 最小 ZIP 写入器：只用“存储”方式（不压缩），供 [Xlsx] 使用。 */
object Zip {
    private val crcTable = IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
        c
    }

    fun crc32(data: ByteArray): Int {
        var c = -1
        for (b in data) c = crcTable[(c xor b.toInt()) and 0xFF] xor (c ushr 8)
        return c.inv()
    }

    fun store(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = Bytes()
        val central = Bytes()
        // 固定的 DOS 时间：2026-01-01 00:00（内容不变时生成的文件也完全一样）
        val dosTime = 0
        val dosDate = ((2026 - 1980) shl 9) or (1 shl 5) or 1
        for ((name, data) in entries) {
            val nameBytes = name.encodeToByteArray()
            val crc = crc32(data)
            val offset = out.size
            out.int(0x04034b50); out.short(20); out.short(0x0800); out.short(0); out.short(dosTime); out.short(dosDate)
            out.int(crc); out.int(data.size); out.int(data.size); out.short(nameBytes.size); out.short(0)
            out.bytes(nameBytes); out.bytes(data)
            central.int(0x02014b50); central.short(20); central.short(20); central.short(0x0800); central.short(0)
            central.short(dosTime); central.short(dosDate); central.int(crc); central.int(data.size); central.int(data.size)
            central.short(nameBytes.size); central.short(0); central.short(0); central.short(0); central.short(0); central.int(0)
            central.int(offset); central.bytes(nameBytes)
        }
        val centralOffset = out.size
        val centralBytes = central.toByteArray()
        out.bytes(centralBytes)
        out.int(0x06054b50); out.short(0); out.short(0); out.short(entries.size); out.short(entries.size)
        out.int(centralBytes.size); out.int(centralOffset); out.short(0)
        return out.toByteArray()
    }

    private class Bytes {
        private var buf = ByteArray(4096)
        var size = 0; private set
        private fun ensure(n: Int) { if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n)) }
        fun byte(v: Int) { ensure(1); buf[size++] = v.toByte() }
        fun short(v: Int) { byte(v and 0xFF); byte((v ushr 8) and 0xFF) }
        fun int(v: Int) { short(v and 0xFFFF); short((v ushr 16) and 0xFFFF) }
        fun bytes(b: ByteArray) { ensure(b.size); b.copyInto(buf, size); size += b.size }
        fun toByteArray() = buf.copyOf(size)
    }
}
