package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

/** CSV 解码与解析测试。 */
class CsvReaderTest {
    @Test
    fun parseCsv_handlesQuotedCommasNewlinesAndEscapedQuotes() {
        val text = "a,b,c\n1,\"x,y\",\"he said \"\"hi\"\"\"\n2,\"line1\nline2\",z\n"
        val rows = CsvReader.parseCsv(text)
        assertEquals(listOf("a", "b", "c"), rows[0])
        assertEquals(listOf("1", "x,y", "he said \"hi\""), rows[1])
        assertEquals(listOf("2", "line1\nline2", "z"), rows[2])
    }

    @Test
    fun parseCsv_trimsFieldsAndKeepsTrailingEmptyColumn() {
        val rows = CsvReader.parseCsv("a, b ,\n1, 2 ,\t\n")
        assertEquals(listOf("a", "b", ""), rows[0])
        assertEquals(listOf("1", "2", ""), rows[1])
    }

    @Test
    fun decodeText_detectsUtf8Bom() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val text = "交易时间,金额\n2026-12-30,1.00"
        assertEquals(text, CsvReader.decodeText(bom + text.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun decodeText_fallsBackToGb18030() {
        val text = "交易时间,交易对方\n2026-12-30,石家庄金融职业学院"
        val bytes = text.toByteArray(Charset.forName("GB18030"))
        assertEquals(text, CsvReader.decodeText(bytes))
    }
}
