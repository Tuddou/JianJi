package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** Excel 序列值与文本时间解析测试（断言按设备本地时区换算后的本地时间，与时区无关）。 */
class ExcelDateTest {
    private fun localText(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()

    @Test
    fun parse_serial_convertsToLocalDateTime() {
        assertEquals("2026-12-30T23:57:23", localText(ExcelDate.parse("46386.99818287037")!!))
        assertEquals("2026-09-30T11:03:02", localText(ExcelDate.parse("46295.460439814815")!!))
    }

    @Test
    fun parse_textDateTime_parsesSecondsAndMinutes() {
        assertEquals("2026-12-30T12:03:50", localText(ExcelDate.parse("2026-12-30 12:03:50")!!))
        assertEquals("2026-12-30T12:03", localText(ExcelDate.parse("2026-12-30 12:03")!!))
    }

    @Test
    fun parse_invalidInput_returnsNull() {
        assertNull(ExcelDate.parse(""))
        assertNull(ExcelDate.parse("abc"))
        assertNull(ExcelDate.parse("0"))
        assertNull(ExcelDate.parse("-1"))
        // "NaN" / "Infinity" 能被 toDoubleOrNull 解析为数值，必须由 isFinite() 守卫拦截
        assertNull(ExcelDate.parse("NaN"))
        assertNull(ExcelDate.parse("Infinity"))
    }
}
