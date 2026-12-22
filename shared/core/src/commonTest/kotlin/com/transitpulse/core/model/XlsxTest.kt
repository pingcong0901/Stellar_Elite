package com.transitpulse.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class XlsxTest {
    @Test
    fun crc32MatchesKnownValue() {
        // "123456789" 的标准 CRC-32 = 0xCBF43926
        assertEquals(0xCBF43926.toInt(), Zip.crc32("123456789".encodeToByteArray()))
    }

    @Test
    fun columnNames() {
        assertEquals("A", Xlsx.columnName(0))
        assertEquals("Z", Xlsx.columnName(25))
        assertEquals("AA", Xlsx.columnName(26))
        assertEquals("AZ", Xlsx.columnName(51))
        assertEquals("BA", Xlsx.columnName(52))
    }

    @Test
    fun sheetNamesAreSafeAndUnique() {
        val names = Xlsx.uniqueSheetNames(listOf("订单/台账", "订单/台账", "x".repeat(40), ""))
        assertEquals("订单 台账", names[0])
        assertEquals("订单 台账 (2)", names[1])
        assertEquals(31, names[2].length)
        assertEquals("Sheet", names[3])
    }

    @Test
    fun writesZipWithNumbersAndEscapedText() {
        val table = ExportTable("报表", listOf("项目", "金额"), listOf(listOf("A & <B>", 1200.5), listOf("=SUM(1)", 3), listOf(null, null)))
        val bytes = Xlsx.write(listOf(table))
        // ZIP 本地文件头 PK\u0003\u0004 与结尾目录 PK\u0005\u0006
        assertEquals(0x50, bytes[0].toInt()); assertEquals(0x4B, bytes[1].toInt())
        val text = bytes.decodeToString()
        assertTrue("A &amp; &lt;B&gt;" in text)
        assertTrue("<v>1200.5</v>" in text)
        assertTrue("<v>3</v>" in text)
        // 文字单元格不会被当作公式
        assertTrue("<t xml:space=\"preserve\">=SUM(1)</t>" in text)
        assertTrue("xl/worksheets/sheet1.xml" in text)
    }

    @Test
    fun csvFromTableKeepsFormat() {
        val csv = ExportTable("t", listOf("a", "b"), listOf(listOf(2.0, "x,y"))).toCsv()
        assertTrue(csv.endsWith("2,\"x,y\"\r\n"))
    }
}
